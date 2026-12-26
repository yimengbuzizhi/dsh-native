package xin.dshaa.nativeapp.ui.shell.native

import xin.dshaa.ui.shellapi.NativeShell
import xin.dshaa.ui.shellapi.NativeShells
import xin.dshaa.ui.shellapi.ShellPage
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import xin.dshaa.ui.shellapi.BuiltinPageIds
import xin.dshaa.nativeapp.ui.shell.DshDrawer
import xin.dshaa.nativeapp.ui.shell.slots.LocalClientPluginSlot
import xin.dshaa.nativeapp.ui.shell.slots.LocalSlotHasMessages
import xin.dshaa.nativeapp.ui.shell.slots.LocalSlotRegistry
import xin.dshaa.nativeapp.ui.shell.slots.SlotOverlay
import xin.dshaa.ui.shellapi.NativeShellHost
import xin.dshaa.ui.shellapi.NativeShellHostUi
import xin.dshaa.ui.shellapi.PageLevel
import xin.dshaa.ui.shellapi.ShellPageRegistry
import xin.dshaa.nativeapp.ui.shell.native.pages.NativeNav
import xin.dshaa.nativeapp.ui.shell.native.pages.NativePageDispatch
import xin.dshaa.nativeapp.ui.shell.native.pages.NativePages
import xin.dshaa.ui.design.theme.DshTheme2
import xin.dshaa.ui.design.component.GlassDivider
import xin.dshaa.ui.design.glass.Aurora
import xin.dshaa.ui.design.glass.AuroraMood
import xin.dshaa.ui.design.glass.AuroraMoods
import xin.dshaa.ui.design.glass.Fluid
import xin.dshaa.ui.design.glass.GlassStage
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.wash

