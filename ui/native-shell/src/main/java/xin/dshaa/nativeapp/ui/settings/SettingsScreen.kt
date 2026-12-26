package xin.dshaa.nativeapp.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Phonelink
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xin.dshaa.nativeapp.data.GitHubAuth
import xin.dshaa.nativeapp.ui.shell.slots.SlotDock
import xin.dshaa.ui.design.component.SettingsCard
import xin.dshaa.ui.design.component.SettingsGroup
import xin.dshaa.ui.design.component.SettingsNavRow
import xin.dshaa.ui.design.glass.Candy
import xin.dshaa.ui.design.glass.ClearType
import xin.dshaa.ui.design.glass.GlassCircle
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.WashPanel
import xin.dshaa.ui.design.glass.clear
import xin.dshaa.ui.design.glass.glassBar
import xin.dshaa.ui.design.glass.pressable
import xin.dshaa.ui.design.glass.typingLayer
import xin.dshaa.ui.design.theme.DshTheme2
import xin.dshaa.ui.shellapi.BuiltinPageIds
import xin.dshaa.ui.shellapi.data.SettingsStore

private data class SettingsEntryItem(
    val id: String,
    val groupTitle: String,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val keywords: String,
    val onClick: () -> Unit,
)

private data class SettingsCategorySection(
    val title: String,
    val icon: ImageVector,
    val items: List<SettingsEntryItem>,
)

/**
 * 设置首页（重构后的六大清晰分类 + 顶部状态总览 + 实时搜索）：
 * 1. AI 模型与助手（合并重复模型入口）
 * 2. 工作区与扩展
 * 3. 设备与远程
 * 4. 外观与交互
 * 5. 权限与数据
 * 6. 账号与关于
 *
 * M84-B：所有页面入口仍严格按 `screenEnabled(pageId)` 过滤；整组关闭时不渲染空壳。
 */
