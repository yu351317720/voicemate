package cn.voicemate.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.voicemate.android.AppModel
import cn.voicemate.android.net.ConnState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 主输入页：状态条 + 文本输入（系统键盘语音）+ 发送 + 进入鼠标模式。 */
@Composable
fun MainScreen(model: AppModel) {
    val state by model.client.state.collectAsState()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var flash by remember { mutableStateOf(false) }

    val pcName = (state as? ConnState.Connected)?.pcName ?: ""
    val viaRelay = (state as? ConnState.Connected)?.viaRelay == true

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "● 已连接 · $pcName" + if (viaRelay) "（中继）" else "（局域网）",
                color = Color(0xFF059669), fontSize = 13.sp,
                modifier = Modifier
                    .background(Color(0xFFECFDF5), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { model.client.disconnect() }) { Text("断开", fontSize = 12.sp) }
        }

        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("点按此处输入… 用系统键盘的 🎤 说话") },
            modifier = Modifier.fillMaxWidth().height(170.dp),
            maxLines = 6,
        )

        Spacer(Modifier.height(10.dp))
        Text(
            "💡 兼容任意输入法：Gboard / 讯飞 / 搜狗 / iOS 听写。",
            fontSize = 11.sp, color = Color(0xFF92400E),
            modifier = Modifier
                .background(Color(0xFFFFFBEB), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .fillMaxWidth(),
        )

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { model.mouseMode = true },
                modifier = Modifier.weight(1f),
            ) { Text("🖱 鼠标控制") }
            Button(
                onClick = {
                    val v = text.trim()
                    if (v.isEmpty()) return@Button
                    model.client.sendText(v)
                    text = ""
                    flash = true
                    scope.launch { delay(1200); flash = false }
                },
                modifier = Modifier.weight(1.4f),
                enabled = !flash,
            ) { Text(if (flash) "✓ 已发送" else "发 送") }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "文字将出现在电脑当前光标处（逐字键入）。特殊软件不支持时，可在电脑端切换为剪贴板粘贴模式。",
            fontSize = 11.sp, color = Color(0xFF94A3B8),
        )
    }
}