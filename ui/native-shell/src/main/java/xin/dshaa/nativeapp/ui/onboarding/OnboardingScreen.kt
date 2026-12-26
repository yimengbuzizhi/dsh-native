package xin.dshaa.nativeapp.ui.onboarding

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import xin.dshaa.nativeapp.ui.permissions.PermissionChecklist
import xin.dshaa.nativeapp.ui.permissions.permissionSpecs
import xin.dshaa.ui.design.component.WaterOrb
import xin.dshaa.ui.design.component.WaterOrbShadow
import xin.dshaa.ui.design.glass.Candy
import xin.dshaa.ui.design.glass.Capsule
import xin.dshaa.ui.design.glass.ClearType
import xin.dshaa.ui.design.glass.Feel
import xin.dshaa.ui.design.glass.GlassMotion
import xin.dshaa.ui.design.glass.GlassPill
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.WashPanel
import xin.dshaa.ui.design.glass.clear
import xin.dshaa.ui.design.glass.glowing
import xin.dshaa.ui.design.theme.DshTheme2

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val c = DshTheme2.colors
    val cl = clear
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()

    androidx.activity.compose.BackHandler(enabled = pager.currentPage > 0) {
        scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
    }

    Column(Modifier.fillMaxSize().background(Color.Transparent).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Spacer(Modifier.weight(1f))
            if (pager.currentPage < 2) {
                GlassPill(onClick = onDone, height = 36.dp, horizontalPadding = 14.dp) {
                    Text("跳过", style = ClearType.Label, color = cl.ink)
                }
            }
        }

        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.Top,
        ) { page ->
            when (page) {
                0 -> WelcomePage()
                1 -> PermissionsPage()
                else -> ReadyPage()
            }
        }

        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(3) { index ->
                    val w by animateDpAsState(
                        targetValue = if (index == pager.currentPage) 22.dp else 7.dp,
                        animationSpec = GlassMotion.settle(),
                        label = "dot-w",
                    )
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = w, height = 7.dp)
                            .clip(Capsule)
                            .background(if (index == pager.currentPage) c.brand else cl.inkFaint.copy(alpha = 0.45f)),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            GlassPill(
                onClick = {
                    if (pager.currentPage == 2) onDone()
                    else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                },
                tint = c.brand,
                height = 52.dp,
                modifier = Modifier.fillMaxWidth(),
                tap = Feel.Confirm,
            ) {
                Text(
                    if (pager.currentPage < 2) "下一步" else "开始使用",
                    style = ClearType.Title,
                    color = Color.White,
                )
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "权限随时可在「设置 → 权限与能力」中调整",
                style = ClearType.Caption,
                color = cl.inkSoft,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun WelcomePage() {
    val c = DshTheme2.colors
    val cl = clear
    Column(
        Modifier.fillMaxSize().padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(18.dp))
        Box(contentAlignment = Alignment.Center) {
            WaterOrbShadow(Modifier.offset(y = 60.dp))
            WaterOrb(size = 144.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(c.text))
                    Box(Modifier.size(10.dp).clip(CircleShape).background(c.text))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("鲸歌", style = ClearType.Display.glowing(cl), color = cl.hero)
        Spacer(Modifier.height(6.dp))
        Text(
            "原生液态玻璃 AI 终端 · 完整兼容 DeepSeek Harness 生态插件。",
            style = ClearType.Body,
            color = cl.inkSoft,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        WashPanel(Modifier.fillMaxWidth(), shape = RoundedRectangle(26.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FeatureRow(Icons.Rounded.ChatBubble, Candy.Sky, "聊天即首页", "打开即用，会话按工作区分组，左滑呼出液态玻璃抽屉。")
                FeatureRow(Icons.Rounded.Shield, Candy.Mint, "原生设备能力", "Shizuku 命令行、无障碍读屏、悬浮球随时唤醒。")
                FeatureRow(Icons.Rounded.FolderOpen, Candy.Grape, "DSH 插件原生运行", "支持 .tgz/.zip 插件与客户端槽位在应用内直接挂载。")
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, accent: Color, title: String, desc: String) {
    val cl = clear
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(36.dp).clip(RoundedRectangle(11.dp)).background(accent.copy(alpha = if (cl.dark) 0.24f else 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = ClearType.BodyStrong, color = cl.ink)
            Text(desc, style = ClearType.Label, color = cl.inkSoft)
        }
    }
}

@Composable
private fun PermissionsPage() {
    val cl = clear
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Text("先把能力打开", style = ClearType.Headline, color = cl.ink, modifier = Modifier.padding(top = 6.dp))
        Text(
            "这些权限让模型能真正操作手机与终端；缺哪项点哪项，返回会自动刷新。",
            style = ClearType.Label,
            color = cl.inkSoft,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
        )
        PermissionChecklist(Modifier.weight(1f))
    }
}

@Composable
private fun ReadyPage() {
    val cl = clear
    val context = LocalContext.current
    val specs = androidx.compose.runtime.remember { permissionSpecs(context) }
    val ready = specs.count { it.ready }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(34.dp))
        Box(Modifier.size(72.dp).clip(CircleShape).background(Candy.Lime.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Shield, null, tint = Candy.Lime, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("一切就绪", style = ClearType.Headline, color = cl.ink)
        Spacer(Modifier.height(6.dp))
        Text(
            if (ready == specs.size) "全部设备权限已就绪。" else "还有 ${specs.size - ready} 项暂未开启，之后可在设置中随时补齐。",
            style = ClearType.Body,
            color = cl.inkSoft,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        WashPanel(Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TipRow(Candy.Sky, "聊天", "发第一条消息自动建会话，左上角圆形玻璃钮呼出侧边栏。")
                TipRow(Candy.Grape, "液态玻璃工坊", "设置 → 主题和外观，可实时调节折射、色散、弹性与壁纸。")
                TipRow(Candy.Mint, "原生插件", "抽屉底栏进入插件中心，直接导入 DeepSeek Harness 插件包。")
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun TipRow(accent: Color, title: String, desc: String) {
    val cl = clear
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(Modifier.width(3.5.dp).height(34.dp).clip(Capsule).background(accent))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, style = ClearType.BodyStrong, color = cl.ink)
            Text(desc, style = ClearType.Label, color = cl.inkSoft)
        }
    }
}
