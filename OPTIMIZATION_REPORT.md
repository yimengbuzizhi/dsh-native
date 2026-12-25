# dsh-native 优化检查报告

- 检查对象：`E:\dsh-native`（基线提交 `b8ff4c9` + 当前未提交的 53 个修改文件、2 个未跟踪文件 `FIX_CHANGELOG.md` / `app/proguard-rules.pro`）
- 检查日期：2026-12-15
- 方法：只读静态审计（多轮并行子代理审计 + 主代理抽查）；**未在真机/模拟器上运行**，未执行 Gradle 测试（构建产物里已有一次历史测试结果，见第六节）
- 范围：`app`、`core/*`、`ui/*`、`support`、`thirdparty/*`、`tools/dsh-remote`、构建配置与文档
- 本文分两部分：**A. 仍需优化的项**（按优先级）和 **B. `FIX_CHANGELOG.md` 逐条核验**（用户追加要求）

---

## 0. 结论摘要

1. **未发现 P0 级（必然数据丢失 / 远程代码执行）问题**；但存在 **11 个 P1**，集中在三类：SSRF 防护形同虚设（3 处）、主线程磁盘 I/O 与 `runBlocking`（3 处）、以及发布可用性（未提交 + proguard 未跟踪、无 release 签名）。
2. **`FIX_CHANGELOG.md` 的修改多数真实存在，但"实际作用"有系统性夸大**；有 2 处描述与代码不符（DeviceShell 的 `nullOutputStream`、"加固 Node 宿主工具校验"），1 处声明无对应改动（Node 宿主工具校验），多处为"部分修复/覆盖不全"（WebFetch 重定向、会话追加写原子化、onCleared 释放常驻 QuickJS、TKA 前台服务握手）。
3. **本次修复自身引入了 4 个可复现回归**：
   - `ChatScreen` 对 `createdAt <= 0` 的消息生成空日期分隔胶囊（`ChatScreen.kt` 的 `epochDay` 哨兵值）；
   - `WorkspaceScreen` 目录列表首帧闪空、`relativePath` 与实际列出的目录不一致；文件/图片预览加载期间误显示"这个文件类型不能直接预览"；
   - `ModelConfigScreen` 取消连接测试的 `finally` 无 job 归属校验，快速"取消→再测"会清掉新 job 的状态并可能并行跑多个测试；
   - `SessionRepository.appendRaw` 新增 `check(!readOnly)` 后，只读会话的取消/异常兜底（`appendToolResultTrusted`）会抛 `IllegalStateException`，跳过 NonCancellable 清理。
4. UI 流式性能的主要瓶颈仍在：`ChatScreen` 每收到一个 token 就全量重建行列表、整篇 Markdown 重新正则解析、`collectTurnFiles` 在 composition 里做文件 canonicalize/JSON 解析。
5. 当前仓库的修复**尚未提交**，`app/proguard-rules.pro` 未纳入 git —— 一旦只提交已跟踪的修改，`:app:minifyRelease` 会因缺少混淆文件而失败，安全修复也会丢失。

---

## A. 仍需优化的项

### A1. P1（建议立即处理）

