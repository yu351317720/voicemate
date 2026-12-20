package cn.voicemate.android

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import cn.voicemate.android.net.ConnState
import cn.voicemate.android.net.VoiceMateClient
import cn.voicemate.android.ui.ConnectScreen
import cn.voicemate.android.ui.MainScreen
import cn.voicemate.android.ui.MouseScreen

/** 应用级状态：连接客户端 + 鼠标模式开关。 */
class AppModel(context: Context) {
    val client = VoiceMateClient(context)
    val prefs = context.getSharedPreferences("voicemate", Context.MODE_PRIVATE)
    // 连接后的首屏 = 鼠标控制页（语音页经"语音页"按钮切换）
    var mouseMode by mutableStateOf(true)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val model = remember { AppModel(applicationContext) }
            val state by model.client.state.collectAsState()
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val connected = state is ConnState.Connected
                    when {
                        connected && model.mouseMode -> MouseScreen(model)
                        connected -> MainScreen(model)
                        else -> ConnectScreen(model)
                    }
                }
            }
        }
    }
}