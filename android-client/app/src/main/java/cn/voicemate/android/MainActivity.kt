package cn.voicemate.android

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import cn.voicemate.android.net.ConnState
import cn.voicemate.android.net.VoiceMateClient
import cn.voicemate.android.ui.ConnectScreen
import cn.voicemate.android.ui.MouseScreen
import cn.voicemate.android.ui.ProgramScreen

/** 全局配色：靛蓝主色 + 石板灰中性色，卡片白底、页面浅灰底，统一全 App 观感。 */
private val AppColorScheme = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF312E81),
    secondary = Color(0xFF0F766E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF134E4A),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF64748B),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
)

/** 应用级状态：连接客户端 + 当前底部菜单（0 = 鼠标控制，1 = 程序控制）。 */
class AppModel(context: Context) {
    val client = VoiceMateClient(context)
    val prefs = context.getSharedPreferences("voicemate", Context.MODE_PRIVATE)
    var tab by mutableIntStateOf(0)

    /** 程序控制页选中的窗口 hwnd（0 = 无选中；切换菜单不丢失，重连/断开时清除）。 */
    var selectedHwnd by mutableLongStateOf(0L)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val model = remember { AppModel(applicationContext) }
            val state by model.client.state.collectAsState()
            MaterialTheme(colorScheme = AppColorScheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (state !is ConnState.Connected) {
                        ConnectScreen(model)
                        return@Surface
                    }
                    // 连接后：底部两个菜单 —— 鼠标控制 / 程序控制
                    Scaffold(
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = model.tab == 0,
                                    onClick = { model.tab = 0 },
                                    icon = { Text("🖱", fontSize = 19.sp) },
                                    label = { Text("鼠标控制", fontSize = 11.sp) },
                                )
                                NavigationBarItem(
                                    selected = model.tab == 1,
                                    onClick = { model.tab = 1 },
                                    icon = { Text("🪟", fontSize = 19.sp) },
                                    label = { Text("程序控制", fontSize = 11.sp) },
                                )
                            }
                        },
                    ) { inner ->
                        when (model.tab) {
                            1 -> ProgramScreen(model, Modifier.padding(inner))
                            else -> MouseScreen(model, Modifier.padding(inner))
                        }
                    }
                }
            }
        }
    }
}