| # | 问题 | 位置 | 修复建议 |
|---|---|---|---|
| 1 | **修复未提交 + proguard 未跟踪**：`git status` 55 项 = 53 M + `?? FIX_CHANGELOG.md` + `?? app/proguard-rules.pro`；`build.gradle.kts` 引用了该 proguard 文件，缺它 release 直接失败 | `git status`、`app/build.gradle.kts:37-40` | `git add -A` 后提交；CI 加 `git status --porcelain` 必须为空 |
| 2 | **Release 无签名配置**：release 块只有 minify/shrink，无 `signingConfigs`；也从未产出过 release APK/mapping | `app/build.gradle.kts:33-42` | 从环境变量/Gradle 属性读 keystore 配置 signingConfig；补签名说明与 CI 签名构建 |
| 3 | **`PluginSandbox.netFetch` SSRF 失败开放**：DNS 解析 `runCatching{getAllByName}.getOrNull()` 失败为 `null` 时直接跳过内网检查；校验后连接再次解析（DNS 重绑定 TOCTOU）；逐跳重定向只剥 hop-by-hop 头，`Authorization`/`Cookie` 跨源泄漏；IPv6 映射字面量 `[::ffff:7f00:1]` 按字符串比对可绕过 loopback/private 判断 | `core/plugins/src/main/java/xin/dshaa/core/plugins/PluginSandbox.kt:694-791`、`core/plugins/src/main/java/xin/dshaa/core/plugins/PluginPermissions.kt:438-471` | DNS 解析失败 fail-closed；把已校验 IP 钉到连接上；跨 origin 剥敏感头；用 `InetAddress` 归一化后判断网段 |
| 4 | **`WebFetchTool` 自动重定向绕过 SSRF**：`.followRedirects(true)` 导致内网 GET 已发出后，才在 `:57-66` 检查最终 host；中间跳、端口/协议变化、同 host 不重验；初始 DNS 校验 `getOrDefault(false)` fail-open | `core/tools/src/main/java/xin/dshaa/core/tools/web/WebFetchTool.kt:38-66, 153-156` | `followRedirects(false)` + 手动逐跳校验（≤5 跳），每跳都做地址过滤 |
| 5 | **`CurlTool` 完全无内网/环回 SSRF 检查**；`execute()` 无取消钩子；`catch (Exception)` 吞 `CancellationException` | `core/tools/src/main/java/xin/dshaa/core/tools/web/CurlTool.kt:48-155` | 复用 WebFetch 的地址过滤；`job.invokeOnCompletion { call.cancel() }`；重抛取消异常 |
| 6 | **C++ 未定义行为**：`std::vector<uint8_t>(ErrorEnvelope(rendered).begin(), ErrorEnvelope(rendered).end())` 取两个临时 string 的迭代器 | `core/js/src/main/cpp/js_bridge.cpp:666` | 先存 `std::string env = ErrorEnvelope(rendered);` 再构造 vector |
| 7 | **Node 日志脱敏绕过**：仅 `NodeHostTools` 调用 `NodeHostRedaction.redact`；`tailLogs` 把原始行放进 `nodeHostLogs` 并在 `NodePluginHost.kt:121-128` 保留，`State.Failed` 携带原始 stderr，`NodeAuditLog.kt:51` 原样写 `error` —— `sk-`、JWT、64 位 hex 可能进 UI/审计 | `app/src/main/java/xin/dshaa/nativeapp/chat/AppViewModel.kt:8789-8791`、`app/src/main/java/xin/dshaa/nativeapp/node/NodePluginHost.kt:121-128, 228, 596-601`、`app/src/main/java/xin/dshaa/nativeapp/node/NodeAuditLog.kt:51` | 把 `redact` 下沉到 `tailLogs`/审计/错误构造的统一出口，不要在调用点各自处理 |
| 8 | **主线程 I/O：`syncPluginTools()`** 从 UI 路径（`refreshPlugins`/`setPluginEnabled`/`setBuiltinPluginEnabled`/`deletePluginInternal`）同步调用，内部 `loadingSnapshotStore.refresh()` 在主线程做整文件 JSON 解析，变更时 `fd.sync()` + 原子写；`loadingTargetsUi` getter 每次重组读文件解析 | `app/src/main/java/xin/dshaa/nativeapp/chat/AppViewModel.kt:9517-9524, 6406-6408, 10197`、`app/src/main/java/xin/dshaa/nativeapp/data/LoadingSnapshotStore.kt:79-133` | 快照刷新/持久化改 `withContext(Dispatchers.IO)`；内存缓存快照并供 `loadingTargetsUi` 使用 |
| 9 | **主线程解析 `plugins.json` + 安装**：`PluginStore.list()` 无缓存，每次调用重读解析；在 ViewModel 构造（:614）、`importPlugin`（`launch` 内无 IO 切换，安装会解压 zip 并 QuickJS 干跑）、`setPluginEnabled`/`deletePluginInternal`、`PluginPageScreen.kt:106` / `FloatingWindowScreen.kt:889` composition 中调用 | `app/src/main/java/xin/dshaa/nativeapp/data/PluginStore.kt:62`、`app/src/main/java/xin/dshaa/nativeapp/chat/AppViewModel.kt:614, 10174-10197, 10268, 10279` | `PluginStore` 缓存解析结果（写时失效）；安装/卸载/列表全部切 IO；首屏异步加载 |
| 10 | **主线程 `runBlocking`**：`shellCommand("goal", …)` 走 `onMainBlocking(4_000)` 内部 `runBlocking { pauseGoal()/... }`，`mutateGoal` 有最多 3 次 IO 往返；超时后主线程块仍在跑 | `app/src/main/java/xin/dshaa/nativeapp/chat/AppViewModel.kt:8146, 8270-8278, 8334-8350, 5700-5708` | 移除主路径 `runBlocking`，改为 `viewModelScope.launch` 异步回包，或把存储状态预取到 IO |
| 11 | **Chat 流式每 token 全量重算**：`rows = buildRows(visible)` 新列表、`results` 新 Map 经 `associateBy` 全量重建并传给每个 `AssistantTurn`/`ToolCallCard`；`collectTurnFiles` 的 `remember(messages, results, …)` 因 `results` 新实例每 token 重跑；`Markdown.kt:152` 每 token 整篇 `parseMarkdown`（O(n²)） | `ui/native-shell/src/main/java/xin/dshaa/nativeapp/ui/chat/ChatScreen.kt:497-538, 2822, 2936, 2944-2953`、`ui/native-shell/src/main/java/xin/dshaa/nativeapp/ui/chat/Markdown.kt:152` | 结果按 toolCallId 保持稳定 Map（`derivedStateOf` / 传 lookup+id）；行列表按 message id 增量；流式期间只渲染增量尾部纯文本、结束后再整篇解析 |

### A2. P2（性能 / 交互 / 稳定性，按模块）

**UI（Compose）**
- `ChatScreen.kt:3605-3650`：`collectTurnFiles` 在 composition 里做 `File(...).canonicalPath`（系统调用）与每工具调用 `parsePresentedFiles` JSON 解析 → 移到 IO + 按 toolCallId 缓存。
- `WebViewShellScreen.kt:69, 78`：在 composition 调 `shellSignature(vm)`（`PluginShellScreen.kt:214-247` 遍历全部 messages + boundary sessions），`snapshotFlow` 重复遍历；任意 `statusText` 变化都触发整壳重组与 O(n) 串构建 → `derivedStateOf` / 增量签名 / 比较旧值。
- `WebViewShellScreen.kt:312-314, 344-352`：`root.innerHTML !== html` 全量替换 DOM，并无条件 `scrollTo(body.scrollHeight)` + 永久 rAF 在高度变化时强制滚到底 → 按 id 增量 patch、仅在用户贴底时跟随、去掉 rAF。
- `NativeShellRoot.kt:484-488, 519`：动画值 `subAlphaState` 在 composition 读取，140ms 退出动画每帧触发根重组 → `derivedStateOf` 或 `snapshotFlow` 门控。
- 触控目标 < 48dp 且部分无语义/stale lambda：`ChatScreen.kt:2986-3008`（24dp/38dp）、`:671, 715, 739, 746, 752`（40dp）；`ChatComposer.kt:544`（30dp）；`DshDrawer.kt:313`（30dp）；`PackagesScreen.kt:1079, 1147`（30dp）；`PrivacyScreen.kt:104` / `SettingsScreen.kt:147`（40dp）；`VirtualScreenPage.kt:261, 554, 564` 用 `pointerInput(Unit){detectTapGestures{onClick()}}` 无 role/语义/ripple 且捕获首 lambda → 用 `IconButton`/`clickable(role=Button)` + 最小触控尺寸；`pointerInput` 改 `clickable`。
- `WaterOrb.kt:204-447`：每帧新建 `FloatArray`、`Path`、`Brush`（`:233-234, 654-666, 669-692, 700-745`）→ `remember`/`drawWithCache` 预建。
- `ChatComposer.kt:496, 572, 258`：每重组新建 composable lambda；在 `BoxWithConstraints` 子组合算 `pillMax`；首次主线程 `McpConfigStore.get` 读 SharedPreferences + JSON（`McpConfigStore.kt:29-57`）→ 抽出普通 composable、IO 懒初始化。
- `ChatScreen.kt:1021, 2802, 3720-3736`：每次消息变化重解析最新 `todo_write` JSON；每个 `AssistantTurn` 重组都执行 `indexOfLast` → 按 toolCallId 缓存、父级算 finalIndex 传入。
- `ChatScreen.kt` 4530 行拆分建议：`collectTurnFiles`/`parseToolFilePath`/`presentedFileUri` → `ChatTurnFiles.kt`；消息操作行 + `AssistantTurn` → `ChatTurnRow.kt`；顶栏 → `ChatTopBar.kt`；todo 解析 → `TodoParsing.kt`；消息变换派生 → `ChatRows.kt`。
- `VirtualScreenOverlay.kt:144-161`（`ui/native-shell/.../device/shower/`）：`show()` 主线程 `latch.await(1500ms)`，主线程慢就误报失败；全屏 `dispatchKeyEvent`（:396-404）只转发 BACK(UP)；`:560` 仅全屏时 requestFocus，`:531-542`/`591-610` 退出/隐藏从不 `clearFocus()` → 改回调/Deferred、转发全部按键、退出时清焦点并收起 IME。
- `thirdparty/shower/.../ShowerController.kt:161-266`：每帧视频都做 `rememberParameterSet → extractAnnexBNals → maybeAvccToAnnexb` 且 `copyOfRange` 每个 NAL → 单遍扫描，仅对 5/7/8 类型切片，SPS/PPS 已缓存时跳过。