@Composable
private fun NativeShellContent(vm: NativeShellHost, hostUi: NativeShellHostUi) {
    val c = DshTheme2.colors
    val conversation = vm.conversation
    // null = 聊天（落地页）；非空 = 一级页面 id（BuiltinPageIds）
    var screenName by rememberSaveable { mutableStateOf<String?>(null) }
    var subScreenName by rememberSaveable { mutableStateOf<String?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val currentSub = NativePages.byId(subScreenName)

    // 转场方向（M79）：同层级互跳（设置→会话列表）没有深度差，用这个记住是「进」还是「退」。
    var navForward by remember { mutableStateOf(true) }
    // 0.3.4（用户第 3 条）：显式的「从哪进」状态，返回就回哪。
    // backPage = 当前一级页/二级页的来路：null = 聊天，Settings = 设置首页，其它 = 对应一级页；
    // backSub 只在来路本身是设置二级页时非空（例如在二级页打开抽屉后再导航）。
    var backPage by rememberSaveable { mutableStateOf<String?>(null) }
    var backSub by rememberSaveable { mutableStateOf<String?>(null) }
    // H3 补（真机导航回归 2026-11-16）：进二级页会临时把 backPage 改成 Settings 供 closeSub 用；
    // 返回设置后必须恢复「设置页自己的返回目标」，否则「设置→二级→返回→再返回」原地卡在设置。
    var subReturnPage by rememberSaveable { mutableStateOf<String?>(null) }
    var subReturnSub by rememberSaveable { mutableStateOf<String?>(null) }
    // docs/190-A：一级页的返回栈（与 subReturn* 对称）。go() 打开一级页时把「当前页自己的返回
    // 目标」存这里，backFromPage() 回来时恢复；否则「聊天→设置→记忆库→返回→设置→返回」原地不动。
    var pageReturnPage by rememberSaveable { mutableStateOf<String?>(null) }
    var pageReturnSub by rememberSaveable { mutableStateOf<String?>(null) }

    /** 当前路由快照交给纯状态机 [NativeNavBackPolicy]，UI 只负责把结果写回 Compose 状态。 */
    fun navState(): NativeNavBackPolicy.State = NativeNavBackPolicy.State(
        screen = screenName,
        sub = subScreenName,
        backPage = backPage,
        backSub = backSub,
        pageReturnPage = pageReturnPage,
        pageReturnSub = pageReturnSub,
        subReturnPage = subReturnPage,
        subReturnSub = subReturnSub,
    )

    fun applyNavState(next: NativeNavBackPolicy.State) {
        screenName = next.screen
        subScreenName = next.sub
        backPage = next.backPage
        backSub = next.backSub
        pageReturnPage = next.pageReturnPage
        pageReturnSub = next.pageReturnSub
        subReturnPage = next.subReturnPage
        subReturnSub = next.subReturnSub
    }
    /**
     * H4 候选 E（docs/182）：从设置首页进二级页时，设置首页留在下面继续组合；返回时不再
     * 重新组合整页（真机实测二级页→设置单帧 150–300ms，主要是目标页首次组合）。
     * 从聊天直进二级页（模型芯片→模型配置）时不需要重新组合设置首页，保持 false，避免多组合一页。
     */
    var retainSettingsHome by rememberSaveable { mutableStateOf(false) }
    /** 最近打开过的二级页：关闭后仍保留组合（藏在设置首页后面），再进同一页不再重新组合。
     *  只在本进程内保留；冷启恢复设置页时不把上次的二级页也组合出来做后台工作。 */
    var lastSub by remember { mutableStateOf<String?>(null) }
    // 打开抽屉那一刻的路由快照（抽屉里的入口完成后按它返回）。
    var drawerOriginPage by rememberSaveable { mutableStateOf<String?>(null) }
    var drawerOriginSub by rememberSaveable { mutableStateOf<String?>(null) }
    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
    val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }
    // 0.3.4（用户第 3 条）：抽屉既可能由顶栏 ☰（openDrawer）打开，也可能被手势拉出——
    // 手势走 ModalNavigationDrawer 内部、不经过 openDrawer 回调。所以在抽屉**真正打开**的
    // 那一刻统一记来路，两种打开方式行为一致。
    androidx.compose.runtime.LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            drawerOriginPage = screenName
            drawerOriginSub = subScreenName
        }
    }
    val go: (String) -> Unit = { id ->
        // M84-B：页面由内置插件提供；被关掉时不进（入口已隐藏，这里防调试通道/旧状态残留）
        val target = NativePages.byId(id)
        if (target != null && target.level == PageLevel.Primary &&
            vm.builtinScreenEnabled(id)
        ) {
            // docs/190-A：一级页压栈——返回目标是当前页，当前页自己的返回目标存 pageReturn*。
            val next = NativeNavBackPolicy.onPrimaryOpen(navState(), id)
            if (next != navState()) {
                navForward = true
                retainSettingsHome = next.screen == BuiltinPageIds.Settings
                applyNavState(next)
            }
        }
    }
    /** 从聊天页直接进的功能页：返回落回聊天页。 */
    val goFromChat: (String) -> Unit = { id ->
        val target = NativePages.byId(id)
        if (target != null && target.level == PageLevel.Primary &&
            vm.builtinScreenEnabled(id)
        ) {
            navForward = true
            retainSettingsHome = false
            // 显式「从聊天进」：不管调用时在哪，返回目标一律是聊天。
            applyNavState(NativeNavBackPolicy.onPrimaryOpen(NativeNavBackPolicy.chat(), id))
        }
    }
    /**
     * 二级页统一从「设置」下挂；页面插件关掉时拒绝进入。
     * H3（docs/182）：返回目标按**真实来路**记录——聊天直进（模型芯片 → 模型配置）返回聊天，
     * 从设置进返回设置首页。0.3.4 一律记 Settings，聊天直进时返回键会「原地卡住」。
     */
    val openSub: (String) -> Unit = { id ->
        val target = NativePages.byId(id)
        if (target != null && target.level == PageLevel.Secondary &&
            vm.builtinScreenEnabled(id)
        ) {
            navForward = true
            retainSettingsHome = screenName == BuiltinPageIds.Settings
            applyNavState(NativeNavBackPolicy.onSubOpen(navState(), id, BuiltinPageIds.Settings))
        }
    }
    /** 抽屉里点一级页：返回目标是打开抽屉时的来路（0.3.4 第 3 条）。 */
    val goFromDrawer: (String) -> Unit = { id ->
        val target = NativePages.byId(id)
        if (target != null && target.level == PageLevel.Primary &&
            vm.builtinScreenEnabled(id)
        ) {
            // 宽屏常驻侧边栏没有抽屉开合事件（drawerState 一直 Closed），来路就是当前页。
            val originPage = if (drawerState.isOpen) drawerOriginPage else screenName
            val originSub = if (drawerState.isOpen) drawerOriginSub else subScreenName
            val next = NativeNavBackPolicy.onPrimaryOpen(
                navState(), id, originPage = originPage, originSub = originSub,
            )
            if (next != navState()) {
                navForward = true
                retainSettingsHome = next.screen == BuiltinPageIds.Settings
                applyNavState(next)
            }
        }
    }
    /** 抽屉里的二级入口（工作区管理 / 助手配置 / 远程 DSH…）：返回同样回抽屉来路，不绕经设置。 */
    val openSubFromDrawer: (String) -> Unit = { id ->
        val target = NativePages.byId(id)
        if (target != null && target.level == PageLevel.Secondary &&
            vm.builtinScreenEnabled(id)
        ) {
            val originPage = if (drawerState.isOpen) drawerOriginPage else screenName
            val originSub = if (drawerState.isOpen) drawerOriginSub else subScreenName
            navForward = true
            retainSettingsHome = originPage == BuiltinPageIds.Settings
            applyNavState(
                NativeNavBackPolicy.onSubOpen(
                    navState(), id, BuiltinPageIds.Settings,
                    originPage = originPage, originSub = originSub,
                ),
            )
        }
    }
    // M84-B：恢复出来的路由落在「已被内置插件关掉」的页面时，退回聊天/设置。
    androidx.compose.runtime.LaunchedEffect(screenName) {
        val page = screenName ?: return@LaunchedEffect
        if (!vm.builtinScreenEnabled(page)) {
            screenName = null
            subScreenName = null
        }
    }
    androidx.compose.runtime.LaunchedEffect(subScreenName) {
        val sub = subScreenName ?: return@LaunchedEffect
        lastSub = sub
        if (!vm.builtinScreenEnabled(sub)) subScreenName = null
    }
    /** 返回：回到显式记录的来路（聊天 / 设置首页 / 对应一级页），并恢复那一页自己的来路。 */
    val backFromPage: () -> Unit = {
        navForward = false
        applyNavState(NativeNavBackPolicy.onBackFromPrimary(navState()))
        retainSettingsHome = screenName == BuiltinPageIds.Settings
    }
    /** 二级页返回：先回显式记录的来路（设置内部进二级页时来路就是设置），再恢复设置页自己的返回目标。 */
    val closeSub: () -> Unit = {
        navForward = false
        applyNavState(NativeNavBackPolicy.onSubClose(navState()))
        retainSettingsHome = screenName == BuiltinPageIds.Settings
    }
    // 宽屏（平板 / 折叠屏展开）侧边栏常驻：600dp 是 Material 的 compact/expanded 断点
    val configWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val densityVal = androidx.compose.ui.platform.LocalDensity.current.density
    val wideLayout = configWidthDp >= 600
    androidx.compose.runtime.LaunchedEffect(configWidthDp, densityVal, wideLayout) {
        android.util.Log.i(
            "DshShell",
            "native ui config width=${configWidthDp}dp density=$densityVal wide=$wideLayout",
        )
    }
    // 设置页的滚动位置提到这里：进出二级页不再被重置到顶部（用户 23:00 第 3 条）
    val settingsScroll = androidx.compose.foundation.rememberScrollState()

    // 落地页必须是聊天：冷启动 / 删除当前会话后回来，都补一个空草稿（不建会话文件）。
    androidx.compose.runtime.LaunchedEffect(screenName, conversation.stateKey, conversation.state == null) {
        if (screenName == null) conversation.ensureDraft()
    }

    // 系统返回键：抽屉 → 关抽屉；二级页 → 回设置；一级页 → 回聊天；子代理回放 → 回父会话；
    // 聊天页本身不拦截（交给系统退出 App，RikkaHub 同款语义）。
    androidx.activity.compose.BackHandler(
        enabled = drawerState.isOpen || currentSub != null || screenName != null || (conversation.isLocal && vm.canGoBackFromChat),
    ) {
        navForward = false
        when {
            drawerState.isOpen -> closeDrawer()
            currentSub != null -> closeSub()
            // 功能页回到来路（0.3.4：聊天开的回聊天，设置开的回设置，抽屉开的回抽屉来路）
            screenName != null -> backFromPage()
            else -> vm.closeChat()
        }
    }

    // M85-C2：页面的动作交给页面 dispatch，路由状态只留在这里（页面不再认识路由状态机）。
    val nav = NativeNav(
        openDrawer = openDrawer,
        toChat = {
            navForward = false
            retainSettingsHome = false
            applyNavState(NativeNavBackPolicy.chat())
        },
        go = go,
        goFromChat = goFromChat,
        openSub = openSub,
        closeSub = closeSub,
        backFromPage = backFromPage,
        settingsScroll = settingsScroll,
        wideLayout = wideLayout,
    )

    // 调试通道：`--es dsh_import_zip` 直接把旧版导入页顶到前面（真机无 SAF 也能验收）
    androidx.compose.runtime.LaunchedEffect(vm.importRequest) {
        if (vm.importRequest != null) openSub(BuiltinPageIds.DataMigration)
    }

    // 调试通道：`--es dsh_open_screen agents` 启动即落到指定页面（一级页或二级页都认）
    androidx.compose.runtime.LaunchedEffect(vm.debugScreenRequest) {
        val requested = vm.debugScreenRequest ?: return@LaunchedEffect
        if (requested.equals("chat", ignoreCase = true) || requested.equals("home", ignoreCase = true)) {
            // 验收用：清回聊天落地页（关掉页面后测试「路由被拦」需要一个已知起点）
            applyNavState(NativeNavBackPolicy.chat())
        } else {
            val match = NativePages.find(requested)
            if (match != null) {
                if (match.level == PageLevel.Primary) {
                    go(match.id)
                } else {
                    openSub(match.id)
                }
            }
        }
        vm.consumeDebugScreen()
    }

    // M87-H5：插件通知点击回到聊天落地页（用户拍板：只清页面栈，不深链会话/插件页）。
    androidx.compose.runtime.LaunchedEffect(vm.landingChatRequest) {
        if (vm.landingChatRequest <= 0L) return@LaunchedEffect
        navForward = false
        applyNavState(NativeNavBackPolicy.chat())
        vm.consumeLandingChatRequest()
    }

    // 验收用：路由落的哪一页（logcat -s DshPage）；关掉的页面不会被记录，等于「被拦回」。
    androidx.compose.runtime.LaunchedEffect(screenName, subScreenName) {
        android.util.Log.i("DshPage", "route page=${screenName ?: "Chat"} sub=${subScreenName ?: "-"}")
    }

    // 抽屉内容：窄屏是滑出的 Modal 抽屉；宽屏（平板/折叠屏展开，>=600dp）常驻在左侧（M74，用户 23:00 第 5 条）
    // M83：参数 permanent 决定窄屏 Modal 抽屉 / 宽屏常驻直角面板（两种模式的白色缺口问题见 DshDrawer 注释）。
    val drawerContent: @Composable (Boolean) -> Unit = { permanent ->
            DshDrawer(
                permanent = permanent,
                currentSessionId = conversation.state?.sessionId,
                sessions = conversation.sessions,
                workspace = vm.currentWorkspace,
                workspaces = vm.workspaces,
                assistantName = conversation.assistantName,
                assistantAvatar = conversation.assistantAvatar,
                assistantProfiles = vm.settings.assistantProfiles,
                activeAssistantId = vm.settings.activeAssistantId,
                onSwitchAssistant = { id -> vm.settings.setActiveAssistant(id) },
                onManageAssistants = {
                    closeDrawer()
                    openSubFromDrawer(BuiltinPageIds.Assistant)
                },
                model = conversation.model,
                toolCount = conversation.toolCount,
                remoteProfileId = conversation.remoteProfileId,
                remoteProfiles = vm.remote.profiles,
                localFeatures = conversation.isLocal,
                onSelectTarget = { profileId ->
                    conversation.selectTarget(profileId)
                    applyNavState(NativeNavBackPolicy.chat())
                    closeDrawer()
                },
                onManageRemote = { closeDrawer(); openSubFromDrawer(BuiltinPageIds.RemoteDsh) },
                badgeFor = remember(conversation.sessions) {
                    val map = conversation.sessions.associateBy { summary -> summary.id }
                    val lookup: (String?) -> xin.dshaa.ui.shellapi.chat.SessionBadge? = { id ->
                        id?.let { map[it] }?.let { item ->
                            item.badge ?: if (item.running) xin.dshaa.ui.shellapi.chat.SessionBadge.RUNNING else null
                        }
                    }
                    lookup
                },
                onOpenSession = { summary ->
                    closeDrawer()
                    navForward = false
                    applyNavState(NativeNavBackPolicy.chat())
                    conversation.openSession(summary.id)
                },
                onNewChat = {
                    closeDrawer()
                    navForward = false
                    applyNavState(NativeNavBackPolicy.chat())
                    conversation.newChat()
                },
                onSwitchWorkspace = { path ->
                    closeDrawer()
                    navForward = false
                    applyNavState(NativeNavBackPolicy.chat())
                    vm.switchWorkspace(path)
                },
                onCreateWorkspace = { name, path ->
                    closeDrawer()
                    navForward = false
                    applyNavState(NativeNavBackPolicy.chat())
                    vm.createWorkspace(name, path)
                },
                onManageWorkspaces = {
                    closeDrawer()
                    openSubFromDrawer(BuiltinPageIds.Workspaces)
                },
                onSelectScreen = { id ->
                    closeDrawer()
                    goFromDrawer(id)
                },
                sessionsPageEnabled = conversation.isLocal && vm.builtinScreenEnabled(BuiltinPageIds.Sessions),
                // M85-C3-4：抽屉「插件页面」段只读 page/v1 注册表；同 id 覆盖项走内置页入口，不重复列
                pluginPages = ShellPageRegistry.drawerPluginPages(
                    shellPages = NativePages.declarations,
                    pluginPages = vm.pluginPageEntries(),
                ).map { page ->
                    xin.dshaa.nativeapp.ui.shell.PluginPageShortcut(
                        pluginId = page.pluginId.orEmpty(),
                        pluginName = page.pluginName.orEmpty(),
                        routeId = page.routeId.orEmpty(),
                        title = page.title,
                    )
                },
                onOpenPluginPage = { entry ->
                    closeDrawer()
                    vm.openPluginPageEntry(
                        xin.dshaa.ui.shellapi.PluginPageEntry(
                            pluginId = entry.pluginId,
                            pluginName = entry.pluginName,
                            routeId = entry.routeId,
                            title = entry.title,
                        ),
                    )
                },
                onRenameSession = { id, title -> vm.renameSession(id, title) },
                onDeleteSession = { id -> vm.deleteSession(id) },
                onDeleteSessionPermanently = { id -> vm.deleteSessionPermanently(id) },
            )
    }

    // 页面对应的极光壁纸光斑构图：切页时 900ms 流体漂移，每个板块有独立视觉呼吸感。
    val auroraMood: AuroraMood = when (screenName) {
        null -> AuroraMoods.Chat
        BuiltinPageIds.Plugins, BuiltinPageIds.Packages -> AuroraMoods.Plugins
        BuiltinPageIds.Settings -> when (subScreenName) {
            BuiltinPageIds.Appearance -> AuroraMoods.Welcome
            else -> AuroraMoods.Settings
        }
        BuiltinPageIds.Sessions, BuiltinPageIds.Workspace -> AuroraMoods.Sessions
        BuiltinPageIds.Memory -> AuroraMoods.Memory
        else -> AuroraMoods.Tools
    }

    // 屏幕主体：全页面透明浮于 GlassStage 的实时 Aurora 壁纸之上，由 Fluid UIKit 曲线驱动丝滑转场。
    val body: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = screenName,
                transitionSpec = {
                    val from = if (initialState == null) 0 else 1
                    val to = if (targetState == null) 0 else 1
                    val forward = if (from == to) navForward else to > from
                    val dir = if (forward) 1 else -1
                    val moveSpec = if (forward) {
                        Fluid.push<androidx.compose.ui.unit.IntOffset>()
                    } else {
                        Fluid.pop<androidx.compose.ui.unit.IntOffset>()
                    }
                    val enter = fadeIn(Fluid.fade()) + slideInHorizontally(moveSpec) { full -> dir * full / 7 }
                    val exit = fadeOut(Fluid.fade()) + slideOutHorizontally(Fluid.pop()) { full -> -dir * full / 12 }
                    enter togetherWith exit
                },
                label = "dsh-screen",
            ) { page ->
                if (page == BuiltinPageIds.Settings) {
                    Box(Modifier.fillMaxSize()) {
                        val subVisible = subScreenName != null
                        var prevSub by remember { mutableStateOf<String?>(null) }
                        val subShift = remember { Animatable(0f) }
                        val subContentAlpha = remember { Animatable(1f) }
                        val subAlphaState = animateFloatAsState(
                            targetValue = if (subVisible) 1f else 0f,
                            animationSpec = if (subVisible) Fluid.push() else Fluid.pop(),
                            label = "dsh-sub-alpha",
                        )
                        val screenWidthPx = with(LocalDensity.current) {
                            LocalConfiguration.current.screenWidthDp.dp.toPx()
                        }
                        LaunchedEffect(subScreenName) {
                            val from = prevSub
                            val to = subScreenName
                            prevSub = to
                            val dir = SubpageShift.dir(from, to)
                            val fraction = SubpageShift.fraction(from, to)
                            when {
                                dir > 0 -> {
                                    subShift.snapTo(fraction)
                                    if (from != null) {
                                        launch {
                                            subContentAlpha.snapTo(0.45f)
                                            subContentAlpha.animateTo(1f, Fluid.quick())
                                        }
                                    } else {
                                        subContentAlpha.snapTo(1f)
                                    }
                                    subShift.animateTo(0f, Fluid.push())
                                }
                                dir < 0 -> subShift.animateTo(fraction, Fluid.pop())
                            }
                        }

                        // 设置首页：二级页压入时平滑退后缩放并淡出，既保活组合又彻底杜绝双层透明文字重影。
                        if (retainSettingsHome ||
                            (subScreenName == null && screenName == BuiltinPageIds.Settings)
                        ) {
                            val homeAlpha = (1f - subAlphaState.value * 1.15f).coerceIn(0f, 1f)
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val p = subAlphaState.value
                                        val s = lerp(1f, 0.96f, p)
                                        scaleX = s
                                        scaleY = s
                                        translationX = -p * screenWidthPx * 0.05f
                                        alpha = homeAlpha
                                    }
                                    .then(if (subVisible) Modifier.clearAndSetSemantics {} else Modifier),
                            ) {
                                NativePageDispatch(vm, BuiltinPageIds.Settings, null, nav, hostUi)
                            }
                        }

                        val shownSub = subScreenName ?: lastSub
                        if (shownSub != null && (subVisible || retainSettingsHome)) {
                            val subActive by remember(subVisible) {
                                androidx.compose.runtime.derivedStateOf { subVisible || subAlphaState.value > 0.01f }
                            }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .zIndex(if (subActive) 1f else -1f)
                                    .graphicsLayer {
                                        translationX = subShift.value * screenWidthPx
                                        alpha = subAlphaState.value * subContentAlpha.value
                                    }
                                    .then(
                                        if (!subActive) {
                                            Modifier.clearAndSetSemantics {}
                                        } else {
                                            Modifier
                                        },
                                    ),
                            ) {
                                NativePageDispatch(vm, BuiltinPageIds.Settings, shownSub, nav, hostUi)
                            }
                        }
                    }
                } else {
                    NativePageDispatch(vm, page, null, nav, hostUi)
                }
            }
        }
    }

    val hasSlotMessages by remember(conversation.state) {
        androidx.compose.runtime.derivedStateOf { conversation.state?.messages?.isNotEmpty() == true }
    }
    CompositionLocalProvider(
        LocalSlotRegistry provides vm.slotRegistry,
        LocalClientPluginSlot provides { slotFilter -> hostUi.ClientPluginSlot(slotFilter) },
        LocalSlotHasMessages provides hasSlotMessages,
    ) {
        GlassStage(
            wallpaper = {
                if (DshTheme2.liquidEnabled) {
                    Aurora(auroraMood)
                } else {
                    Box(Modifier.fillMaxSize().background(DshTheme2.colors.background))
                }
            },
            screens = {
                if (wideLayout) {
                    Row(Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .width(308.dp)
                                .fillMaxHeight()
                                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                                .wash(shape = RoundedRectangle(28.dp)),
                        ) { drawerContent(true) }
                        GlassDivider(Modifier.fillMaxHeight(), horizontal = false)
                        Box(Modifier.weight(1f).fillMaxHeight()) { body() }
                    }
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        gesturesEnabled = subScreenName == null &&
                            (screenName == null || screenName == BuiltinPageIds.Settings),
                        drawerContent = {
                            androidx.compose.ui.layout.Layout(content = { drawerContent(false) }) { measurables, constraints ->
                                val sheets = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
                                val width = sheets.maxOfOrNull { it.width } ?: 0
                                val height = sheets.maxOfOrNull { it.height } ?: 0
                                layout(width, height) {
                                    val offset = drawerState.currentOffset
                                    if (drawerState.isOpen || (!offset.isNaN() && offset > -width.toFloat())) {
                                        sheets.forEach { it.placeRelative(0, 0) }
                                    }
                                }
                            }
                        },
                    ) { body() }
                }
            },
            chrome = {
                SlotOverlay("shell.overlay", bottomInset = if (screenName == null) 128 else 0)
                NodeBootOverlay(
                    progress = vm.nodeBootProgress,
                    logs = vm.nodeHostLogs,
                    onDismiss = { vm.dismissNodeBoot() },
                    onRetry = { vm.retryNodeBoot() },
                    onStop = { vm.stopNodeBoot() },
                )
            },
        )
    }
}

