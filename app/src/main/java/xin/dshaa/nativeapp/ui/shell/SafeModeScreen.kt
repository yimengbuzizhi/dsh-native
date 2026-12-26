package xin.dshaa.nativeapp.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import xin.dshaa.nativeapp.chat.AppViewModel
import xin.dshaa.nativeapp.data.BuiltinPlugins
import xin.dshaa.ui.design.glass.AuroraMoods
import xin.dshaa.ui.design.glass.AuroraScreen
import xin.dshaa.ui.design.glass.Candy
import xin.dshaa.ui.design.glass.ClearType
import xin.dshaa.ui.design.glass.GlassCard
import xin.dshaa.ui.design.glass.GlassPill
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.clear
import xin.dshaa.ui.design.theme.DshTheme2
import androidx.compose.foundation.background

@Composable
fun SafeModeScreen(vm: AppViewModel, onOpenPlugins: () -> Unit = {}) {
    val c = DshTheme2.colors
    val cl = clear
    val context = androidx.compose.ui.platform.LocalContext.current
    AuroraScreen(AuroraMoods.Settings) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            GlassCard(
                Modifier.fillMaxWidth(),
                shape = RoundedRectangle(30.dp),
                wash = cl.frost,
                blur = 18.dp,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).background(Candy.Tangerine.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Extension, contentDescription = null, tint = Candy.Tangerine, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("界面插件已停用", style = ClearType.Headline, color = cl.ink)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "内置界面插件（${BuiltinPlugins.NATIVE_UI_SHELL}）当前已关闭。这是安全模式：一键重新启用即可恢复，所有数据与插件不受影响。",
                        style = ClearType.Body,
                        color = cl.inkSoft,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(22.dp))
                    GlassPill(
                        onClick = {
                            vm.setBuiltinPluginEnabled(BuiltinPlugins.NATIVE_UI_SHELL, true)
                            runCatching {
                                val intent = android.content.Intent(context, xin.dshaa.nativeapp.MainActivity::class.java)
                                    .addFlags(
                                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                                            android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK,
                                    )
                                context.startActivity(intent)
                            }
                        },
                        tint = c.brand,
                        height = 48.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("重新启用原生界面", style = ClearType.BodyStrong, color = Color.White)
                    }
                    Spacer(Modifier.height(10.dp))
                    GlassPill(
                        onClick = onOpenPlugins,
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("管理插件 / 选择界面壳", style = ClearType.BodyStrong, color = cl.ink)
                    }
                    vm.shellTargetsUi.filter { it.unavailableReason == null && !it.active }.forEach { target ->
                        TextButton(onClick = { vm.selectShell(target.selectionValue) }) {
                            Text("使用 ${target.label}", color = cl.inkSoft)
                        }
                    }
                }
            }
        }
    }
}
