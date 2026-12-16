# DSH Native（鲸歌）修复、优化与 UI 重构说明

本文档如实记录基于基线提交 `b8ff4c9` 在 `E:\dsh-native` 上完成的三轮修复与优化（含冷启动闪退与 Android 17 16 KB 对齐、针对 [OPTIMIZATION_REPORT.md](file:///E:/dsh-native/OPTIMIZATION_REPORT.md) 的安全/稳定/性能逐项整改、设置分类与 UI 布局重构，以及输出框 Markdown 排版与 DeepSeek Harness 插件兼容增强）。

---

## 一、闪退修复与 Android 17（16 KB 页对齐）兼容

| 改了啥 | 涉及文件 | 有啥用 |
| --- | --- | --- |
| 将 `onResidentStarted`、`syncKeepAlive`、`wakeOwner` 统一回切主线程（`Dispatchers.Main.immediate`） | `app/src/main/java/xin/dshaa/nativeapp/chat/AppViewModel.kt` | 解决常驻插件在后台线程启动时直接修改 Compose 状态触发 `IllegalStateException: LayoutNode should be attached to an owner` 的冷启动闪退。 |
| 为 `pty` 增加 `-Wl,-z,max-page-size=16384`；用 NDK 26 重新编译 `libshower_shell_exec.so`；将 ML Kit OCR 升级至 `16.0.1` | `thirdparty/terminal/src/main/jni/CMakeLists.txt`<br>`thirdparty/shower/src/main/jniLibs/arm64-v8a/libshower_shell_exec.so`<br>`app/build.gradle.kts` | 让 APK 内全部 13 个 `arm64-v8a/*.so` 的 ELF `PT_LOAD` 区段均对齐到 `0x4000`（16 KB）或 `0x10000`（64 KB），消除 Android 17 的 16 KB 兼容性警告弹窗。 |

---

## 二、安全加固（SSRF、日志脱敏、WebView、备份与权限）

| 改了啥 | 涉及文件 | 有啥用 |
| --- | --- | --- |
| **PluginPermissions / PluginSandbox SSRF 与沙箱加固**：`parseAllowedUri` 改为 DNS fail-closed；修正 `isLoopbackOrLocal`/`isPrivate` 仅对 IPv4/IPv6 字面量判网段（修复误杀 `fc2.com`/`fdic.gov` 及绕过 `[::ffff:7f00:1]`）；`isBlockedAddress` 补全 `192.0.0.0/24`、`198.18.0.0/15`、`240.0.0.0/4`、IPv4-mapped IPv6、NAT64、6to4、Teredo；跨源重定向剥离敏感认证头；multipart 文本预算改按 UTF-8 字节数计算；`hostCall` 拦截内部原语；撤销 AI 授权后立即 `invalidate` 常驻插件 | `core/plugins/src/main/java/xin/dshaa/core/plugins/PluginPermissions.kt`<br>`core/plugins/src/main/java/xin/dshaa/core/plugins/PluginSandbox.kt`<br>`core/plugins/src/test/java/xin/dshaa/core/plugins/PluginPermissionsTest.kt`<br>`core/plugins/src/test/java/xin/dshaa/core/plugins/PluginSandboxTest.kt` | 阻断插件绕过权限访问本机/内网服务、跨源泄漏认证头或用非 ASCII 文本撑爆上传内存上限，同时不再误拦 `fc*`/`fd*` 合法公网域名。 |
| **WebFetchTool & CurlTool 共享 SSRF 守卫与逐跳 IP 钉死**：新增 `WebSsrfGuard`（fail-closed DNS + OkHttp `Dns` 每跳钉死已校验 IP 防 DNS 重绑定 TOCTOU）；`WebFetchTool` 关闭自动重定向改为手动逐跳校验（最多 5 跳）；`CurlTool` 默认开启内网/环回拦截（测试可显式关闭）、扩展跨源剥离头（含 `x-auth-token`/`api-key`）、补齐 `invokeOnCompletion(onCancelling = true)` 与取消异常重抛 | `core/tools/src/main/java/xin/dshaa/core/tools/web/WebFetchTool.kt`<br>`core/tools/src/main/java/xin/dshaa/core/tools/web/CurlTool.kt`<br>`core/tools/src/test/java/xin/dshaa/core/tools/web/CurlToolTest.kt` | 消除开放重定向绕过内网拦截和 DNS 重绑定窗口，确保大模型网页工具可被即时取消。 |
| **Node 日志与审计统一脱敏**：将 `NodeHostRedaction.redact` 下沉至 `NodePluginHost`（`recordLog`、`tailLogs`、`State.Failed`）与 `NodeAuditLog`（`done.error`、`event.detail`）统一出口 | `app/src/main/java/xin/dshaa/nativeapp/node/NodePluginHost.kt`<br>`app/src/main/java/xin/dshaa/nativeapp/node/NodeAuditLog.kt` | 防止 `sk-`、JWT、64 位十六进制密钥和 Bearer Token 通过 UI 排障日志或 `node-audit.jsonl` 泄漏。 |
| **WebView / FileProvider / DocumentsProvider / 备份 / 远程助手**：插件 WebView 增设 CSP 响应头与分段路径校验、`WebViewShellScreen` 改用转义 U+2028/U+2029 的安全 `JSON.parse` 包装防白屏；删除 `file_paths.xml` 根目录暴露；`UbuntuDocumentsProvider` 补齐 `displayName` 校验与 `isChildDocument` 前缀修复；`NativeBackup.sanitizeRegistry` 解析失败改为 fail-closed 导出空清单；`allowBackup="false"`；`helper.mjs` 新令牌 256-bit + `timingSafeEqual` + `/api/health` 鉴权 | `app/src/main/java/xin/dshaa/nativeapp/pluginui/ClientPluginWindowService.kt`<br>`app/src/main/java/xin/dshaa/nativeapp/pluginui/PluginPageScreen.kt`<br>`app/src/main/java/xin/dshaa/nativeapp/ui/surface/WebViewShellScreen.kt`<br>`app/src/main/res/xml/file_paths.xml`<br>`thirdparty/terminal/.../UbuntuDocumentsProvider.kt`<br>`core/backup/src/main/java/xin/dshaa/core/backup/NativeBackup.kt`<br>`app/src/main/AndroidManifest.xml`<br>`tools/dsh-remote/helper.mjs` | 全面收紧系统暴露面，避免 WebView 外链/WebSocket 泄漏、备份导出配置密钥泄漏和路径穿越。 |

---

## 三、稳定性、并发、C++ UB 与回归修复

| 改了啥 | 涉及文件 | 有啥用 |
| --- | --- | --- |
| 修复 `js_bridge.cpp:666` 对两个临时 `ErrorEnvelope(rendered)` 取首尾迭代器的 C++ 未定义行为；释放 `pending_`/`then` `JSValue`；Kotlin 包装层加读写锁与 20ms 超时下限 | `core/js/src/main/cpp/js_bridge.cpp`<br>`core/js/src/main/java/xin/dshaa/core/js/QuickJs.kt` | 消除原生层未定义行为（UB）、内存泄漏与并发关闭 UAF 崩溃。 |
| **`PluginResidentRuntime` 生命周期彻底修复**：在 `start()` 同步段采样 `startGen`、加 `lifecycleLock` 消除检查与 `residencies.put` 之间的 TOCTOU；`close()` 对所有活跃与 `starting` 插件递增代次并在独立后台线程释放（解决 `ViewModel.onCleared()` 时 `viewModelScope` 已取消导致 QuickJS 永不释放的泄漏）；事件 `Channel` 改为有界（128，DROP_OLDEST）；捕获 `RejectedExecutionException` 回执 JS Promise；移除死代码 `detach()` | `app/src/main/java/xin/dshaa/nativeapp/data/PluginResidentRuntime.kt` | 彻底消除常驻插件重启竞态、慢插件无限内存堆积与退出后原生 JSRuntime/线程泄漏。 |
| **`NodePluginHost` / `TurnKeepAliveService` / `AppViewModel.onCleared`**：`NodePluginHost.shutdown()` 引入 `shutdownGen` 与 `@Volatile monitor` 防并发重启残留；`TurnKeepAliveService` 在 `startInForeground` 之后再发布 `instance` 且 `stop()` 统一按 `starting` 门控；`onCleared()` 改为清本地忙碌计数（不绕过远程计数），并额外清理 `BigFish.clearAll()` 与注销内置 `MODEL_PROVIDER_DEEPSEEK` / `MODEL_PROVIDER_OPENAI` | `app/src/main/java/xin/dshaa/nativeapp/node/NodePluginHost.kt`<br>`app/src/main/java/xin/dshaa/nativeapp/chat/TurnKeepAliveService.kt`<br>`app/src/main/java/xin/dshaa/nativeapp/fish/BigFish.kt`<br>`app/src/main/java/xin/dshaa/nativeapp/chat/AppViewModel.kt` | 消除前台服务握手期 `ForegroundServiceDidNotStartInTimeException`、Node 进程残留与全局单例持有旧 ViewModel 泄漏。 |
| **LLM 取消与错误流 / 会话边界保护**：`LlmClient`、`OpenAiClient`、`WebSearchClient` 统一使用 `invokeOnCompletion(onCancelling = true)` 立即打断阻塞请求；`WebSearchClient` 协程取消不再被包成 `SearchException`；`OpenAiClient` 兼容字符串形态 `"error"` 帧；`TurnEngine` 在 `PromptDeliveryFailure`/`SessionAppendVetoed`/取消/异常路径均跳过只读会话写入并补齐 `pendingToolCalls`；`SessionRepository` 回收站目录名校验 basename 防穿越；`ScheduleStore` 损坏时保留 `.corrupt` 备份；清理无障碍服务未用 import | `core/llm/.../LlmClient.kt`<br>`core/llm/.../OpenAiClient.kt`<br>`core/llm/.../WebSearchClient.kt`<br>`core/engine/.../TurnEngine.kt`<br>`core/session/.../SessionRepository.kt`<br>`core/session/.../ScheduleStore.kt`<br>`support/.../DshAccessibilityService.kt` | 避免取消对话卡住、只读会话清理抛异常、孤立 `tool_use` 破坏会话结构以及日程文件损坏时被静默覆盖。 |
| **修复首轮引入的 4 项回归**：`ChatScreen` 对 `createdAt <= 0` 不再生成空日期胶囊、重构 `speakText` 防止快速连点叠播与同步 `onInit` 竞态；`WorkspaceScreen` 区分加载中/空目录状态、`relativePath` 使用真实解析目录、预览加载期显示「正在加载预览…」且退出时回收位图；`ModelConfigScreen` 取消测试在 `finally` 校验 job 归属防快速重试竞态；`PackagesScreen` 将 `mcp.importJson` 一并迁至 IO | `ui/native-shell/.../chat/ChatScreen.kt`<br>`ui/native-shell/.../workspace/WorkspaceScreen.kt`<br>`ui/native-shell/.../settings/ModelConfigScreen.kt`<br>`ui/native-shell/.../packages/PackagesScreen.kt` | 解决空胶囊、首帧闪空、预览误报不支持、取消测试串状态与主线程解析 MCP JSON 等回归问题。 |

---

## 四、主线程 I/O 与流式渲染性能优化

| 改了啥 | 涉及文件 | 有啥用 |
| --- | --- | --- |
| `PluginRegistryFile` 与 `LoadingSnapshotStore` 增加基于 `(lastModified, length)` 的内存缓存并在写入时同步更新；`AppViewModel.importPlugin` 与 `syncPluginTools` 的快照刷新迁至 `Dispatchers.IO` | `core/plugins/.../PluginModel.kt`<br>`app/.../data/LoadingSnapshotStore.kt`<br>`app/.../chat/AppViewModel.kt` | 避免每次重组或开关插件在主线程反复解析 JSON 与 `fd.sync()` 落盘。 |
| `MarkdownText` 新增 `streaming` 模式：流式期间在未闭合代码块外的最后 `\n\n` 处切分，已稳定前缀按 `remember` 缓存、仅尾部增量纯文本渲染；`collectTurnFiles` 用纯内存路径规范化替代 composition 内 `File.canonicalPath` 系统调用 | `ui/design/src/main/java/xin/dshaa/ui/design/component/Markdown.kt`<br>`ui/native-shell/.../chat/ChatScreen.kt` | 将长回复流式渲染从每 token O(n²) 全文正则重解析降为 O(1) 尾部更新，消除组合期文件系统调用。 |
| `NativeShellRoot` 用 `derivedStateOf` 隔离二级页 140ms 退出动画的 `subActive` 布尔翻转（连同此前的 `hasSlotMessages` 与 `badgeFor` 缓存） | `ui/native-shell/.../shell/native/NativeShellRoot.kt`<br>`ui/native-shell/.../shell/native/pages/NativePageDispatch.kt` | 避免二级页退出动画与流式吐字触发整壳高频无效重组。 |

---

## 五、UI 布局优化与设置分类重构

| 改了啥 | 涉及文件 | 有啥用 |
| --- | --- | --- |
| **设置页 6 大清晰分类重构 + 顶部状态总览 + 实时搜索**：<br>1. **AI 模型与助手**（合并原来分散在两处、指向同一页面的 3 个重复模型入口；整合助手、记忆库、子代理）<br>2. **工作区与扩展**（工作区管理、包与扩展管理、技能、后台任务）<br>3. **设备与远程**（终端、虚拟屏、无障碍服务、远程 DSH）<br>4. **外观与交互**（主题和外观、显示与交互行为）<br>5. **权限与数据**（权限与系统能力、对话历史管理、备份与恢复、旧版数据导入、隐私与数据清理）<br>6. **账号与关于**（GitHub 账号、关于 DSH 原生版）<br>新增顶部 **快速搜索栏** 与 **双列状态总览卡**（当前模型 / 当前工作区一键直达），全项补齐副标题与区分度更高的独立图标 | `ui/native-shell/src/main/java/xin/dshaa/nativeapp/ui/settings/SettingsScreen.kt` | 消除原「功能与工具」10 项大杂烩和 3 处重复入口，层级清晰、状态一眼可见、搜关键词直达设置项。 |
| **设置组件视觉与触控升级**：`SettingsNavRow` 增加 34dp 柔色圆角图标徽章与 50dp 最小触控高度，优化 `SettingsCard`/`SettingsSectionHeader` 内外间距节奏 | `ui/design/src/main/java/xin/dshaa/ui/design/component/Settings.kt` | 提升设置页视觉层次、留白节奏与手指点击舒适度。 |
| **全局触控目标与无障碍语义修复**：放大 `ChatScreen` 顶栏按钮（46–48dp）、`DshDrawer` 全部会话按钮（44dp）、`PrivacyScreen` & `WorkspaceScreen` 返回按钮（48dp）并补充 `Role.Button` 语义；`VirtualScreenPage` 将 `pointerInput(Unit)` 替换为标准 `clickable(role = Role.Button)` | `ui/native-shell/.../chat/ChatScreen.kt`<br>`ui/native-shell/.../shell/DshDrawer.kt`<br>`ui/native-shell/.../settings/PrivacyScreen.kt`<br>`ui/native-shell/.../workspace/WorkspaceScreen.kt`<br>`ui/native-shell/.../screen/VirtualScreenPage.kt` | 消除小按钮误触、修复 `VirtualScreenPage` 旧 lambda 捕获与缺失水波纹/读屏语义的问题。 |

---

## 六、输出框 Markdown 排版与 DeepSeek Harness 插件兼容增强（第三轮）

| 改了啥 | 涉及文件 | 有啥用 |
| --- | --- | --- |
| **Markdown 排版与代码块/表格重构**：修复引用块（`>`）原本写死 `46.dp` 竖条导致多行引用截断的问题（改用 `IntrinsicSize.Min` + `fillMaxHeight()` 柔色圆角引用卡并支持多行合并）；新增水平分割线（`---`/`***`/`___`）、斜体（`*text*`）、删除线（`~~text~~`）；代码块顶部增加语言标签与**一键复制**按钮（含 1.8s「已复制」状态）；表格增加表头底色、斑马纹、边框以及宽表（>3 列）横向滚动；优化标题字号阶梯与 `15.5sp / 24.5sp` 正文行距 | `ui/design/src/main/java/xin/dshaa/ui/design/component/Markdown.kt` | 解决长回答排版拥挤、引用竖条短一截、代码块没法一键复制、宽表格被压扁等阅读体验问题。 |
| **助手输出卡片与回到底部按钮优化**：将底部居中的「回到底部」悬浮胶囊移至右下角（不再遮挡居中阅读文字）；去掉生硬英文 `"Response"` 顶栏角标，改为中文状态（「输出中」/时间戳）；卡片底栏新增**一键复制正文**按钮与字数统计，并将「更多操作」按钮放大至 `40.dp` | `ui/native-shell/src/main/java/xin/dshaa/nativeapp/ui/chat/ChatScreen.kt` | 阅读长文时不再被悬浮按钮挡字，复制整段回答与操作菜单更顺手。 |
| **原生 QuickJS 深度兼容 DeepSeek Harness 插件**：<br>1. 转换层自动剥离 TypeScript `import type` / `export type` 及行内 `import { type Foo, bar }`（全为 `type` 时整条擦除不产生无效 `require`）。<br>2. `__require` / `__localRequire` 新增内置 shim：`zod`、`schemastery`、`@deepseek-ai/dsh` / `dsh-core` / `dsh-sdk` / `dsh-plugin-sdk` / `dsh-types` / `dsh-protocol` / `cordis`、`node:crypto`、`node:url`、`node:util`、`node:timers/promises`，并挂载全局 `URL` / `URLSearchParams` / `crypto` / `AbortController` / `structuredClone`。<br>3. 将 `ctx.logger` 升级为**既可作为函数调用**（`ctx.logger('scope').info(...)`）**又可直接调方法**（`ctx.logger.info(...)`），修复 Cordis 插件 `ctx.logger is not a function` 崩溃。<br>4. 补齐 `ctx.tools.register(name, def)` / `add` / `define` / `ctx.tool(...)`、`def.inputSchema`/`def.schema` 回退、`ctx.commands.register(name, desc, fn)` / `add` / `ctx.command(...)`、`ctx.prompt`、`ctx.root`/`scope`/`baseDir`/`cwd`/`workspace`。<br>5. 扩展入口识别：除 `apply` 外同时支持 `setup` / `activate` / `register` / `install` / `export default function` / `export default class`，以及 `schema`/`configSchema`、`using` 别名。 | `core/plugins/src/main/java/xin/dshaa/core/plugins/PluginModule.kt`<br>`core/plugins/src/test/java/xin/dshaa/core/plugins/PluginModuleTest.kt` | 从根源解决大量标准 DSH/Zod/Cordis 插件在原生侧导入失败、工具参数报 `unsupported` 或变空壳的问题，无需依赖完整桌面 Node 运行时即可跑通绝大多数工具、提示词段、命令与投影插件。 |
| **插件导入默认引导与空壳诊断**：新增 `PluginOwnership.canTryNativeShim` 与 `NodeRuntimeInstaller.hasBundledRuntime`；导入 DSH 插件时，若当前包未内置 Node 运行时或依赖均在原生适配层覆盖范围内，确认弹窗自动优先勾选「原生（推荐 · DSH 适配层）」并说明原因；原生与 Node 插件卡片及详情弹窗增加「**空壳** / **空壳警告** / **部分兼容** / **运行失败**」醒目标签与可操作诊断提示，引导一键「重新加载」或切换原生适配层；顶栏按钮升级至 `48.dp` | `core/plugins/src/main/java/xin/dshaa/core/plugins/PluginOwnership.kt`<br>`core/plugins/src/main/java/xin/dshaa/core/plugins/PluginPackage.kt`<br>`core/plugins/src/test/java/xin/dshaa/core/plugins/PluginPackageTest.kt`<br>`ui/shell-api/src/main/java/xin/dshaa/ui/shellapi/PluginExtensions.kt`<br>`app/src/main/java/xin/dshaa/nativeapp/node/NodeRuntimeInstaller.kt`<br>`app/src/main/java/xin/dshaa/nativeapp/node/NodePluginHost.kt`<br>`app/src/main/java/xin/dshaa/nativeapp/chat/AppViewModel.kt`<br>`ui/native-shell/src/main/java/xin/dshaa/nativeapp/ui/plugins/PluginsScreen.kt` | 避免把可原生运行的 DSH 插件误送进「数据面极窄或缺失 `runtime.zip` 的 Node 宿主」导致连续空壳，并且装完立刻就能一眼看出插件是否真正生效。 |

---

## 七、构建、混淆与验证结果（最终工作树实测）

1. **Release 混淆与签名配置**：在 [app/build.gradle.kts](file:///E:/dsh-native/app/build.gradle.kts) 支持通过 Gradle 属性或环境变量（`DSH_RELEASE_STORE_FILE` 等）配置 Release 签名；收敛 [app/proguard-rules.pro](file:///E:/dsh-native/app/proguard-rules.pro) 并补充 `-dontwarn org.slf4j.impl.**`。
2. **单元测试结果**：
   - 7 个核心模块（`:core:plugins:test` 共 206 项、`:core:backup:test`、`:core:session:test`、`:core:engine:test`、`:core:tools:test`、`:core:llm:test`、`:core:agents:test`）**全部通过**（含新增的 `PluginModuleTest.stripsTypeScriptTypeImportsAndExports`、`dryRunScriptIncludesDshCompatibilityShims`、`PluginPackageTest` `canTryNative` 校验、`CurlToolTest.blocksLoopbackByDefault` 及 `PluginPermissionsTest`）。
   - `:app:testDebugUnitTest`（`node.*`、`data.*`、`chat.*`、`remote.*`）**220 项通过**，仅 `NodeRuntimeInstallerEntryCountTest` 因仓库未跟踪 `app/src/main/assets/node/runtime.zip` 失败（环境缺包，非代码回归）。
3. **APK 构建实测（2026-12-16 12:08–12:09）**：
   - `:app:assembleDebug`：**BUILD SUCCESSFUL**，产物 `app-debug.apk` = **150.8 MB**（可直接安装测试）。
   - `:app:assembleRelease`（含 `lintVitalRelease` + R8 + 资源裁剪）：**BUILD SUCCESSFUL**，产物 `app-release-unsigned.apk` = **111.0 MB**（需签名后安装）。
