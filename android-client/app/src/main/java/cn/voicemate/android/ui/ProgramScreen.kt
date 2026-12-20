package cn.voicemate.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.voicemate.android.AppModel
import cn.voicemate.android.net.ConnState
import cn.voicemate.android.net.WinItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 程序控制页：电脑窗口列表（点选切换过去并聚焦其输入框）+ 语音文字输入发送。 */
@Composable
fun ProgramScreen(model: AppModel, modifier: Modifier = Modifier) {
    val state by model.client.state.collectAsState()
    val wins by model.client.windows.collectAsState()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var flash by remember { mutableStateOf(false) }

    val pcName = (state as? ConnState.Connected)?.pcName ?: ""
    val viaRelay = (state as? ConnState.Connected)?.viaRelay == true

    // 进入页面自动列出电脑窗口
    LaunchedEffect(Unit) { model.client.listWindows() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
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

        Spacer(Modifier.height(16.dp))

        // ---- 电脑窗口列表 ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "电脑窗口" + if (wins.isNotEmpty()) " · ${wins.size}" else "",
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF334155),
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { model.client.listWindows() }) { Text("↻ 刷新", fontSize = 12.sp) }
        }
        Spacer(Modifier.height(2.dp))
        WindowList(wins) { model.client.activateWin(it) }

        Spacer(Modifier.height(18.dp))

        // ---- 语音文字输入 ----
        Text(
            "语音输入", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF334155),
        )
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
                    if (v.isEmpty()) return@Button
                    model.client.sendText(v)
                    text = ""
                    flash = true
                    scope.launch { delay(1200); flash = false }
                },
                modifier = Modifier.weight(1.5f),
                enabled = !flash,
            ) { Text(if (flash) "✓ 已发送" else "发 送") }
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

/** 窗口列表：卡片条目（彩色首字母头像 + 标题 + 进程名），点选切换；空时显示引导。 */
@Composable
private fun WindowList(wins: List<WinItem>, onPick: (Long) -> Unit) {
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
                "点右上「↻ 刷新」列出电脑打开的窗口\n点窗口即可切换过去并聚焦它的输入框",
                fontSize = 11.sp, color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center, lineHeight = 17.sp,
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(wins) { w -> WindowCard(w, onPick) }
    }
}

private val AvatarPalette = listOf(
    0xFF3B82F6, 0xFF8B5CF6, 0xFFEC4899, 0xFFF97316,
    0xFF10B981, 0xFF06B6D4, 0xFFF59E0B, 0xFF64748B,
)

@Composable
private fun WindowCard(w: WinItem, onPick: (Long) -> Unit) {
    val hue = AvatarPalette[
        ((w.proc.hashCode() % AvatarPalette.size) + AvatarPalette.size) % AvatarPalette.size
    ]
    val letter = (w.proc.ifBlank { w.title }.trim().firstOrNull()?.uppercaseChar() ?: '?').toString()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(12.dp))
            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
            .clickable { onPick(w.hwnd) }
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
            Text(
                w.proc.ifBlank { "窗口" },
                fontSize = 10.sp, color = Color(0xFF94A3B8),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text("›", fontSize = 20.sp, color = Color(0xFFCBD5E1))
    }
}