**Core**
- `PluginToolRuntime.kt:220-338`（及 `invokeCommand` 179-218）：每次插件工具调用都 `readText` + `PluginModule.transform` + new `PluginSandbox` + new cached thread pool + watchdog Thread + new QuickJs → 缓存 transform（按 path+mtime）、常驻 QuickJs 会话、共享 host 执行器。
- `TurnEngine.kt:1559-1565, 1643-1738`：压缩括号非异常安全 —— 先写 `compaction/prune` 再 `appendToolResultPruned`，若 replacement 为 null 残留无 replacement 的 prune 事件破坏 token 统计；`compactSurface` 只 `try` 包住 summarize，summary/checkpoint/end 写入抛错会留下未闭合的 `compaction/start` → 回滚 prune；提交序列包 try/catch + NonCancellable 写 `compaction/end{error}` 或事务化。
- `SessionRepository.kt:464-524`：`append` 每次 `events = events + appended` 复制整列表（O(n²)）；`persist()` 每个事件 `FileOutputStream(file, true).use` 写一帧并重开 → 生命周期内复用缓冲流，可变列表/分块持久化，turn 边界调 `flushDurable`。
- `TurnEngine.kt:485-511, 1246-1266`：每 ≤33ms tick `render()` 做 `toString()` + `calls.values.sortedBy` 重建全文/推理/blocks（O(n²)）；每个 text/thinking delta 都 `withContext(Dispatchers.IO){ chain.transformStreamDelta }` → StringBuilder 累积、合并 delta（16-33ms）或单专用线程。
- `ScheduleStore.kt:130-164`：`load()` 解析失败当空列表，后续 create/update/delete 会把损坏文件覆盖成空 → 区分缺失/损坏、隔离并报错、拒绝写入、保留 .bak。
- `PluginSandbox.kt:1043-1081`：`shellExec` 超时只 `process.destroyForcibly()`，`sh -c "sleep 600"` 子进程残留 → 复用 BashTool 的进程树 kill。
- `QuickJs.kt:127-234`：超时后 JS 线程仍被占住，后续调用全部排队超时；`QuickJsSession.close()` 的 `destroy future.get(3s)` 被 `runCatching` 吞掉，超时时原生 JSRuntime 泄漏；`QuickJs.evaluate` 关闭后报"设备不支持"误导文案 → 超时标记 session poisoned/受控重建，close 失败要可诊断。
- `SessionRepository.kt:104-110, 229-249`：损坏会话 load 静默 `getOrNull` 消失、无诊断；`restoreTrashed`/`purgeTrashed` 用 `File(root, "$TRASH_DIR/$dirName")` 信任调用方 dirName 无 `..`/分隔符校验 → 损坏隔离 + 帧抢救、dirName 仅 basename。

**App（并发/内存/生命周期）**
- `PluginResidentRuntime.kt:906, 988-995, 1043-1100`：常驻插件事件通道 `Channel(UNLIMITED)`，慢插件会让完整事件字符串无界堆积 → 有界（64-256）+ 明确溢出策略（合并投影事件/丢最旧 + 计数）。
- `AppViewModel.kt:2303, 4760-4768, 4811`：`lives` 保留所有打开过的会话（消息、附件、handle），切会话只 `attach` 不淘汰 → attach 时淘汰空闲项，只保留当前 + 运行中，可选后台 LRU 上限。
- `AndroidPluginHostBridge.kt:113, 137, 207, 291, 408-461, 545`：慢设备操作（OCR、终端、force-stop、手势、keyevent、截屏、memory 写）同步 `runBlocking` 在 QuickJS host 线程上 → 慢操作走 `callAsync` → JS Promise。
- `RemoteDsh.kt:368, 437-441`：`cachedChats` 无上限；每次流式 delta 都 `current.copy(messages = messages.values.toList())` 整列表拷贝 → 限制缓存（当前会话 + 小 LRU）、仅在终态/节流更新、复用不可变列表。
- `FloatingWindowManager.kt:183, 214-218`：OCR 全屏位图（8-15MB）保留到 destroy → 存前降采样（最长边 1600px），退出 OCR 模式及时 recycle。
- `PresetStore.kt:80-92` / `AppViewModel.kt:9167-9229`：保存/删除写文件仍在主线程 → 挪到 IO。
- 启动卡顿：`AppViewModel` 构造在主线程执行 `pluginStore.list()`、`RemoteDshController` 读 prefs、`builtinStore.ui()`；`DshApplication.kt:30, 66-69` 崩溃循环检查先于首帧读写 `plugins.json` → 拆到 IO + loading 状态、缓存内置 UI、精简崩溃检查。
- `AppViewModel` 11,661 行拆分建议：`SurfaceCommandHandler`（:8138-8350）、`PluginRegistryController`（:6406, :10170-10300, :9517-9568）、`PresetController`（:9100-9240）、`ScheduleController`（:5617-5668）、`DebugProbe`（:6443-6630, :8260-8500 仅 debug）→ 先移纯逻辑与 suspend 编排，`ChatSessionState` 写经窄 host 接口。

### A3. 稳定性（新发现，含本次修复的遗留）