@Composable
fun SettingsScreen(
    settings: SettingsStore,
    onOpenDrawer: () -> Unit,
    /** 滚动位置由外层持有：进二级页再返回时不再跳回顶部（M74）。 */
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(),
    /** 宽屏侧边栏常驻时隐藏 ☰（抽屉已经一直显示）。 */
    menuVisible: Boolean = true,
    /** app 版本号（宿主传入；UI 模块不依赖 app BuildConfig）。 */
    versionName: String = "",
    onOpenModelConfig: () -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenBehavior: () -> Unit,
    onOpenAppearance: () -> Unit = {},
    onOpenPrivacy: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenMigration: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenSessions: () -> Unit,
    onOpenWorkspaces: () -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onOpenRemote: () -> Unit = {},
    onOpenFeature: (String) -> Unit = {},
    screenEnabled: (String) -> Boolean = { true },
    currentWorkspaceName: String = "",
    onOpenAbout: () -> Unit,
) {
    val c = DshTheme2.colors
    val context = LocalContext.current
    val github = remember { GitHubAuth.get(context) }
    var showGitHubLogin by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val provider = SettingsStore.providerOf(settings.providerId)

    val modelOn = screenEnabled(BuiltinPageIds.ModelConfig)
    val assistantOn = screenEnabled(BuiltinPageIds.Assistant)
    val behaviorOn = screenEnabled(BuiltinPageIds.Behavior)
    val workspacesOn = screenEnabled(BuiltinPageIds.Workspaces)
    val memoryOn = screenEnabled(BuiltinPageIds.Memory)
    val packagesOn = screenEnabled(BuiltinPageIds.Packages)
    val agentsOn = screenEnabled(BuiltinPageIds.Agents)
    val jobsOn = screenEnabled(BuiltinPageIds.Jobs)
    val terminalOn = screenEnabled(BuiltinPageIds.Terminal)
    val virtualScreenOn = screenEnabled(BuiltinPageIds.VirtualScreen)
    val accessibilityOn = screenEnabled(BuiltinPageIds.Accessibility)
    val permissionsOn = screenEnabled(BuiltinPageIds.Permissions)
    val remoteOn = screenEnabled(BuiltinPageIds.RemoteDsh)
    val sessionsOn = screenEnabled(BuiltinPageIds.Sessions)
    val backupOn = screenEnabled(BuiltinPageIds.Backup)
    val migrationOn = screenEnabled(BuiltinPageIds.DataMigration)
    val skillsOn = screenEnabled(BuiltinPageIds.Skills)
    val privacyOn = screenEnabled(BuiltinPageIds.Privacy)
    val aboutOn = screenEnabled(BuiltinPageIds.About)

    val themeSummary = when (settings.themeMode) {
        "light" -> "浅色模式"
        "dark" -> "深色模式"
        else -> "跟随系统"
    }
    val approvalSummary = if (settings.approvalMode == "auto") "自动允许工具" else "写操作每次询问"

    val sections = buildList {
        // 1. AI 模型与助手
        val aiItems = buildList {
            if (modelOn) {
                add(
                    SettingsEntryItem(
                        id = "model",
                        groupTitle = "AI 模型与助手",
                        icon = Icons.Rounded.Api,
                        title = "模型与参数配置",
                        subtitle = "${provider.name} · ${settings.model}",
                        keywords = "model api key deepseek openai protocol temperature token 模型 提供商 密钥 参数",
                        onClick = onOpenModelConfig,
                    ),
                )
            }
            if (assistantOn) {
                add(
                    SettingsEntryItem(
                        id = "assistant",
                        groupTitle = "AI 模型与助手",
                        icon = Icons.Rounded.SmartToy,
                        title = "助手与角色配置",
                        subtitle = "当前：${settings.assistantName}",
                        keywords = "assistant persona prompt 角色 人设 提示词 开场白",
                        onClick = onOpenAssistant,
                    ),
                )
            }
            if (memoryOn) {
                add(
                    SettingsEntryItem(
                        id = "memory",
                        groupTitle = "AI 模型与助手",
                        icon = Icons.Rounded.Memory,
                        title = "记忆库",
                        subtitle = "跨会话长期记忆与关系图谱",
                        keywords = "memory graph 记忆 图谱 长期记忆",
                        onClick = { onOpenFeature(BuiltinPageIds.Memory) },
                    ),
                )
            }
            if (agentsOn) {
                add(
                    SettingsEntryItem(
                        id = "agents",
                        groupTitle = "AI 模型与助手",
                        icon = Icons.Rounded.Groups,
                        title = "子代理",
                        subtitle = "查看与管理并行子代理会话",
                        keywords = "subagent agent 子代理 并行",
                        onClick = { onOpenFeature(BuiltinPageIds.Agents) },
                    ),
                )
            }
        }
        if (aiItems.isNotEmpty()) {
            add(SettingsCategorySection("AI 模型与助手", Icons.Rounded.SmartToy, aiItems))
        }

        // 2. 工作区与扩展
        val workspaceItems = buildList {
            if (workspacesOn) {
                add(
                    SettingsEntryItem(
                        id = "workspaces",
                        groupTitle = "工作区与扩展",
                        icon = Icons.Rounded.Workspaces,
                        title = "工作区管理",
                        subtitle = if (currentWorkspaceName.isBlank()) "按目录隔离会话与工具根目录" else "当前：$currentWorkspaceName",
                        keywords = "workspace cwd folder 工作区 目录 项目",
                        onClick = onOpenWorkspaces,
                    ),
                )
            }
            if (packagesOn) {
                add(
                    SettingsEntryItem(
                        id = "packages",
                        groupTitle = "工作区与扩展",
                        icon = Icons.Rounded.Widgets,
                        title = "包与扩展管理",
                        subtitle = "Operit 工具包、MCP 服务器与插件",
                        keywords = "packages plugin mcp node 包 插件 扩展",
                        onClick = { onOpenFeature(BuiltinPageIds.Packages) },
                    ),
                )
            }
            if (skillsOn) {
                add(
                    SettingsEntryItem(
                        id = "skills",
                        groupTitle = "工作区与扩展",
                        icon = Icons.Rounded.AutoAwesome,
                        title = "技能",
                        subtitle = "管理可复用的技能指令（SKILL.md）",
                        keywords = "skills skill.md 技能 指令 模板",
                        onClick = onOpenSkills,
                    ),
                )
            }
            if (jobsOn) {
                add(
                    SettingsEntryItem(
                        id = "jobs",
                        groupTitle = "工作区与扩展",
                        icon = Icons.Rounded.Schedule,
                        title = "后台任务",
                        subtitle = "查看运行中与定时后台作业",
                        keywords = "jobs schedule background 后台 任务 定时",
                        onClick = { onOpenFeature(BuiltinPageIds.Jobs) },
                    ),
                )
            }
        }
        if (workspaceItems.isNotEmpty()) {
            add(SettingsCategorySection("工作区与扩展", Icons.Rounded.Workspaces, workspaceItems))
        }

        // 3. 设备与远程
        val deviceItems = buildList {
            if (terminalOn) {
                add(
                    SettingsEntryItem(
                        id = "terminal",
                        groupTitle = "设备与远程",
                        icon = Icons.Rounded.Terminal,
                        title = "终端",
                        subtitle = "内置 Ubuntu / Shell 命令行环境",
                        keywords = "terminal bash ubuntu shell linux 终端 命令行",
                        onClick = { onOpenFeature(BuiltinPageIds.Terminal) },
                    ),
                )
            }
            if (virtualScreenOn) {
                add(
                    SettingsEntryItem(
                        id = "virtual_screen",
                        groupTitle = "设备与远程",
                        icon = Icons.Rounded.Phonelink,
                        title = "虚拟屏",
                        subtitle = "独立虚拟显示器与屏幕自动化",
                        keywords = "virtual screen shower display 虚拟屏 投屏",
                        onClick = { onOpenFeature(BuiltinPageIds.VirtualScreen) },
                    ),
                )
            }
            if (accessibilityOn) {
                add(
                    SettingsEntryItem(
                        id = "accessibility",
                        groupTitle = "设备与远程",
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "无障碍服务",
                        subtitle = "屏幕节点读取、点击与手势控制",
                        keywords = "accessibility a11y 无障碍 自动化 手势 读屏",
                        onClick = { onOpenFeature(BuiltinPageIds.Accessibility) },
                    ),
                )
            }
            if (remoteOn) {
                add(
                    SettingsEntryItem(
                        id = "remote",
                        groupTitle = "设备与远程",
                        icon = Icons.Rounded.Cloud,
                        title = "远程 DSH",
                        subtitle = "连接远程主机与同步远程对话",
                        keywords = "remote server lan token 远程 主机 同步",
                        onClick = onOpenRemote,
                    ),
                )
            }
        }
        if (deviceItems.isNotEmpty()) {
            add(SettingsCategorySection("设备与远程", Icons.Rounded.Devices, deviceItems))
        }

        // 4. 外观与交互
        val uiItems = buildList {
            if (behaviorOn) {
                add(
                    SettingsEntryItem(
                        id = "appearance",
                        groupTitle = "外观与交互",
                        icon = Icons.Rounded.Palette,
                        title = "主题和外观",
                        subtitle = themeSummary,
                        keywords = "theme dark light color glass 主题 外观 深色 浅色 玻璃",
                        onClick = onOpenAppearance,
                    ),
                )
                add(
                    SettingsEntryItem(
                        id = "behavior",
                        groupTitle = "外观与交互",
                        icon = Icons.Rounded.Tune,
                        title = "显示与交互行为",
                        subtitle = "$approvalSummary · 思考展开与流式选项",
                        keywords = "behavior approval thinking stream 行为 审批 思考 流式 工具权限",
                        onClick = onOpenBehavior,
                    ),
                )
            }
        }
        if (uiItems.isNotEmpty()) {
            add(SettingsCategorySection("外观与交互", Icons.Rounded.Palette, uiItems))
        }

        // 5. 权限与数据
        val dataItems = buildList {
            if (permissionsOn) {
                add(
                    SettingsEntryItem(
                        id = "permissions",
                        groupTitle = "权限与数据",
                        icon = Icons.Rounded.AdminPanelSettings,
                        title = "权限与系统能力",
                        subtitle = "悬浮窗、存储、电池优化与 Shizuku 状态",
                        keywords = "permission shizuku overlay battery 权限 能力 悬浮窗 电池",
                        onClick = onOpenPermissions,
                    ),
                )
            }
            if (sessionsOn) {
                add(
                    SettingsEntryItem(
                        id = "sessions",
                        groupTitle = "权限与数据",
                        icon = Icons.Rounded.Forum,
                        title = "对话历史管理",
                        subtitle = "浏览全部会话、检索与回收站恢复",
                        keywords = "sessions history trash 对话 历史 回收站",
                        onClick = onOpenSessions,
                    ),
                )
            }
            if (backupOn) {
                add(
                    SettingsEntryItem(
                        id = "backup",
                        groupTitle = "权限与数据",
                        icon = Icons.Rounded.FolderZip,
                        title = "备份与恢复",
                        subtitle = "导出脱敏备份包或从备份还原",
                        keywords = "backup restore export 备份 恢复 导出",
                        onClick = onOpenBackup,
                    ),
                )
            }
            if (migrationOn) {
                add(
                    SettingsEntryItem(
                        id = "migration",
                        groupTitle = "权限与数据",
                        icon = Icons.Rounded.Restore,
                        title = "旧版数据导入",
                        subtitle = "迁移早期版本的历史会话与设置",
                        keywords = "migration legacy import 迁移 导入 旧版",
                        onClick = onOpenMigration,
                    ),
                )
            }
            if (privacyOn) {
                add(
                    SettingsEntryItem(
                        id = "privacy",
                        groupTitle = "权限与数据",
                        icon = Icons.Rounded.DeleteSweep,
                        title = "隐私与数据清理",
                        subtitle = "查看本地存储占用并清理缓存",
                        keywords = "privacy cache storage clean 隐私 清理 缓存 空间",
                        onClick = onOpenPrivacy,
                    ),
                )
            }
        }
        if (dataItems.isNotEmpty()) {
            add(SettingsCategorySection("权限与数据", Icons.Rounded.Security, dataItems))
        }

        // 6. 账号与关于
        val accountItems = buildList {
            add(
                SettingsEntryItem(
                    id = "github",
                    groupTitle = "账号与关于",
                    icon = Icons.Rounded.AccountCircle,
                    title = "GitHub 账号",
                    subtitle = github.user?.let { "已登录 · ${it.login}" } ?: "未登录 · 点击登录 GitHub",
                    keywords = "github account login 账号 登录",
                    onClick = { showGitHubLogin = true },
                ),
            )
            if (aboutOn) {
                add(
                    SettingsEntryItem(
                        id = "about",
                        groupTitle = "账号与关于",
                        icon = Icons.Rounded.Info,
                        title = "关于 DSH 原生版",
                        subtitle = "版本 $versionName · LGPL-3.0",
                        keywords = "about version license 关于 版本 开源",
                        onClick = onOpenAbout,
                    ),
                )
            }
        }
        if (accountItems.isNotEmpty()) {
            add(SettingsCategorySection("账号与关于", Icons.Rounded.Info, accountItems))
        }
    }

    val normalizedQuery = searchQuery.trim()
    val filteredItems = remember(sections, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            emptyList()
        } else {
            sections.flatMap { it.items }.filter { item ->
                item.title.contains(normalizedQuery, ignoreCase = true) ||
                    item.subtitle.contains(normalizedQuery, ignoreCase = true) ||
                    item.groupTitle.contains(normalizedQuery, ignoreCase = true) ||
                    item.keywords.contains(normalizedQuery, ignoreCase = true)
            }
        }
    }

    val cl = clear
    Column(Modifier.fillMaxSize().background(Color.Transparent)) {
        // Artefact 悬浮液态玻璃顶栏：独立圆形菜单按钮 + 居中悬浮标题胶囊
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (menuVisible) {
                GlassCircle(onClick = onOpenDrawer, label = "打开侧边栏") {
                    Icon(Icons.Rounded.Menu, null, tint = cl.ink, modifier = Modifier.size(20.dp))
                }
            }
            Row(
                Modifier
                    .weight(1f)
                    .glassBar(shape = RoundedRectangle(22.dp), surface = cl.glass, blur = 12.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("设置", style = ClearType.Title, color = cl.ink, modifier = Modifier.weight(1f))
                if (versionName.isNotBlank()) {
                    Text("v$versionName", style = ClearType.Caption, color = cl.inkSoft)
                }
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            // 悬浮液态玻璃搜索栏（typingLayer 隔离光标重绘）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassBar(shape = RoundedRectangle(22.dp), surface = cl.glass, blur = 14.dp)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = cl.inkSoft, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = ClearType.Body.copy(color = cl.ink),
                    cursorBrush = SolidColor(c.brand),
                    modifier = Modifier.weight(1f).typingLayer(),
                    decorationBox = { inner ->
                        if (searchQuery.isEmpty()) {
                            Text("搜索设置项（模型、液态玻璃、权限、终端、备份…）", style = ClearType.Body, color = cl.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                    },
                )
                if (searchQuery.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .pressable(onClick = { searchQuery = "" }, role = Role.Button),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Close, "清空搜索", tint = cl.inkSoft, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (normalizedQuery.isNotEmpty()) {
                if (filteredItems.isEmpty()) {
                    SettingsCard {
                        Text(
                            "没有找到与「$normalizedQuery」匹配的设置项",
                            style = ClearType.Body,
                            color = cl.inkSoft,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                        )
                    }
                } else {
                    SettingsCard {
                        filteredItems.forEach { item ->
                            SettingsNavRow(
                                icon = item.icon,
                                title = item.title,
                                subtitle = "${item.groupTitle} · ${item.subtitle}",
                                onClick = item.onClick,
                            )
                        }
                    }
                }
            } else {
                if (modelOn || assistantOn || workspacesOn) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (modelOn) {
                            SettingsQuickTile(
                                icon = Icons.Rounded.Api,
                                accent = Candy.Sky,
                                label = "当前模型",
                                value = settings.model.ifBlank { provider.name },
                                caption = provider.name,
                                onClick = onOpenModelConfig,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        when {
                            workspacesOn -> SettingsQuickTile(
                                icon = Icons.Rounded.Workspaces,
                                accent = Candy.Grape,
                                label = "当前工作区",
                                value = currentWorkspaceName.ifBlank { "默认工作区" },
                                caption = if (assistantOn) "助手：${settings.assistantName}" else themeSummary,
                                onClick = onOpenWorkspaces,
                                modifier = Modifier.weight(1f),
                            )
                            assistantOn -> SettingsQuickTile(
                                icon = Icons.Rounded.SmartToy,
                                accent = Candy.Mint,
                                label = "当前助手",
                                value = settings.assistantName.ifBlank { "鲸歌" },
                                caption = themeSummary,
                                onClick = onOpenAssistant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                sections.forEach { section ->
                    SettingsGroup(icon = section.icon, title = section.title) {
                        section.items.forEach { item ->
                            SettingsNavRow(
                                icon = item.icon,
                                title = item.title,
                                subtitle = item.subtitle,
                                onClick = item.onClick,
                            )
                        }
                    }
                }
            }

            SlotDock("settings.rows", horizontalPadding = 0)
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showGitHubLogin) {
        GitHubLoginDialog(github) { showGitHubLogin = false }
    }
}

@Composable
private fun SettingsQuickTile(
    icon: ImageVector,
    accent: Color,
    label: String,
    value: String,
    caption: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cl = clear
    WashPanel(
        modifier = modifier.pressable(onClick = onClick),
        shape = RoundedRectangle(22.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedRectangle(9.dp))
                        .background(accent.copy(alpha = if (cl.dark) 0.24f else 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(7.dp))
                Text(label, style = ClearType.Caption, color = cl.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(9.dp))
            Text(
                value,
                style = ClearType.BodyStrong,
                color = cl.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                caption,
                style = ClearType.Caption,
                color = cl.inkFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
