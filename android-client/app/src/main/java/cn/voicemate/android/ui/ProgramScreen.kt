package cn.voicemate.android.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.voicemate.android.AppModel
import cn.voicemate.android.net.ConnState
import cn.voicemate.android.net.ConnVia
import cn.voicemate.android.net.WinItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 程序控制页：电脑窗口列表（单击选中 / 双击切换 / 左滑关闭）+ 语音文字输入发送。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProgramScreen(model: AppModel, modifier: Modifier = Modifier) {
    val state by model.client.state.collectAsState()
    val wins by model.client.windows.collectAsState()
    val fg by model.client.foregroundHwnd.collectAsState()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var flash by remember { mutableStateOf(false) }

    val pcName = (state as? ConnState.Connected)?.pcName ?: ""
    val viaLabel = when ((state as? ConnState.Connected)?.via) {
        ConnVia.Relay -> "中继"
        ConnVia.Public -> "公网"
        ConnVia.Lan -> "局域网"
        null -> "局域网"
    }

    // 进入页面自动列出电脑窗口；断线时清除选中态
    LaunchedEffect(Unit) { model.client.listWindows() }
    LaunchedEffect(state) {
        if (state !is ConnState.Connected) model.selectedHwnd = 0L
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "● 已连接 · $pcName（$viaLabel）",
                color = Color(0xFF059669), fontSize = 13.sp,
                modifier = Modifier
                    .background(Color(0xFFECFDF5), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { model.client.disconnect() }) { Text("断开", fontSize = 12.sp) }
        }

        Spacer(Modifier.height(16.dp))

        // ---- 电脑窗口列表 ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(14.dp).background(Color(0xFF4F46E5), RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(8.dp))
            Text(
                "电脑窗口" + if (wins.isNotEmpty()) " · ${wins.size}" else "",
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF334155),
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { model.client.listWindows() }) { Text("↻ 刷新", fontSize = 12.sp) }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "单击 = 选中并切到该窗口 · 双击当前窗口 = 最小化 · 向左滑 = 关闭",
            fontSize = 11.sp, color = Color(0xFF64748B),
        )
        Spacer(Modifier.height(6.dp))
        WindowList(wins, fg, model,
            onPick = { w ->
                // 单击 = 选中 + 电脑端激活置顶（列表排序保持不变）
                model.selectedHwnd = w.hwnd
                model.client.activateWin(w.hwnd)
                scope.launch { delay(500); model.client.listWindows() }
            },
            onDoublePick = { w ->
                // 双击：当前前台窗口 = 最小化；其他窗口 = 同样切过去
                if (w.hwnd == fg) model.client.minimizeWin(w.hwnd) else model.client.activateWin(w.hwnd)
                scope.launch { delay(500); model.client.listWindows() }
            },
        )

        Spacer(Modifier.height(18.dp))

        // ---- 语音文字输入 ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(14.dp).background(Color(0xFF4F46E5), RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(8.dp))
            Text("语音输入", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF334155))
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("点按此处输入… 用系统键盘的 🎤 说话") },
            modifier = Modifier.fillMaxWidth().height(110.dp),
            maxLines = 4,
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
            ) { Text(if (flash) "✓ 已发送" else if (text.isBlank()) "Enter ↵" else "发 送") }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "💡 文字将出现在电脑当前光标处；兼容 Gboard / 讯飞 / 搜狗等任意输入法的 🎤。",
            fontSize = 11.sp, color = Color(0xFF92400E),
            modifier = Modifier
                .background(Color(0xFFFFFBEB), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .fillMaxWidth(),
        )

        Spacer(Modifier.height(12.dp))
        GitHubFooter()
    }
}