| # | 问题 | 位置 | 建议 |
|---|---|---|---|
| 1 | **`pluginResidentRuntime.close()` 实际不释放 QuickJS**：`scope = viewModelScope`；ViewModel.clear 先取消 scope 再调 `onCleared()`，`close()` 里 `scope.launch(IO){ stop() }` 永不执行 → 每个常驻插件的原生 JSRuntime 与 `dsh-quickjs-resident` 线程泄漏；`starting` 中的启动不受 close 影响，完成后仍会 `residencies.put` | `AppViewModel.kt:11454-11482`、`PluginResidentRuntime.kt:706-708, 959-986`、`QuickJs.kt:214-234` | 在 scope 取消前同步关闭，或 `close()` 用独立 NonCancellable 作用域并同步关闭所有 session、对所有 starting 插件 bump 代次 |
| 2 | **代次号防慢启动有绕过窗口**：`startGen` 在异步协程读完源文件/transform/建 sandbox **之后**才采样（`:753-754`），若 `stop()` 发生在 `starting.add` 之后、采样之前，gen 已是新值，启动不会被丢弃；检查 `:895` 与 `residencies.put` `:925` 之间有 TOCTOU；`close()` 不 bump 代次 | `PluginResidentRuntime.kt:210, 288-295, 693-708, 753-754, 895-901, 925, 960` | 在 `sync()`/`start()` 同步段采样 `startGen` 传入协程；put 前持锁二次校验；close 时 bump 所有 starting 代次 |
| 3 | **TKA 前台服务握手仍可能有 `ForegroundServiceDidNotStartInTimeException`**：`stop()` 延迟条件 `starting && instance == null`，但 `instance = this`（:37）在 `startForeground`（:39）之前；非主线程并发 stop 时不 defer，直接 `stopService` 而 startForeground 尚未执行 | `app/src/main/java/xin/dshaa/nativeapp/chat/TurnKeepAliveService.kt:35-50, 227-238, 258-271` | 改为只看 `starting`（startForeground 后再清）；`onCreate` 后置 instance；start/stop/计数变更放同一同步区；`onCleared` 不绕过计数直接 stop |
| 4 | **`NodePluginHost.shutdown()` 不加锁**：与 `spawnLocked` 重启循环/`start()` 并发时可把新 process/bridge/State.Ready 写回，或旧引用 shutdown 后新进程残留；`monitor` 字段非 `@Volatile` | `NodePluginHost.kt:553-567, 143, 195-199, 214-220, 277-309, 702-707, 757-770`、`NodeHostBridge.kt:71-129` | shutdown 走同一 mutex 并取消 scope 后再同步；monitor 加 volatile 或纳入锁 |
| 5 | **onCleared 未清理 BigFish**（单例 `owners` 保留 `ChatSessionState`、foreground、可能陈旧 running 快照）；**内置 `MODEL_PROVIDER_DEEPSEEK`/`MODEL_PROVIDER_OPENAI` 未注销**（匿名 LlmProvider 捕获 AppViewModel，onCleared 只注销 plugin/node provider）；`DebugM86QueueProvider` 同样未注销 | `fish/BigFish.kt:57-93`、`AppViewModel.kt:1312-1329, 11468-11471`、`ClientPluginWindowService.kt:261` | onCleared 中 BigFish.reset/clear、注销内置 provider（按 id 存下并注销） |
| 6 | **会话主写入路径未原子化**：`persist()` 仍 `FileOutputStream(file,true).use` 普通追加；`flushDurable` 需显式调用；四处 move 无父目录 fsync；固定 `.tmp` 在 fsync 后 move 前被杀会留残留 | `SessionRepository.kt:143-150, 315-351, 464-528` | 追加路径复用缓冲流并在 turn 边界 flushDurable+fsync；move 后对父目录 fsync；启动清理陈旧 `.tmp` |
| 7 | **WebSearch 取消被转成 SearchException**：取消时 OkHttp 抛 `IOException("Canceled")`，先命中 `catch(IOException)` 被包成"搜索请求失败：Canceled"，CE catch 不可达 | `WebSearchClient.kt:100-115` | IOException 分支先检查 `currentCoroutineContext().isActive` 再重抛 CE |
| 8 | **`SessionAppendVetoed` 路径不补 pending tool_result**：可在 assistant(tool_use) 已落盘后发生，留下只有 tool_use 没有 tool_result 的会话；`PromptDeliveryFailure` 同样不补 | `TurnEngine.kt:1027-1045, 930-939, 1157-1174` | veto/异常路径也 appendToolResultTrusted 补齐 |
| 9 | 未用导入（`DshAccessibilityService.kt:12-13` 的 CountDownLatch/TimeUnit）；`PluginResidentRuntime.detach()` 无调用者（死代码，:219-222）；`QuickJsSession.close()` 被 executor 线程自身调用会等自己 3s | 各文件 | 清理或接线 |
| 10 | `OpenAiClient` 流中 `"error": "字符串"`（非对象）被忽略，已 start 时静默补 MessageStop 吞错；`retryable` 只进日志无消费者 | `OpenAiClient.kt:117-125, 209-218`、`AppViewModel.kt:11402` | 错误字段兼容字符串形态；要么实现重试要么去掉误导性的 retryable 语义 |
| 11 | `invokeOnCompletion { call.cancel() }` 默认 `onCancelling=false`：job 进入 Cancelling 要等自身完成才回调，而客户端在 `flowOn(IO)` 里阻塞 `call.execute()`，取消后 call.cancel 实际要等 execute 返回才触发 | `LlmClient.kt:107, 169`、`OpenAiClient.kt:69, 226`、`WebSearchClient.kt:100, 114` | 用 `invokeOnCompletion(onCancelling = true)`（或 `ensureActive` 配合）才能及时打断阻塞请求 |

### A4. 安全遗留（不在 changelog 中但仍有缺口）

