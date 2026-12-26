package xin.dshaa.nativeapp.ui.shell

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.throttleBackdrops
import xin.dshaa.nativeapp.ui.shell.slots.SlotDock
import xin.dshaa.ui.design.component.DshAvatar
import xin.dshaa.ui.design.glass.Candy
import xin.dshaa.ui.design.glass.ClearType
import xin.dshaa.ui.design.glass.Feel
import xin.dshaa.ui.design.glass.GlassCircle
import xin.dshaa.ui.design.glass.GlassDialog
import xin.dshaa.ui.design.glass.GlassPill
import xin.dshaa.ui.design.glass.GlassRow
import xin.dshaa.ui.design.glass.GlassSheet
import xin.dshaa.ui.design.glass.GlassTextField
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.clear
import xin.dshaa.ui.design.glass.glass
import xin.dshaa.ui.design.glass.glassBar
import xin.dshaa.ui.design.glass.glassDim
import xin.dshaa.ui.design.glass.pressable
import xin.dshaa.ui.design.theme.DshTheme2
import xin.dshaa.ui.shellapi.BuiltinPageIds
import xin.dshaa.ui.shellapi.ConversationSessionUi
import xin.dshaa.ui.shellapi.chat.SessionBadge
import xin.dshaa.ui.shellapi.data.AssistantProfile
import xin.dshaa.ui.shellapi.data.WorkspaceUi
import xin.dshaa.ui.shellapi.remote.RemoteProfileUi
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class PluginPageShortcut(
    val pluginId: String,
    val pluginName: String,
    val routeId: String,
    val title: String,
)

