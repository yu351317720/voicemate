package cn.voicemate.android.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.voicemate.android.AppModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 鼠标控制页：
 * - 顶部"电脑屏幕"镜像：显示电脑端回推的真实光标位置；
 * - 鼠标形触控区手势：
 *   单指滑动 = 移动电脑光标（全范围映射）；
 *   单指点按 = 左键；双指点按 = 右键；双指滑动 = 滚轮；
 *   长按不动（约 0.36s，有震动提示）再滑动 = 按住左键拖拽 / 选中；
 * - 左/右/中键 + 清空按钮、灵敏度；
 * - 底部语音转文本输入 + 发送。
 */
@Composable
fun MouseScreen(model: AppModel, modifier: Modifier = Modifier) {
    val cursor by model.client.cursor.collectAsState()
    val view = LocalView.current
    val density = LocalDensity.current
    var sensitivity by remember { mutableFloatStateOf(model.prefs.getFloat("sens", 0.5f)) }
    var text by remember { mutableStateOf("") }

    Column(modifier.fillMaxSize().padding(start = 14.dp, top = 20.dp, end = 14.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "● 已连接 · 鼠标控制",
                color = Color(0xFF059669), fontSize = 13.sp,
                modifier = Modifier
                    .background(Color(0xFFECFDF5), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { model.client.disconnect() }) { Text("断开", fontSize = 12.sp) }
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

        // 鼠标形触控区（手势引擎见 pointerInput）
        val padShape = RoundedCornerShape(percent = 46)
        Box(
            modifier = Modifier
                .width(190.dp)
                .height(218.dp)
                .align(Alignment.CenterHorizontally)
                .background(Color(0xFFF1F5F9), padShape)
                .border(2.dp, Color(0xFFCBD5E1), padShape)
                .pointerInput(Unit) {
                    // coroutineScope 提供 CoroutineScope 接收者：长按看门狗用 launch 起协程
                    coroutineScope {
                    val slop = with(density) { 14.dp.toPx() }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var maxPointers = 1
                        var moved = 0f          // 本次手势累计移动距离
                        var dragging = false    // 左键已按下（拖拽中）
                        var longPressed = false // 长按就绪
                        var scrollAccum = 0f

                        // 看门狗：手指静止约 0.36s → 长按就绪 + 震动提示。
                        // 移动中不触发；停住再长按同样可以重新就绪。
                        val longPressJob = launch {
                            var lastMoved = moved
                            var stillTicks = 0
                            while (true) {
                                delay(120)
                                if (moved == lastMoved) stillTicks++ else stillTicks = 0
                                lastMoved = moved
                                if (stillTicks >= 3 && !longPressed) {
                                    longPressed = true
                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                }
                            }
                        }
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val active = event.changes.filter { it.pressed }
                                val pointers = active.size
                                maxPointers = maxOf(maxPointers, pointers)

                                if (pointers == 0) {
                                    // 全部抬起：没怎么动且非长按 → 点按
                                    // 单指 = 左键，双指 = 右键
                                    if (!dragging && moved <= slop && !longPressed) {
                                        val btn = if (maxPointers >= 2) "right" else "left"
                                        android.util.Log.d("VMGesture", "tap -> $btn")
                                        model.client.click(btn)
                                    }
                                    break
                                }

                                // 累计本帧位移
                                var dySum = 0f
                                var n = 0
                                for (c in event.changes) {
                                    if (c.position != c.previousPosition) {
                                        val d = c.position - c.previousPosition
                                        moved += abs(d.x) + abs(d.y)
                                        dySum += d.y
                                        n++
                                        c.consume()
                                    }
                                }

                                if (pointers == 1 && moved > slop) {
                                    // 单指滑动：全范围映射电脑光标；
                                    // 长按就绪后再滑 → 先移光标再按下左键，进入拖拽
                                    val p = active.first().position
                                    val fx = (p.x / size.width).coerceIn(0f, 1f)
                                    val fy = (p.y / size.height).coerceIn(0f, 1f)
                                    model.client.sendMouseAbs(fx, fy)
                                    if (longPressed && !dragging) {
                                        model.client.clickAction("left", "down")
                                        dragging = true
                                        android.util.Log.d("VMGesture", "drag start (left down)")
                                    }
                                } else if (pointers >= 2 && moved > slop) {
                                    // 双指滑动：滚轮（自然方向，与手指移动同号）
                                    longPressJob.cancel()
                                    if (n > 0) {
                                        scrollAccum += dySum / n
                                        if (abs(scrollAccum) >= 20f) {
                                            model.client.scroll(scrollAccum.roundToInt() * 4)
                                            scrollAccum = 0f
                                        }
                                    }
                                }
                            }
                        } finally {
                            longPressJob.cancel()
                            if (dragging) {
                                model.client.clickAction("left", "up")
                                android.util.Log.d("VMGesture", "drag end (left up)")
                            }
                        }
                    }
                    }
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
                    "滑动 = 移动 · 点按 = 左键\n双指 = 右键 / 滚动\n长按不动再滑 = 拖拽选中",
                    fontSize = 10.5.sp, color = Color(0xFF64748B),
                    lineHeight = 16.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(bottom = 20.dp),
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
            OutlinedButton(
                onClick = { model.client.clearInput() },
                modifier = Modifier.weight(1f),
            ) { Text("清空", fontSize = 13.sp) }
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

        Spacer(Modifier.weight(1f))
        GitHubFooter()
    }
}