- `tools/dsh-remote/helper.mjs:78-89`：仅首次生成才 256-bit；旧 token 文件 `length>=6` 直接沿用，**不强制轮换**；`--token 123456` 短码仍允许（帮助示例也是 `123456`）；无登录限速/失败退避（常量时间比对只防时序侧信道）；`/api/health` 现在要求 Bearer 头。
- 备份 `sanitizeRegistry` fail-open：`core/backup/.../NativeBackup.kt:438-458` 解析 `plugins.json` 失败（`runCatching{...}.getOrDefault(text)`）时原样导出 → 插件 `config`（可能含 API key）与绝对路径泄漏；导出包仍含 `approval_mode`/`base_url`；恢复侧 `config` 原样保留，且 `ui`/`agent`/`storage` 等自动权限在启用后无需再确认。
- WebView 只覆盖导航与普通资源加载：`shouldInterceptRequest` 管不到 WebSocket/WSS、WebRTC，也没有 CSP；`ClientPluginWindowService.serveAsset` 仍用 `contains("..")` 过滤；`WebViewShellScreen.kt:227, 268` 的 `JSON.parse` 对非 JSON/空值会直接抛异常导致壳白屏，且 `JSONObject.quote` 不转义 U+2028/2029。
- `file_paths.xml` 删 root-path 后，`fs:any` 授权插件对私有目录/根路径之外的 `file.open`/`file.share` 会在 `getUriForFile` 失败（功能回归，未在 changelog 说明）。
- `PluginSandbox` multipart 文本字段预算按 `content.length`（UTF-16 字符数）而非 UTF-8 字节数，中文/emoji 可把真实 body 撑到 3-4 倍（约 96-128MB）；`zstd` 解压超限/失败不回滚已写出的部分文件。
- `PluginSandbox` hostCall 是**前缀族**放行（`device.*`/`ui.*`/`app.*`/`memory.*`/`terminal.*`），不是逐方法白名单；`app.*` 是死前缀；`zstd`/`ocr`/`surfaceCommand` 仍有专用通道（各自权限门）；`fsRename` 对 source 也要求 write=true，只读文件不能 rename（行为变严，未说明）。
- `PluginPermissions` 用 `startsWith("fc")`/`startsWith("fd")` 判 hostname 私网，会误杀 `fc2.com`、`fdic.gov` 等合法域名；全数字 host 也被判 local。
- 已确认 `allowBackup=false`、`mixedContentMode=NEVER_ALLOW`、`allowFileAccess/contentAccess=false` 等做得对（见 A6）。
- `AppViewModel` 搜索结果解析与 `WebSearchClient` 取消语义见 A3 #7。

### A5. 构建、发布与工程化

| # | 问题 | 建议 |
|---|---|---|
| 1 | **SDK 版本落后**：`compileSdk=34`、`targetSdk=34`（`app/build.gradle.kts:11, 17`）、AGP 8.6.1 / Kotlin 2.0.21、Compose BOM 2024.09.03；Play 自 2025-08 起要求 target 35+，Android 15/16/17 的 FGS/edge-to-edge/16KB 规则逐渐收紧 | 升 compileSdk/targetSdk 到 35/36，AGP ≥ 8.7、Kotlin 2.1+、当前 BOM；验证 edge-to-edge 与 16KB（已对齐） |
| 2 | **无 CI、无 lint/detekt/ktlint**：无 `.github/`，无 detekt/ktlint 配置；405 篇 `docs/` 与 54 个 dev 脚本掩盖了 53 文件未提交 | GitHub Actions：`assembleDebug`、`test`、`lint`、`assembleRelease`（签名 secret）、detekt/ktlint + `git status` 守卫 |
| 3 | **测试覆盖断层**：`ui:design`/`ui:native-shell`/`ui:shell-api` 无测试文件与 `testImplementation`；`thirdparty:shower`/`thirdparty:terminal` 无测试；`support` 有 junit 无测试；仅两个 instrumentation 测试（ImageNormalizer、QuickJs），无 Compose/UI instrumentation、无 release 冒烟 | 给 UI 模块补 `testImplementation` + 单测；给 overlay/WebView/back-nav 补 androidTest；加 release 构建冒烟 |
| 4 | **APK 体积**：debug 通用 APK 150.8MB（158,100,089 字节）。解压构成：`lib` 94.8MB（`libnode.so` 47.4MB、x86/x86_64/armeabi OCR 11MB×3）、`assets` 75.5MB（`ubuntu-noble-aarch64-pd-v4.18.0.tar.xz` 61.2MB）、34 个 dex（debug 未裁剪）；无 ABI splits | Release 按 ABI splits 或 `arm64-v8a` only（工具链只支持 arm64）；按需下载 Ubuntu rootfs；启用 R8 完整模式；CI 记录体积基线 |
| 5 | **proguard 规则过宽/冗余**：`-keep class org.apache.sshd.** { *; }`、`ftpserver.**`、`shower.**`、`showerclient.**`、`shizuku.**`、`moe.shizuku.**` 整包全成员保留；`* extends AndroidViewModel` 与 `* extends ViewModel` 规则重复；`dontwarn` 在依赖真实存在时多余 | 收窄为构造器/反射方法级的 keepclassmembers；去掉重复规则；用 release 产物 + mapping 验证 R8 后反射可达性 |
| 6 | **README 数字自相矛盾**：一处 `运行时约 358MB→解压 1.2GB`（`README.md:138`），另一处"解压约 25MB 运行时"（`README.md:164`）；`app/src/main/assets/node/runtime.zip` 入 git时被忽略（assets 实际 56 文件/10.8MB） | 以实际版本数据统一 README 数字，说明 runtime 首次下载/解压大小 |
| 7 | **仓库卫生**：405 篇 `docs/`（设计/发布历史）、54 个 dev-only 脚本 `tools/`（`cdp-pet-*`、`m86*` 检查器等）在主干无 CONTRIBUTING 说明（README 仅称"开发/发布脚本"） | 把 `tools/` 标注/移至 `tools-dev/` 或加说明并清理一次性探针；归档旧 docs |
| 8 | **DeviceShell 回退路径**：`installLauncher` 回退复制到 `filesDir/bin/operit_shell_exec` 并 `setExecutable(true,true)`，但 targetSdk 34 下 filesDir 在 Android 10+ 为 noexec，该路径大概率死路/易误导；且 SHA-256 仅比较源与副本、两边为 null 时 fail-open，存在检查-执行窗口 | 删除回退或给出明确"无法执行"原因；若要校验应固定已知摘要 |

### A6. 已确认健康（无需改，避免重复排查）