/**
 * 窗口列表：整块装在一个圆角边框框里（约 4 个窗口一屏），
 * 框内最下方有两个向上箭头，提示"还能往上滑看更多窗口"。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WindowList(
    wins: List<WinItem>,
    fg: Long,
    model: AppModel,
    onPick: (WinItem) -> Unit,
    onDoublePick: (WinItem) -> Unit,
) {
    if (wins.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 92.dp)
                .background(Color(0xFFF8FAFC), RoundedCornerShape(12.dp))
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "点右上「↻ 刷新」列出电脑打开的窗口\n单击 = 切到该窗口；左滑 = 关闭",
                fontSize = 11.sp, color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center, lineHeight = 17.sp,
            )
        }
        return
    }
    val more = wins.size > 4
    val frameShape = RoundedCornerShape(16.dp)
    // 列表区高度 = 可见卡片数 × 卡片高 + 间距 + 上下留白（固定 4 张一屏）
    val visible = minOf(wins.size, 4)
    val listHeight = (8 + visible * 60 + (visible - 1) * 8 + 8).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFF8FAFC), frameShape)
            .border(1.dp, Color(0xFFE2E8F0), frameShape)
            .clip(frameShape),
    ) {
        Box(Modifier.fillMaxWidth().height(listHeight)) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(wins) { w ->
                    SwipeCloseCard(w, fg, model, onPick, onDoublePick)
                }
            }
            // 列表区底部渐隐：下一张卡片的上沿淡出，暗示下面还有内容
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color(0x00F8FAFC), Color(0xFFF8FAFC)),
                        ),
                    ),
            )
        }
        if (more) {
            // 框内最下方：独立的一条，两个向上箭头（提示可继续上滑）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF1F5F9)),
            ) {
                Box(
                    Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE2E8F0)),
                )
                Box(
                    Modifier.fillMaxWidth().height(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("↑", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4F46E5))
                        Text("↑", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4F46E5))
                    }
                }
            }
        }
    }
}

/** 单张窗口卡片：向左滑露出右侧红色「关闭」块（与卡片等高、左侧直角右侧圆角）。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeCloseCard(
    w: WinItem,
    fg: Long,
    model: AppModel,
    onPick: (WinItem) -> Unit,
    onDoublePick: (WinItem) -> Unit,
) {
    val density = LocalDensity.current
    val closeWidthPx = with(density) { 76.dp.toPx() }
    var offX by remember(w.hwnd) { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val swiped = offX < -1f

    Box(Modifier.fillMaxWidth().clipToBounds()) {
        // 红色关闭块：matchParentSize 拿到父容器（= 卡片）高度，保证与卡片等高；
        // 左侧直角（与卡片形成竖直分割线），右侧圆角（与卡片圆角呼应）。
        Box(Modifier.matchParentSize()) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(76.dp)
                    .fillMaxHeight()
                    .background(
                        Color(0xFFDC2626),
                        // 左侧直角（与卡片形成竖直分割线）、右侧圆角
                        RoundedCornerShape(
                            topStart = 0.dp, topEnd = 12.dp,
                            bottomEnd = 12.dp, bottomStart = 0.dp,
                        ),
                    )
                    .clickable {
                        model.client.closeWin(w.hwnd)
                        scope.launch { delay(600); model.client.listWindows() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("✕\n关闭", color = Color.White, fontSize = 12.sp,
                    fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, lineHeight = 16.sp)
            }
        }
        // 卡片本体（可左滑；滑出后右侧切角，与红色块无缝对接）
        Box(
            Modifier
                .offset { IntOffset(offX.roundToInt(), 0) }
                .pointerInput(w.hwnd) {
                    detectHorizontalDragGestures { _, drag ->
                        offX = (offX + drag).coerceIn(-closeWidthPx, 0f)
                    }
                },
        ) {
            WindowCard(
                w = w,
                active = w.hwnd == fg,
                selected = w.hwnd == model.selectedHwnd,
                swiped = swiped,
                onSingleClick = {
                    if (offX < -closeWidthPx / 4) offX = 0f // 露出关闭时先收起
                    onPick(w)
                },
                onDoublePick = { onDoublePick(w) },
            )
        }
    }
}

private val AvatarPalette = listOf(
    0xFF3B82F6, 0xFF8B5CF6, 0xFFEC4899, 0xFFF97316,
    0xFF10B981, 0xFF06B6D4, 0xFFF59E0B, 0xFF64748B,
)

/** 窗口卡片：绿色 = 电脑当前前台窗口；靛蓝描边 = 手机端选中。滑出关闭时右侧切直角。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WindowCard(
    w: WinItem,
    active: Boolean,
    selected: Boolean,
    swiped: Boolean = false,
    onSingleClick: () -> Unit,
    onDoublePick: () -> Unit,
) {
    val hue = AvatarPalette[
        ((w.proc.hashCode() % AvatarPalette.size) + AvatarPalette.size) % AvatarPalette.size
    ]
    val letter = (w.proc.ifBlank { w.title }.trim().firstOrNull()?.uppercaseChar() ?: '?').toString()
    // 滑出时右侧切直角，与红色关闭块形成竖直分割线
    val shape = if (swiped)
        RoundedCornerShape(
            topStart = 12.dp, topEnd = 0.dp,
            bottomEnd = 0.dp, bottomStart = 12.dp,
        )
    else
        RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, shape)
            .background(
                when {
                    active -> Color(0xFFF0FDF4)
                    selected -> Color(0xFFEEF2FF)
                    else -> Color.White
                },
                shape,
            )
            .border(
                if (selected) 2.dp else if (active) 1.5.dp else 1.dp,
                when {
                    selected -> Color(0xFF4F46E5)
                    active -> Color(0xFF86EFAC)
                    else -> Color(0xFFE2E8F0)
                },
                shape,
            )
            .combinedClickable(
                onClick = onSingleClick,
                onDoubleClick = onDoublePick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(Color(hue), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(letter, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                w.title.ifBlank { w.proc },
                fontSize = 13.sp, color = Color(0xFF1E293B), fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    w.proc.ifBlank { "窗口" },
                    fontSize = 10.sp, color = Color(0xFF94A3B8),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (active) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "当前",
                        fontSize = 9.sp, color = Color(0xFF059669),
                        modifier = Modifier
                            .background(Color(0xFFD1FAE5), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "已选",
                        fontSize = 9.sp, color = Color(0xFF4F46E5),
                        modifier = Modifier
                            .background(Color(0xFFE0E7FF), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }
        Text(if (selected) "✓" else "›", fontSize = 18.sp, color = if (selected) Color(0xFF4F46E5) else Color(0xFFCBD5E1))
    }
}