/** 内置 native 壳（`builtin.shell.native`）：把现有 Compose UI 纳入 Artefact 四层 `GlassStage`。 */
object BuiltinNativeShell : NativeShell {
    override val id: String = NativeShells.BUILTIN_ID
    override val label: String = "原生界面"

    override val pages: List<ShellPage> = NativePages.declarations

    override fun findPage(requested: String): ShellPage? = NativePages.find(requested)?.declaration

    @Composable
    override fun Root(vm: NativeShellHost, ui: NativeShellHostUi) {
        if (!vm.onboardingDone) {
            GlassStage(
                wallpaper = {
                    if (DshTheme2.liquidEnabled) {
                        Aurora(AuroraMoods.Welcome)
                    } else {
                        Box(Modifier.fillMaxSize().background(DshTheme2.colors.background))
                    }
                },
                screens = { Onboarding(onDone = { vm.completeOnboarding() }) },
            )
        } else {
            NativeShellContent(vm, ui)
        }
    }

    @Composable
    override fun PluginManager(host: NativeShellHost, ui: NativeShellHostUi, onBack: () -> Unit) {
        xin.dshaa.nativeapp.ui.shell.native.pages.NativePluginsPage(host, ui, onBack, onBack)
    }

    /** M85-C3：引导页实现留在壳里；宿主（可选 Surface 壳路径）只通过契约要它。 */
    @Composable
    override fun Onboarding(onDone: () -> Unit) {
        xin.dshaa.nativeapp.ui.onboarding.OnboardingScreen(onDone = onDone)
    }
}