- `TurnKeepAliveService`：`stopListener` 在 `onCleared` 清空（:11459），`instance` 在 onDestroy 清空，wake lock 释放 + 2h 上限，启动/停止竞争由 `fgsLock`/`stopPending`/`starting` 处理（存 A3 #3 的残余窗口）。
- `SessionWriterBarrier` 有界且 worklist 正确；`SessionLifecyclePolicy` 纯函数无状态。
- 悬浮窗 teardown 移除 handler 回调、取消 scope、recycle 位图、销毁 lifecycle owner（:214-218）；OCR 引擎可取消。
- `RemoteDshClient` 每控制器持有一个 OkHttpClient，在 `invalidateTransport`/`close` 中关闭；scope 在 `close` 取消。
- 插件包校验（`PluginPackage.read`）：64MB/5000 项/32MB 单项/64MB 总/压缩比/路径/重名校验扎实。
- `PromptQueueStore`：16MB 上限 + 版本 + 原子 tmp+sync+ATOMIC_MOVE + 去重 + 启动重置 CLAIMED 扎实。
- `RequestMiddlewareChain` 不可变链 + 强制 stream + 重抛 CE；`PluginRequestMiddleware` 每请求 JSON 编解码（仅每 delta 路径慢）。
- `LlmClient`/`OpenAiClient` 流式取消钩子/CE 重抛/中途错误帧/tool_calls index/usage delta 已处理（边界见 A3 #10/#11）。
- `WorkflowEngine` 取消与信号量正确；`PluginPermissions` IPv6 loopback 有测试（`PluginPermissionsTest.kt:233-239`）。
- `TurnEngine` repairToolPairs/hasToolResult 正确（`hasToolResult` 全表扫描 + 每调用 JSON 解析，属 P3 性能）。
- `PluginModel` registry 保存原子写 + 校验/合并；`NativeBackup` 恢复侧 `enabled=false` + `autoGrants` 正确（除 sanitizeRegistry fail-open）。
- 安全面：`allowBackup=false`、`mixedContentMode=NEVER_ALLOW`、`allowFileAccess/contentAccess=false`、`WebView` URL 固定 `dsh-plugin.local`、Node 安装 staging/zip-slip 校验、Node host env/PATH/token 隔离、`local.properties` 已忽略、Gradle wrapper 8.9 与 AGP 8.6.1 匹配。
- 16KB：当前 debug APK 内 `arm64-v8a` 13 个 `.so` 的 PT_LOAD 对齐均为 `0x4000` 或 `0x10000`（已独立复核）；只有 `armeabi-v7a`/`x86`/`x86_64` 未校验（影响低）。
- 关键活动：`MainActivity` 只把 adb debug extras 放在 `BuildConfig.DEBUG`；`onNewIntent` 悬浮球开关仅 debug；`Application` 的 `DeviceShell` 初始化不在本次变更内。
- 无死代码误伤：`ChatScreen` 的 `derivedStateOf` 隔离、`DshDrawer` 的 `remember(sessions)` groupBy、`Avatar` 解码 IO+LruCache、`VirtualScreenPage` 截图解码 IO、`MemoryGraphView` 的 `rememberUpdatedState`+keyed pointerInput 均正确。

---

## B. `FIX_CHANGELOG.md` 逐条核验

> 判定标准：**属实** = 代码存在且效果基本成立；**部分属实** = 改动存在但描述夸大/覆盖不全/有绕过；**不实** = 与代码不符；**无法验证** = 仓库内无证据。以下行号为 `FIX_CHANGELOG.md` 行号。

### B1. 闪退修复与 16KB（L13-16）

| 行 | 判定 | 说明 |
|---|---|---|
| L13 主线程回调 | **属实** | `onResidentStarted`（`AppViewModel.kt:746-757`）、`syncKeepAlive`（:6341-6345）、`wakeOwner`（:10639-10644）均切 `Dispatchers.Main.immediate`；残余：`wakeOwner`→`wakeChildAgent` 仍在 `Dispatchers.Default` 调 `engine.startTurn(runtime.ui, …)` |
| L14 `pty` max-page-size | **属实** | `thirdparty/terminal/src/main/jni/CMakeLists.txt:10`；APK 内 `libpty.so` 对齐 `0x4000` |
| L15 `libshower_shell_exec.so` NDK 26 重建 | **属实** | `.comment` 为 `based on r487747d, clang 17.0.2`（NDK r26.1 系），APK 内哈希一致，对齐 `0x4000` |
| L16 ML Kit 16.0.1 / 13 个 so 对齐 / pageSizeCompat / 弹窗 | **部分属实** | 依赖与 13 个 arm64 so 对齐属实（已独立复核）；`pageSizeCompat=4→0` 与"彻底消除弹窗"在仓库无配置、无 logcat/录屏证据，**无法验证** |

### B2. 安全修复（L27-46）

