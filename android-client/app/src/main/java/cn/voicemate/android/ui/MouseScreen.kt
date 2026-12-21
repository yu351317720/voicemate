package cn.voicemate.android.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** 快速双击判定窗口（ms）：第一下抬起后此时限内再来一下 = 双击。 */
private const val DOUBLE_TAP_MS = 260L

/**
 * 鼠标控制页：
 * - 顶部"电脑屏幕"镜像：显示电脑端回推的真实光标位置；
 * - 鼠标形触控区手势（相对移动模型：按下不跳光标，滑动从当前光标继续）：
 *   单指滑动 = 相对移动电脑光标；
 *   单指点按 = 左键；快速双击 = 右键；双指点按 = 右键；双指滑动 = 滚轮；
 *   点按后第二下按住不放约 1s（震动提示）再滑动 = 按住左键拖拽 / 选中；
 * - 三键为锁定式（点亮 = 按住中，再点松开）：点亮后单指滑动 = 拖拽(左)/滚动(中)/框选(右)，
 *   锁定期间点按族/双指手势被抑制防误触；
 * - 灵敏度（缩放相对移动速度）；
 * - 底部语音转文本输入 + 发送。
 */
@Composable
fun MouseScreen(model: AppModel, modifier: Modifier = Modifier) {
    val cursor by model.client.cursor.collectAsState()
    val held by model.client.heldButton.collectAsState()
    val view = LocalView.current
    val density = LocalDensity.current
    var sensitivity by remember { mutableFloatStateOf(model.prefs.getFloat("sens", 0.5f)) }
    var text by remember { mutableStateOf("") }
    var flash by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, top = 20.dp, end = 14.dp, bottom = 10.dp),
    ) {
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
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color(0xFFF8FAFC), Color(0xFFE8EDF3)),
                    ),
                    padShape,
                )
                .border(1.5.dp, Color(0xFFCBD5E1), padShape)
                .pointerInput(Unit) {
                    // coroutineScope 提供 CoroutineScope receiver：双击待决左键 / 长按看门狗用 launch 起协程
                    coroutineScope {
                    val slop = with(density) { 14.dp.toPx() }
                    // 双击判定状态（跨手势存活）：第一下抬起后 260ms 内再来一下 = 快速双击
                    var lastTapUpAt = 0L
                    var pendingLeft: Job? = null

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        // 本次手势的相对移动增益：屏幕(宽/高)/触控区(宽/高) × 灵敏度
                        // （按下时读取，滑动不改基准；两轴分别换算，避免纵向过灵敏）
                        val sens = model.prefs.getFloat("sens", 0.5f)
                        val cur = model.client.cursor.value
                        val scaleX = if (cur != null && cur[2] > 0)
                            (cur[2].toFloat() / size.width) * (0.5f + sens) else 4f
                        val scaleY = if (cur != null && cur[3] > 0)
                            (cur[3].toFloat() / size.height) * (0.5f + sens) else 4f
                        var maxPointers = 1
                        var moved = 0f          // 本次手势累计移动距离
                        var dragging = false    // 左键已按下（拖拽中）
                        var longPressed = false // 按住满 1s → 拖拽就绪
                        var scrollAccum = 0f
                        var moveAccumX = 0f
                        var moveAccumY = 0f

                        // 看门狗：手指按住不动满 1s → 拖拽就绪 + 震动提示。
                        // 移动中不触发；双击的第二下按住不放同样计入。
                        val longPressJob = launch {
                            var lastMoved = moved
                            var stillTicks = 0
                            while (true) {
                                delay(100)
                                if (moved == lastMoved) stillTicks++ else stillTicks = 0
                                lastMoved = moved
                                if (stillTicks >= 10 && !longPressed && model.client.heldButton.value == null) {
                                    // 锁定按键期间不触发（那 1s 提示的是"手势拖拽就绪"，会误导）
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
                                    // 全部抬起：没怎么动且非长按 → 点按族（锁定按键期间抑制，防误触）
                                    if (!dragging && moved <= slop && !longPressed) {
                                        val latch = model.client.heldButton.value
                                        if (latch != null) {
                                            pendingLeft?.cancel(); lastTapUpAt = 0L
                                        } else {
                                            val now = System.currentTimeMillis()
                                            when {
                                                maxPointers >= 2 -> {
                            // 双指点按 = 右键
                            pendingLeft?.cancel(); lastTapUpAt = 0L
                            android.util.Log.d("VMGesture", "twofinger -> right")
                            model.client.click("right")
                                                }
                                                now - lastTapUpAt < DOUBLE_TAP_MS &&
                                                    pendingLeft?.isActive == true -> {
                            // 快速双击 = 右键：取消第一下挂起的左键
                            pendingLeft?.cancel(); lastTapUpAt = 0L
                            android.util.Log.d("VMGesture", "doubletap -> right")
                            model.client.click("right")
                                                }
                                                else -> {
                                                    lastTapUpAt = now
                                                    pendingLeft = launch {
                                                        delay(DOUBLE_TAP_MS)
                                                        android.util.Log.d("VMGesture", "tap -> left")
                                                        model.client.click("left")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    break
                                }

                                // 累计本帧位移
                                var dxSum = 0f
                                var dySum = 0f
                                var n = 0
                                for (c in event.changes) {
                                    if (c.position != c.previousPosition) {
                                        val d = c.position - c.previousPosition
                                        moved += abs(d.x) + abs(d.y)
                                        dxSum += d.x
                                        dySum += d.y
                                        n++
                                        c.consume()
                                    }
                                }

                                val latch = model.client.heldButton.value
                                if (pointers == 1 && moved > slop && latch == "middle") {
                                    // 中键锁定：单指滑动 = 滚轮（替代双指手势，方向语义一致）
                                    longPressJob.cancel()
                                    scrollAccum += dySum
                                    if (abs(scrollAccum) >= 20f) {
                                        model.client.scroll(scrollAccum.roundToInt() * 4)
                                        scrollAccum = 0f
                                    }
                                } else if (pointers == 1 && moved > slop) {
                                    // 单指滑动：相对移动 —— 从电脑当前光标继续，
                                    // 按下时不跳映射位置（不再"每次从中间开始"）。
                                    // 锁定左/右键期间移动 = 按住拖拽/框选（键已按下，纯移动即可）。
                                    if (latch == null && longPressed && !dragging) {
                                        model.client.clickAction("left", "down")
                                        dragging = true
                                        android.util.Log.d("VMGesture", "drag start (left down)")
                                    }
                                    moveAccumX += dxSum * scaleX
                                    moveAccumY += dySum * scaleY
                                    if (abs(moveAccumX) >= 8f || abs(moveAccumY) >= 8f) {
                                        model.client.sendMouseRel(
                                            moveAccumX.roundToInt().coerceIn(-200, 200),
                                            moveAccumY.roundToInt().coerceIn(-200, 200),
                                        )
                                        moveAccumX = 0f
                                        moveAccumY = 0f
                                    }
                                } else if (pointers >= 2 && moved > slop && latch == null) {
                                    // 双指滑动：滚轮（自然方向，与手指移动同号）；锁定期间抑制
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
                    "滑动 = 移动 · 点按 = 左键 · 双击 = 右键\n双指滑动 = 滚动 · 按住1秒再滑 = 拖拽\n点亮左/中/右键再滑动：\n拖拽 / 滚动 / 框选（再点熄灭）",
                    fontSize = 10.sp, color = Color(0xFF64748B),
                    lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // 三键锁定式：点亮 = 该键按住中（触控板滑动 = 拖拽/滚动/框选），再点松开
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("左键" to "left", "中键" to "middle", "右键" to "right").forEach { (label, btn) ->
                val on = held == btn
                if (on) {
                    Button(
                        onClick = { model.client.toggleLatch(btn) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF4F46E5),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.weight(1f),
                    ) { Text("$label ·按住", fontSize = 13.sp) }
                } else {
                    OutlinedButton(
                        onClick = { model.client.toggleLatch(btn) },
                        modifier = Modifier.weight(1f),
                    ) { Text(label, fontSize = 13.sp) }
                }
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

        Spacer(Modifier.height(10.dp))

        // 语音输入：输入框在上、清空/发送在下一行（与程序控制页一致）
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("🎤 语音转文字… 点按后说话", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { model.client.clearInput() },
                modifier = Modifier.weight(1f),
            ) { Text("清空", fontSize = 13.sp) }
            Button(
                onClick = {
                    val v = text.trim()
                    if (v.isNotEmpty()) {
                        model.client.sendText(v)
                        text = ""
                        flash = true
                        scope.launch { delay(1200); flash = false }
                    } else {
                        // 输入框为空时：发送 = 按电脑的回车键
                        model.client.sendKey("enter")
                    }
                },
                modifier = Modifier.weight(1.5f),
            ) { Text(if (flash) "✓ 已发送" else if (text.isBlank()) "Enter ↵" else "发 送", fontSize = 13.sp) }
        }

        Spacer(Modifier.height(12.dp))
        GitHubFooter()
    }
}