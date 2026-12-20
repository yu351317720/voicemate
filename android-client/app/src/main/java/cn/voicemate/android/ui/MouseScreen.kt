package cn.voicemate.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.voicemate.android.AppModel
import cn.voicemate.android.net.ConnState
import kotlin.math.roundToInt

/**
 * 鼠标控制页：
 * - 顶部"电脑屏幕"镜像：显示电脑端回推的真实光标位置；
 * - 鼠标形触控区：按住滑动 → mouse_abs 实时映射到电脑光标；
 * - 左/右/中键 + 灵敏度；
 * - 底部语音转文本输入 + 发送（控制鼠标的同时可说话上屏）。
 */
@Composable
fun MouseScreen(model: AppModel) {
    val cursor by model.client.cursor.collectAsState()
    val state by model.client.state.collectAsState()
    var sensitivity by remember { mutableFloatStateOf(model.prefs.getFloat("sens", 0.5f)) }
    var text by remember { mutableStateOf("") }

    // 顶部留更多空隙：状态条与按钮不贴顶，整体下移
    Column(modifier = Modifier.fillMaxSize().padding(start = 14.dp, top = 30.dp, end = 14.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "● 已连接 · 鼠标模式",
                color = Color(0xFF059669), fontSize = 13.sp,
                modifier = Modifier
                    .background(Color(0xFFECFDF5), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { model.mouseMode = false }) { Text("语音页", fontSize = 12.sp) }
        }

        Spacer(Modifier.height(8.dp))

        // 电脑屏幕镜像
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .background(Color(0xFF1E293B), RoundedCornerShape(10.dp)),
        ) {
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            Text(
                "电脑屏幕 · 光标镜像",
                color = Color(0xFF64748B), fontSize = 9.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            )
            val c = cursor
            if (c != null && c[2] > 0 && c[3] > 0) {
                val fx = c[0].toFloat() / c[2]
                val fy = c[1].toFloat() / c[3]
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .offset { IntOffset((fx * w).roundToInt() - 6, (fy * h).roundToInt() - 6) }
                        .background(Color.White, RoundedCornerShape(50))
                        .border(3.dp, Color(0x883B82F6), RoundedCornerShape(50)),
                )
                Text(
                    "(${(fx * 100).roundToInt()}%, ${(fy * 100).roundToInt()}%)",
                    color = Color(0xFF7DD3FC), fontSize = 9.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // 鼠标形触控区
        // 鼠标轮廓：大圆角近似
        val padShape = RoundedCornerShape(percent = 46)
        Box(
            modifier = Modifier
                .width(190.dp)
                .height(218.dp)
                .align(Alignment.CenterHorizontally)
                .background(Color(0xFFF1F5F9), padShape)
                .border(2.dp, Color(0xFFCBD5E1), padShape)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, _ ->
                            change.consume()
                            // 全范围映射：触控区边缘 = 屏幕边缘，否则任务栏等边缘区域够不到
                            val fx = (change.position.x / size.width).coerceIn(0f, 1f)
                            val fy = (change.position.y / size.height).coerceIn(0f, 1f)
                            model.client.sendMouseAbs(fx, fy)
                        },
                    )
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .padding(bottom = 60.dp)
                        .size(width = 7.dp, height = 18.dp)
                        .background(Color(0xFF94A3B8), RoundedCornerShape(4.dp)),
                )
                Text(
                    "按住滑动 = 移动电脑鼠标\n点按 = 左键 · 双指 = 右键\n长按拖动 = 拖拽 / 选中",
                    fontSize = 11.sp, color = Color(0xFF64748B),
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(bottom = 22.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("左键" to "left", "右键" to "right", "中键" to "middle").forEach { (label, btn) ->
                OutlinedButton(
                    onClick = { model.client.click(btn) },
                    modifier = Modifier.weight(1f),
                ) { Text(label, fontSize = 13.sp) }
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("灵敏度", fontSize = 12.sp, color = Color(0xFF64748B))
            Slider(
                value = sensitivity,
                onValueChange = {
                    sensitivity = it
                    model.prefs.edit().putFloat("sens", it).apply()
                },
                modifier = Modifier.weight(1f),
            )
            Text("${(sensitivity * 100).roundToInt()}%", fontSize = 12.sp, color = Color(0xFF64748B))
        }

        Spacer(Modifier.height(6.dp))

        // 语音转文本 + 发送
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("🎤 语音转文字…", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = {
                val v = text.trim()
                if (v.isNotEmpty()) {
                    model.client.sendText(v)
                    text = ""
                }
            }) { Text("发送", fontSize = 13.sp) }
        }
    }
}