| 行 | 判定 | 说明 |
|---|---|---|
| L27 沙箱与权限 | **部分属实** | hostCall 是前缀族放行而非逐方法白名单；`fsUnzip`/`fsFile` canonical 校验基线已有；软链接拒绝仅 `fsCopy`/`fsZip` 的 `walkTopDown`，`fsRename` 只加了 source 也需 write=true（行为变严）；DNS 解析后 SSRF 检查存在 fail-open、DNS 重绑定、IPv6 映射字面量绕过、`fc*`/`fd*` 域名误杀；multipart 头注入已挡但文本预算按 UTF-16 计数可放大 3-4 倍 |
| L28 AndroidPluginHostBridge | **基本属实** | 包名/按键正则、zstd 128MB 上限、截图 recycle 真实；小瑕疵：zstd 失败不回滚已写部分输出；包名正则要求至少一个点 |
| L29 撤销 AI 授权 | **属实（措辞偏满）** | `undoAiPluginGrant`（`AppViewModel.kt:10390-10409`）调用 `invalidate→stop` 立即生效；重建是下一次 `sync` 懒执行；且只撤销 `lastAiGrant` 一个插件，多插件授权场景需另查全部撤销路径 |
| L34 WebView / CORS / 路径 / JS | **部分属实** | 导航与普通资源拦截、CORS 收紧为 `https://dsh-plugin.local`、media 回退 canonical 校验、`allowFileAccess/contentAccess=false`、`mixedContentMode=NEVER_ALLOW` 均真实；WebSocket/WSS、WebRTC 无覆盖、无 CSP；`JSON.parse` 改动属防御性（基线值本为宿主生成 JSON），新写法对非 JSON/空值会抛异常；`serveAsset` 仍用 `contains("..")` |
| L35 删除 root-path | **属实** | `file_paths.xml` 已只剩 files/cache/external；副作用：`fs:any` 插件对这三者之外的 `file.open`/`file.share` 会失败（未说明） |
| L36 allowBackup / DEBUG 悬浮球 | **属实** | `AndroidManifest.xml:38` allowBackup=false；`MainActivity` 冷启动 + onNewIntent 均 `BuildConfig.DEBUG` 门控；建议按 targetSdk 35+ 复核 Android 12+ D2D/厂商备份并补 `dataExtractionRules` |
| L37 DeviceShell 直接执行 / SHA-256 / stderr | **部分属实，含不实陈述** | 直接执行只读 nativeLibraryDir 真实；stderr 排空真实；**"替代需 API 33 的 `nullOutputStream()`"不实**（基线无此调用，仅出现在新增注释）；TOCTOU 未消除（hash 只比源与副本、nullable fail-open、可写副本仍有检查-执行窗口）；回退路径在 filesDir 上大概率 noexec |
| L38 DocumentsProvider | **部分属实（归因不实）** | documentId 的 canonical 校验基线已有；本次真实修复是 `displayName` 注入校验（`requireSafeDisplayName`）与 `isChildDocument` 兄弟目录前缀误判（`/root/a` 匹配 `/root/ab`） |
| L43 备份导出/恢复 | **基本属实，有漏项** | 导出剥离 `SECRET_KEYS`/`debug_*`/profile token、恢复 16MB 上限/`enabled=false`/仅 autoGrants/禁止覆盖 `approval_mode`、`base_url` 均真实；`sanitizeRegistry` 解析失败 fail-open 原样导出 `config`/绝对路径；导出包仍含 `approval_mode`/`base_url`；恢复保留 `config`，`ui`/`agent`/`storage` 等自动权限启用即生效 |
| L44 WebFetch / Curl | **部分属实** | WebFetch 4MB 上限、取消联动、初始 DNS 内网拦截真实；**重定向 SSRF 未挡住**（`followRedirects(true)` 使检查发生在请求之后，仅查最终 host 且只看 `finalHost != host`）；`isBlockedAddress` 覆盖不全（缺 192.0.0.0/24、198.18.0.0/15、240.0.0.0/4、NAT64/6to4/Teredo 等）；CurlTool 跨域/HTTPS 降级剥 4 个头（authorization/cookie/proxy-authorization/x-api-key）真实，但其余认证头（X-Auth-Token、Api-Key、自定义头）不剥、307/308 带原 body、完全无内网 SSRF 防护 |
| L45 Node 安装 / 脱敏 / 工具校验 | **部分属实** | staging 替换在但非原子（两次 rename 之间 target 不存在，无启动清理残留 `.backup-*`/`.staging-*`；target 不存在且 addModule 抛错时不回滚新 target）；"软链接逃逸检查"实际在**打包器** `NodeHostTools.kt:1103-1124`（安装侧 zip-slip 校验基线已有）；日志脱敏真实但只在 `NodeHostTools.kt:841-858`，UI/审计路径绕过（A1 #7）；**"加固 Node 宿主工具校验"无对应改动**（三个文件 diff 中无工具参数/返回校验，`NodePluginHost` 改动是取消/崩溃处理） |
| L46 helper.mjs | **基本属实，有条件** | 256-bit 仅首次生成；旧 token `length>=6` 沿用不轮换；`--token` 短码仍允许；`timingSafeEqual` + 常量时间、`/api/health` 鉴权、WebSocket upgrade 鉴权均真实；`RemoteDsh.kt:110-116` 已发 Bearer 头，客户端兼容；无登录限速 |

### B3. 稳定性（L56-60）

| 行 | 判定 | 说明 |
|---|---|---|
| L56 QuickJS | **部分属实** | `pending_`/`then` 释放、`ReentrantReadWriteLock`、close 前 interrupt、20ms 下限均真实且无死锁；但 `QuickJsSession.close()` 的 `get(3s)` 失败被 `runCatching` 吞掉 → 原生 JSRuntime 泄漏（概率改善非保证）；`QuickJs.evaluate` 关闭后错误文案误报"设备不支持"；写锁会阻塞等待在跑的脚本结束（UI 线程 close 会卡）；未记载改动：`js_bridge.cpp:459` 内存上限 256MB→128MB |
| L57 DshAccessibilityService | **部分属实** | `suspendCancellableCoroutine`+5s 超时、软件 ARGB_8888 副本、`@RequiresApi(30)` 拆分真实；**"保证 API 26-29 不触发 NoClassDefFoundError"夸大**（基线 `screenshot()` 已有 SDK<30 早退，原路径本就不执行 30+ API）；"线程池"实为单线程 daemon executor；`CountDownLatch`/`TimeUnit` import 未清理 |
| L58 原子写 | **部分属实（覆盖范围夸大）** | ScheduleStore/ProjectionCheckpoints/PluginModel/备份 registry 的 tmp+fsync+ATOMIC_MOVE 真实；**会话主追加路径 `SessionRepository.persist` 仍是普通 append，未原子化**；move 后无父目录 fsync；固定 `.tmp` 无残留清理；`appendRaw` 新增 `check(!readOnly)` 是与 trusted 兜底叠加的行为变更，未记载 |
| L59 共享 OkHttp / 取消 / 流错误 / 中间件 / trusted | **部分属实** | 共享 client、`cancelHandle.dispose`、CE 重抛、OpenAI 流中 error 处理、中间件 IO、取消/通用异常补 trusted 均真实；问题：`invokeOnCompletion` 默认非 `onCancelling` 无法及时打断阻塞 `execute()`；`WebSearchClient` 取消时 `IOException("Canceled")` 先命中 IOException catch 被包成 SearchException；OpenAI error 为字符串时忽略且已 start 会静默补 MessageStop；`SessionAppendVetoed` 路径不补 pending tool_result；只读会话取消兜底会抛 `IllegalStateException` 跳过清理；未记载：`TurnEngine.kt:1077-1081` finally 标题写入改 NonCancellable+IO+runCatching |
| L60 常驻运行时/Node/TKA/onCleared/子代理/悬浮窗 | **部分属实，多处可绕过**（本行 6 件事中 3 件有实质问题） | 代次号采样过晚（stop 发生在采样前则无效）、检查/put 非原子、`close()` 不处理 starting 且不 bump 代次；线程池 core=2/max=8/队列 256 有界但 AbortPolicy 未捕获，拒绝时 JS 异步回调无回执；`NodePluginHost.watchForCrash` 加锁真实但 `shutdown()` 不加锁；TKA 握手 `starting && instance == null`（instance 提前置位）窗口仍在、count/stop 非原子、`onCleared` 绕过计数；**`onCleared` 调 `pluginResidentRuntime.close()` 因 viewModelScope 先取消而空转**（QuickJS 原生泄漏）、BigFish 未清、内置 LlmProvider 未注销；AgentRegistry 实际仅 5 行 jobs map 竞态修补（真实但"生命周期清理"夸大）；悬浮窗 destroy 清理 handler/OCR 位图真实，`startScreenOcr` 的 `runCatching` 仍吞 CE |