/**
 * Artefact 液态玻璃侧边栏：
 * 真实折射背景模糊 + 糖果色圆角图标块 + 液态玻璃「新对话」主胶囊 + 悬浮玻璃底部功能栏 +
 * `GlassSheet` 工作区/助手切换器与 `GlassDialog` 会话管理。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DshDrawer(
    currentSessionId: String?,
    sessions: List<ConversationSessionUi>,
    workspace: WorkspaceUi,
    workspaces: List<WorkspaceUi>,
    assistantName: String,
    assistantAvatar: String,
    assistantProfiles: List<AssistantProfile> = emptyList(),
    activeAssistantId: String = "",
    onSwitchAssistant: (String) -> Unit = {},
    onManageAssistants: () -> Unit = {},
    model: String?,
    toolCount: Int?,
    badgeFor: (String?) -> SessionBadge?,
    onOpenSession: (ConversationSessionUi) -> Unit,
    onNewChat: () -> Unit,
    onSwitchWorkspace: (String) -> Unit,
    onCreateWorkspace: (String, String?) -> Unit,
    onManageWorkspaces: () -> Unit,
    onSelectScreen: (String) -> Unit,
    pluginPages: List<PluginPageShortcut> = emptyList(),
    onOpenPluginPage: (PluginPageShortcut) -> Unit = {},
    sessionsPageEnabled: Boolean = true,
    permanent: Boolean = false,
    onRenameSession: (String, String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onDeleteSessionPermanently: (String) -> Unit = {},
    remoteProfileId: String? = null,
    remoteProfiles: List<RemoteProfileUi> = emptyList(),
    onSelectTarget: (String?) -> Unit = {},
    onManageRemote: () -> Unit = {},
    localFeatures: Boolean = true,
) {
    val c = DshTheme2.colors
    val cl = clear
    var workspaceSheet by remember { mutableStateOf(false) }
    var assistantSheet by remember { mutableStateOf(false) }
    var sourceSheet by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<ConversationSessionUi?>(null) }
    var renameFor by remember { mutableStateOf<ConversationSessionUi?>(null) }
    var deleteFor by remember { mutableStateOf<ConversationSessionUi?>(null) }
    var purgeFor by remember { mutableStateOf<ConversationSessionUi?>(null) }
    val grouped = remember(sessions) { sessions.groupBy { drawerDayLabel(it.updatedAt) } }
    val listState = rememberLazyListState()
    val drawerWidth = minOf(336.dp, (LocalConfiguration.current.screenWidthDp * 0.85f).dp)

    val panel: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 14.dp),
        ) {
            // ---- 品牌与来源切换 ----
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedRectangle(16.dp))
                    .pressable(onClick = { sourceSheet = true })
                    .padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DshAvatar(avatar = assistantAvatar, name = assistantName, size = 40.dp, corner = 14.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        assistantName.ifBlank { "鲸歌" },
                        style = ClearType.Title,
                        color = c.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val detail = listOfNotNull(model?.takeIf { it.isNotBlank() }, toolCount?.let { "$it 工具" }).joinToString(" · ")
                    if (detail.isNotBlank()) {
                        Text(detail, style = ClearType.Caption, color = c.sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        if (remoteProfileId == null) "本机鲸歌"
                        else "远程 · ${remoteProfiles.firstOrNull { it.id == remoteProfileId }?.name ?: "电脑 DSH"}",
                        style = ClearType.Caption.copy(fontWeight = FontWeight.SemiBold),
                        color = c.brand,
                        maxLines = 1,
                    )
                }
                Icon(Icons.Rounded.ExpandMore, "切换本机或远程", tint = c.sub, modifier = Modifier.size(20.dp))
            }

            if (localFeatures) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DrawerQuickSwitcherCard(
                        icon = Icons.Rounded.Workspaces,
                        accent = Candy.Sky,
                        title = workspace.name,
                        subtitle = if (workspace.exists) "${workspace.count} 会话" else "目录不可用",
                        warn = !workspace.exists,
                        modifier = Modifier.weight(1f),
                        onClick = { workspaceSheet = true },
                    )
                    DrawerQuickSwitcherCard(
                        icon = Icons.Rounded.Person,
                        accent = Candy.Grape,
                        title = assistantName.ifBlank { "鲸歌" },
                        subtitle = if (assistantProfiles.size > 1) "${assistantProfiles.size} 份角色" else "角色卡",
                        modifier = Modifier.weight(1f),
                        onClick = { assistantSheet = true },
                    )
                }
            }

            // ---- 液态玻璃主操作胶囊：新对话 ----
            Spacer(Modifier.height(10.dp))
            GlassPill(
                onClick = onNewChat,
                tint = c.brand,
                height = 46.dp,
                horizontalPadding = 16.dp,
                modifier = Modifier.fillMaxWidth(),
                tap = Feel.Confirm,
            ) {
                Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(19.dp))
                Text("新对话", style = ClearType.BodyStrong, color = Color.White)
                Spacer(Modifier.weight(1f))
                Text(
                    if (!localFeatures) "远程" else if (workspace.managed) "当前工作区" else "历史位置",
                    style = ClearType.Caption,
                    color = Color.White.copy(alpha = 0.78f),
                )
            }

            // ---- 会话列表标题 ----
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, top = 12.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("会话", style = ClearType.Eyebrow, color = c.sub)
                Spacer(Modifier.width(6.dp))
                Text("${sessions.size}", style = ClearType.Caption, color = c.faint)
                Spacer(Modifier.weight(1f))
                if (sessionsPageEnabled) {
                    GlassCircle(
                        onClick = { onSelectScreen(BuiltinPageIds.Sessions) },
                        size = 34.dp,
                        label = "全部会话",
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.List, null, tint = c.text, modifier = Modifier.size(17.dp))
                    }
                }
            }

            if (sessions.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Rounded.ChatBubbleOutline, null, tint = c.faint, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (localFeatures) "这个工作区还没有会话" else "这个远程还没有会话",
                        style = ClearType.Label,
                        color = c.sub,
                    )
                    Text("发一条消息就会自动建会话", style = ClearType.Caption, color = c.faint)
                }
                Spacer(Modifier.weight(1f))
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .throttleBackdrops { listState.isScrollInProgress },
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    grouped.forEach { (day, list) ->
                        item(key = "day-$day") { DrawerDayHeader(day) }
                        items(list, key = { it.id }) { summary ->
                            DrawerSessionRow(
                                summary = summary,
                                selected = summary.id == currentSessionId,
                                badge = badgeFor(summary.id),
                                onClick = { onOpenSession(summary) },
                                onLongClick = { if (localFeatures) menuFor = summary },
                            )
                        }
                    }
                }
            }

            // ---- 插件注册的整页快捷入口 ----
            if (pluginPages.isNotEmpty()) {
                Text(
                    "插件页面",
                    style = ClearType.Eyebrow,
                    color = c.faint,
                    modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 4.dp),
                )
                pluginPages.take(6).forEach { entry ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedRectangle(12.dp))
                            .pressable(onClick = { onOpenPluginPage(entry) })
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(26.dp).clip(RoundedRectangle(8.dp)).background(Candy.Mint.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Extension, null, tint = Candy.Mint, modifier = Modifier.size(15.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, style = ClearType.Label, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(entry.pluginName, style = ClearType.Caption, color = c.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // ---- 原生 DSH 客户端插件侧边栏槽位（sidebar.panellist / sidebar.footer.action / drawer.items） ----
            SlotDock("drawer.items", horizontalPadding = 0, verticalPadding = 2)

            // ---- 悬浮液态玻璃底栏（设置 / 插件） ----
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = 6.dp, bottom = 10.dp)
                    .glassBar(shape = RoundedRectangle(20.dp), surface = cl.glass, blur = 12.dp)
                    .padding(5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DrawerDockButton("设置", Icons.Rounded.Settings, Candy.Sky) { onSelectScreen(BuiltinPageIds.Settings) }
                DrawerDockButton("插件", Icons.Rounded.Extension, Candy.Grape) { onSelectScreen(BuiltinPageIds.Plugins) }
            }
        }
    }

    if (permanent) {
        Box(Modifier.fillMaxHeight().width(drawerWidth)) { panel() }
    } else {
        val sheetShape = RoundedRectangle(28.dp)
        ModalDrawerSheet(
            modifier = Modifier
                .width(drawerWidth)
                .padding(vertical = 8.dp, horizontal = 6.dp)
                .glass(
                    shape = sheetShape,
                    wash = cl.frost,
                    blur = 18.dp,
                    lensHeight = 14.dp,
                    lensAmount = 22.dp,
                    dim = glassDim(heavy = true),
                )
                .clip(sheetShape),
            drawerShape = sheetShape,
            drawerContainerColor = Color.Transparent,
        ) {
            panel()
        }
    }

    if (localFeatures && workspaceSheet) {
        WorkspaceSwitcherSheet(
            workspaces = workspaces,
            onDismiss = { workspaceSheet = false },
            onSwitch = { path -> workspaceSheet = false; onSwitchWorkspace(path) },
            onCreate = { name, path -> workspaceSheet = false; onCreateWorkspace(name, path) },
            onManage = { workspaceSheet = false; onManageWorkspaces() },
        )
    }

    if (localFeatures && assistantSheet) {
        AssistantSwitcherSheet(
            profiles = assistantProfiles,
            activeId = activeAssistantId,
            onDismiss = { assistantSheet = false },
            onSwitch = { id -> assistantSheet = false; onSwitchAssistant(id) },
            onManage = { assistantSheet = false; onManageAssistants() },
        )
    }

    if (sourceSheet) {
        GlassSheet(
            onDismiss = { sourceSheet = false },
            title = "选择对话来源",
            subtitle = "在本机鲸歌与远程电脑 DSH 之间切换",
        ) {
            GlassRow(
                label = "本机鲸歌",
                icon = Icons.Rounded.ChatBubbleOutline,
                accent = Candy.Sky,
                trailing = { if (remoteProfileId == null) Icon(Icons.Rounded.Check, "使用中", tint = c.brand) },
                onClick = { sourceSheet = false; onSelectTarget(null) },
            )
            remoteProfiles.forEach { profile ->
                GlassRow(
                    label = profile.name,
                    icon = Icons.Rounded.Workspaces,
                    accent = Candy.Mint,
                    value = profile.baseUrl.take(22),
                    trailing = { if (remoteProfileId == profile.id) Icon(Icons.Rounded.Check, "使用中", tint = c.brand) },
                    onClick = { sourceSheet = false; onSelectTarget(profile.id) },
                )
            }
            Spacer(Modifier.height(8.dp))
            GlassPill(
                onClick = { sourceSheet = false; onManageRemote() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                height = 44.dp,
            ) {
                Icon(Icons.Rounded.Settings, null, tint = c.text, modifier = Modifier.size(17.dp))
                Text("管理远程电脑", style = ClearType.BodyStrong, color = c.text)
            }
        }
    }

    if (localFeatures) menuFor?.let { target ->
        GlassSheet(
            onDismiss = { menuFor = null },
            title = target.title.ifBlank { "新会话" },
        ) {
            GlassRow("重命名", icon = Icons.Rounded.Edit, accent = Candy.Sky, onClick = {
                menuFor = null
                renameFor = target
            })
            GlassRow("移到回收站", icon = Icons.Rounded.DeleteOutline, destructive = true, onClick = {
                menuFor = null
                deleteFor = target
            })
            GlassRow("彻底删除（不可恢复）", icon = Icons.Rounded.DeleteForever, destructive = true, onClick = {
                menuFor = null
                purgeFor = target
            })
        }
    }

    if (localFeatures) renameFor?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.title) }
        GlassDialog(
            onDismiss = { renameFor = null },
            title = "重命名会话",
            confirm = "保存",
            confirmEnabled = text.isNotBlank(),
            onConfirm = {
                if (text.isNotBlank()) onRenameSession(target.id, text.trim())
                renameFor = null
            },
            dismiss = "取消",
            icon = Icons.Rounded.Edit,
            accent = Candy.Sky,
        ) {
            GlassTextField(value = text, onValueChange = { text = it }, placeholder = "输入新标题")
        }
    }

    if (localFeatures) deleteFor?.let { target ->
        GlassDialog(
            onDismiss = { deleteFor = null },
            title = "删除会话",
            confirm = "删除",
            destructive = true,
            onConfirm = {
                onDeleteSession(target.id)
                deleteFor = null
            },
            dismiss = "取消",
            icon = Icons.Rounded.DeleteOutline,
            centered = true,
        ) {
            Text(
                "「${target.title}」将移至回收站，之后仍可从回收站找回。",
                style = ClearType.Body,
                color = c.sub,
            )
        }
    }

    if (localFeatures) purgeFor?.let { target ->
        GlassDialog(
            onDismiss = { purgeFor = null },
            title = "彻底删除会话？",
            confirm = "彻底删除",
            destructive = true,
            onConfirm = {
                onDeleteSessionPermanently(target.id)
                purgeFor = null
            },
            dismiss = "取消",
            icon = Icons.Rounded.DeleteForever,
            centered = true,
        ) {
            Text(
                "「${target.title}」会被直接抹除且不经过回收站，删除后无法恢复。",
                style = ClearType.Body,
                color = c.sub,
            )
        }
    }
}

@Composable
private fun DrawerQuickSwitcherCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    warn: Boolean = false,
    onClick: () -> Unit,
) {
    val c = DshTheme2.colors
    val cl = clear
    Row(
        modifier
            .clip(RoundedRectangle(16.dp))
            .background(if (cl.dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.45f))
            .pressable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(30.dp).clip(RoundedRectangle(10.dp)).background(accent.copy(alpha = if (cl.dark) 0.26f else 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = ClearType.Label.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = ClearType.Caption, color = if (warn) c.warn else c.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DrawerDayHeader(label: String) {
    val c = DshTheme2.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = ClearType.Eyebrow, color = c.brand)
    }
}

@Composable
private fun DrawerSessionRow(
    summary: ConversationSessionUi,
    selected: Boolean,
    badge: SessionBadge?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val c = DshTheme2.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedRectangle(14.dp))
            .background(if (selected) c.brandSoft else Color.Transparent)
            .pressable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            summary.title.ifBlank { "新会话" },
            style = ClearType.Body.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) c.brand else c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (summary.legacy) {
            Text("旧版", style = ClearType.Caption, color = c.success, modifier = Modifier.padding(horizontal = 4.dp))
        }
        SessionBadgeMark(badge)
        Spacer(Modifier.width(6.dp))
        Text(drawerTimeLabel(summary.updatedAt), style = ClearType.Caption, color = c.faint)
    }
}

@Composable
private fun RowScope.DrawerDockButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
) {
    val c = DshTheme2.colors
    Row(
        Modifier
            .weight(1f)
            .heightIn(min = 42.dp)
            .clip(RoundedRectangle(14.dp))
            .pressable(onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp).clip(RoundedRectangle(8.dp)).background(accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(7.dp))
        Text(label, style = ClearType.Label.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1)
    }
}

@Composable
private fun WorkspaceSwitcherSheet(
    workspaces: List<WorkspaceUi>,
    onDismiss: () -> Unit,
    onSwitch: (String) -> Unit,
    onCreate: (String, String?) -> Unit,
    onManage: () -> Unit,
) {
    val c = DshTheme2.colors
    var creating by remember { mutableStateOf(false) }
    GlassSheet(
        onDismiss = onDismiss,
        title = "工作区",
        subtitle = "工具根目录与会话按工作区独立隔离（共 ${workspaces.size} 个）",
    ) {
        LazyColumn(
            Modifier.heightIn(max = 320.dp).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(workspaces, key = { it.id }) { ws ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedRectangle(16.dp))
                        .background(if (ws.current) c.brandSoft else c.surfaceAlt)
                        .pressable(onClick = { if (!ws.current) onSwitch(ws.path) else onDismiss() })
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(34.dp).clip(RoundedRectangle(11.dp))
                            .background((if (ws.current) c.brand else Candy.Sky).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (ws.managed) Icons.Rounded.Folder else Icons.Rounded.Workspaces,
                            null,
                            tint = if (ws.current) c.brand else Candy.Sky,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            ws.name,
                            style = ClearType.BodyStrong,
                            color = if (ws.current) c.brand else c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${ws.count} 会话 · ${ws.path}",
                            style = ClearType.Caption,
                            color = c.faint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (ws.current) Icon(Icons.Rounded.Check, "当前", tint = c.brand, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassPill(onClick = { creating = true }, tint = c.brand, height = 44.dp, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(17.dp))
                Text("新建工作区", style = ClearType.BodyStrong, color = Color.White)
            }
            GlassPill(onClick = onManage, height = 44.dp, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Settings, null, tint = c.text, modifier = Modifier.size(17.dp))
                Text("管理工作区", style = ClearType.BodyStrong, color = c.text)
            }
        }
    }
    if (creating) {
        xin.dshaa.nativeapp.ui.workspaces.CreateWorkspaceDialog(
            onDismiss = { creating = false },
            onCreate = { name, path ->
                onCreate(name, path)
                null
            },
        )
    }
}

@Composable
private fun AssistantSwitcherSheet(
    profiles: List<AssistantProfile>,
    activeId: String,
    onDismiss: () -> Unit,
    onSwitch: (String) -> Unit,
    onManage: () -> Unit,
) {
    val c = DshTheme2.colors
    GlassSheet(
        onDismiss = onDismiss,
        title = "助手角色卡",
        subtitle = "共 ${profiles.size} 份角色配置，切换后下一轮请求即生效",
    ) {
        LazyColumn(
            Modifier.heightIn(max = 320.dp).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(profiles, key = { it.id }) { profile ->
                val isActive = profile.id == activeId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedRectangle(16.dp))
                        .background(if (isActive) c.brandSoft else c.surfaceAlt)
                        .pressable(onClick = { if (!isActive) onSwitch(profile.id) else onDismiss() })
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DshAvatar(avatar = profile.avatar, name = profile.name, size = 36.dp, corner = 12.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            profile.name,
                            style = ClearType.BodyStrong,
                            color = if (isActive) c.brand else c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(profile.summary(), style = ClearType.Caption, color = c.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (isActive) Icon(Icons.Rounded.Check, "当前使用", tint = c.brand, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassPill(
            onClick = onManage,
            tint = c.brand,
            height = 44.dp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        ) {
            Icon(Icons.Rounded.Settings, null, tint = Color.White, modifier = Modifier.size(17.dp))
            Text("管理助手配置", style = ClearType.BodyStrong, color = Color.White)
        }
    }
}

private fun drawerTimeLabel(ts: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ts }
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    return if (sameYear) SimpleDateFormat("M/d", Locale.getDefault()).format(Date(ts))
    else SimpleDateFormat("yy/M/d", Locale.getDefault()).format(Date(ts))
}

private fun drawerDayLabel(ts: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ts }
    fun sameDay(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (sameDay(now, then)) return "今天"
    val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (sameDay(yesterday, then)) return "昨天"
    if (now.timeInMillis - ts <= 7L * 24 * 3600 * 1000) return "7 天内"
    return "更早"
}