### B4. UI 性能与交互（L70-76）

| 行 | 判定 | 说明 |
|---|---|---|
| L70 derivedStateOf / badgeFor | **基本属实** | `NativeShellRoot.kt:549-552, 565, 357-365`、`NativePageDispatch.kt:111-117` 实现正确；`messages` 是 SnapshotStateList，流式写仍使 derived 失效重算，但只在空↔非空翻转时重组壳；drawer 内 :333-334 仍直读 sessionId/sessions（符合预期） |
| L71 ChatScreen buildRows / key / speakText | **部分属实（有新回归）** | `java.time` 零 Calendar、唯一 key、speakText 生命周期修复均真实；**回归**：`createdAt <= 0` 的 `epochDay` 哨兵值导致生成 `Day(label="")` 空分隔胶囊；speakText 残余：`ttsRef` 不清空、`onInit` 早于赋值时既不播又要等 120s 兜底才 shutdown、快速连点两引擎叠播、`engine.speak` 返回码未检查 |
| L72 ChatComposer 稳定 key | **属实** | `ChatComposer.kt:433, 457` 分别以 `attachmentId`、`name` 为 key，`name` 在加入时已去重 |
| L73 focusRings / GlassSurface | **部分属实** | focusRings 移入 `drawBehind` 读取（`Effects.kt:140-152`）真实；GlassSurface（`Glass.kt:419-438`）只是把 `liquidGlass(...)` 调用从分支前移进分支内，每分支仍各创建一次，**纯结构重构无性能收益** |
| L74 IO 搬迁 / inSampleSize | **部分属实** | Workspace 列目录、文件/图片预览、VirtualScreen 解码均搬 IO，preview `inSampleSize` 真实；**回归**：列表初始 `emptyList()` 首帧闪空、`relativePath` 用 `current` 而非回退后的 `f`、图片/文本预览加载期落入 `else` 误显示"不能直接预览"；**MCP 导入只搬了读文件**（`PackagesScreen.kt:185 mcp.importJson(text)` 仍在 Main，JSON 解析+校验+`persist` 在主线程）；VirtualScreen 截图位图替换时不 recycle（旧问题）；changelog 中 `MemoryGraphView` 路径写错（实际 `ui/native-shell/.../memory/MemoryGraphView.kt`） |
| L75 MemoryGraph / 悬浮球 / 全屏窗 | **属实** | `CROSS_FOLDER_DASH_EFFECT` 常量已复用、点击全节点日志循环已删（其他 debug 日志仍在）、悬浮球粒子按需运行且 front 粒子绘制 bug 已修、全屏 TTS 依赖改为 `(id, streaming)` 已修 |
| L76 ModelConfig 取消/URL | **部分属实** | URL 公式与客户端正确；"实际请求 URL"在模型通道（`llmProviderId`）与密钥通道（`providerId`/`protocol`）不一致、插件 provider 或 debug `debug_llm_provider` 覆盖时不成立；取消 `finally` 无 job 归属校验 → 快速"取消→再测"旧 job 清掉新 job 状态并可并行多个测试 |

### B5. 发布构建（L84）

- `isMinifyEnabled=true`、`isShrinkResources=true`、proguard 文件引用、desugar 保留：**属实**。
- "减小正式版 APK 体积/提升性能"：**无法验证**（仓库无 release APK/mapping，仅存在 debug APK 158,100,089 字节）。
- proguard 规则过宽/冗余见 A5 #5；`proguard-rules.pro` 与 `FIX_CHANGELOG.md` 均未跟踪。

### B6. 验证结果汇总（L90-94）

- L90 单测：`app/build/test-results` 与 7 个 core 模块共 837 tests、0 failures/errors/skipped **确实存在**；但时间戳 18:12:22 早于部分仍被修改/重建的产物（`libshower_shell_exec.so` 21:18、`app-debug.apk` 21:19），**不能证明是最终工作树上的测试结果**；本次只读审计未重新执行 Gradle（未验证）。
- L91 `assembleDebug` 成功 + 13 个 arm64 so 对齐：APK 存在、对齐已独立复核通过（仅覆盖 arm64，其他 ABI 未校验）。
- L92-94 真机 vivo Android 17 / `pageSizeCompat=0` / 504ms / 0 crash：仓库内无 logcat/设备记录，**无法验证**。
- 文档级自查：`git diff --shortstat b8ff4c9` = `53 files changed, 1373 insertions(+), 485 deletions(-)` 与文档一致；但实际未跟踪文件为 2 个（`app/proguard-rules.pro` 与 `FIX_CHANGELOG.md`），且全部未提交。

---

## C. 建议执行顺序

1. **当天**：提交全部修复（含 `proguard-rules.pro`、`FIX_CHANGELOG.md`）；加 release signing 配置与一个产出 signed release + mapping 的构建。
2. **本迭代**：修 A1 的 3 处 SSRF（#3/#4/#5）、`js_bridge.cpp:666` UB（#6）、Node 日志脱敏统一出口（#7）；修 A3 的 onCleared 常驻运行时泄漏（#1）与代次号绕过（#2）、TKA 握手（#3）。
3. **下一迭代**：主线程 I/O（#8/#9/#10）与 Chat 流式性能（#11）；修本次引入的回归（ChatScreen 空日期胶囊、Workspace 首帧/路径/预览误报、ModelConfig 取消竞态、只读会话 trusted 兜底）。
4. **随后**：工程化（CI、lint/detekt、测试补全、SDK 升级）与 APK 减重/README 数字统一。

> 说明：本报告的所有结论来自静态代码与二进制审计；涉及运行时行为（SSRF 实际可达性、R8 裁剪结果、真机 16KB 弹窗、真机启动耗时）的项建议在真机/CI 上补验证后再关闭。
