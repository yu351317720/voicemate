package cn.voicemate.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.voicemate.android.AppModel
import cn.voicemate.android.net.ConnState
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

/** 连接页：局域网（IP 直连，MVP）/ 验证码（中继）两个标签。 */
@Composable
fun ConnectScreen(model: AppModel) {
    val state by model.client.state.collectAsState()
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var host by rememberSaveable { mutableStateOf(model.prefs.getString("last_host", "") ?: "") }
    var port by rememberSaveable { mutableStateOf(model.prefs.getString("last_port", "8765") ?: "8765") }
    var relayHost by rememberSaveable { mutableStateOf(model.prefs.getString("relay_host", "10.0.2.2:8790") ?: "10.0.2.2:8790") }
    var code by rememberSaveable { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var pin by rememberSaveable { mutableStateOf("") }
    var pinAutoSubmitted by remember { mutableStateOf(false) }
    var pendingUrl by remember { mutableStateOf("") }

    val statusText = when (val s = state) {
        is ConnState.Disconnected -> "未连接"
        is ConnState.Connecting -> "连接中… ${s.url}"
        is ConnState.Connected -> "已连接 ${s.pcName}"
        is ConnState.Failed -> when (s.reason) {
            "need_pin" -> "需要配对码"
            "pin_mismatch" -> "配对码错误"
            "too_many_attempts" -> "配对失败次数过多，请稍后再试"
            "unknown_token" -> "令牌失效，请重新配对"
            else -> "连接失败：${s.reason}"
        }
    }

    LaunchedEffect(state) {
        if (state is ConnState.Failed && (state as ConnState.Failed).reason == "need_pin") {
            showPin = true
        }
    }

    fun startConnect(url: String, pin: String? = null) {
        pendingUrl = url
        showPin = false
        model.client.connect(url, pin)
    }

    /**
     * 扫码结果：
     * - 旧格式：voicemate://192.168.0.100:8765/voicemate?pin=9221
     * - 公网格式：voicemate://wss://abc.cpolar.top/voicemate?pin=K7M2A3F9
     *   （host 位是完整 URL 时按完整 URL 处理，scheme 为 ws/wss）
     */
    fun onQrScanned(content: String) {
        val text = content.trim()
        val m = Regex("""^voicemate://([^?]+)(?:\?pin=([A-Za-z0-9]{4,16}))?$""").find(text) ?: return
        val target = m.groupValues[1]           // host:port/path 或 wss://host/path
        val qrPin = m.groupValues[2]

        // 完整 URL（含 scheme）→ 直接使用；保存时保留 scheme，重连才不会把 wss 降成 ws
        if (target.startsWith("ws://", true) || target.startsWith("wss://", true)) {
            val wsUrl = if (target.endsWith("/voicemate")) target else "$target/voicemate"
            val savedHost = wsUrl.substringAfter("://").substringBefore("/")
            val withScheme = if (wsUrl.endsWith("/voicemate")) wsUrl.removeSuffix("/voicemate") else wsUrl
            val savedPort = savedHost.substringAfter(':', "8765").takeIf { ':' in savedHost } ?: "443"
            model.prefs.edit().putString("last_host", withScheme).putString("last_port", savedPort).apply()
            host = withScheme
            port = savedPort
            if (qrPin.isNotEmpty()) startConnect(wsUrl, qrPin) else startConnect(wsUrl, null)
            return
        }

        // 旧格式：host:port[/path]
        val hp = Regex("""^([^:/]+)(?::(\d+))?""").find(target) ?: return
        val h = hp.groupValues[1]
        val p = hp.groupValues[2].ifEmpty { port.ifBlank { "8765" } }
        host = h
        port = p
        model.prefs.edit().putString("last_host", h).putString("last_port", p).apply()
        val url = "ws://$h:$p/voicemate"
        if (qrPin.isNotEmpty()) startConnect(url, qrPin) else startConnect(url, null)
    }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { onQrScanned(it) }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(22.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Text("语音伴侣", style = MaterialTheme.typography.headlineMedium)
        Text(
            statusText,
            color = if (state is ConnState.Connected) Color(0xFF059669) else Color(0xFF64748B),
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 18.dp),
        )

        // 模式切换
        Row2(tab) { t -> tab = t }

        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = {
                scanLauncher.launch(
                    ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt("把摄像头对准电脑端屏幕上的二维码")
                        setBeepEnabled(false)
                    }
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("📷 扫码连接（自动填地址与配对码）") }

        Spacer(Modifier.height(14.dp))

        if (tab == 0) {
            OutlinedTextField(
                value = host, onValueChange = { host = it },
                label = { Text("电脑地址（模拟器填 10.0.2.2；公网可填 wss://域名）") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = port, onValueChange = { port = it },
                label = { Text("端口（公网 wss 一般填 443）") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    model.prefs.edit().putString("last_host", host).putString("last_port", port).apply()
                    // 地址里带 ws:// 或 wss:// → 按完整 URL 处理（公网 / 内网穿透场景）
                    val url = if (host.startsWith("ws://", true) || host.startsWith("wss://", true))
                        (if (host.trimEnd('/').endsWith("/voicemate")) host.trimEnd('/')
                         else "${host.trimEnd('/')}/voicemate")
                    else
                        "ws://$host:$port/voicemate"
                    startConnect(url)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = host.isNotBlank() && state !is ConnState.Connecting,
            ) { Text("连接") }
            Spacer(Modifier.height(12.dp))
            Text(
                "首次连接会要求输入电脑端托盘显示的配对码（局域网 4 位；公网模式为 8 位强码）；之后自动记住该电脑。",
                fontSize = 12.sp, color = Color(0xFF94A3B8),
            )
        } else {
            OutlinedTextField(
                value = relayHost, onValueChange = { relayHost = it },
                label = { Text("中继服务器地址") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = code,
                onValueChange = {
                    if (it.length <= 4) {
                        code = it
                        // 满 4 位自动连接：验证码 = 配对码，直接作为鉴权码发送
                        if (it.length == 4) {
                            model.prefs.edit().putString("relay_host", relayHost).apply()
                            startConnect("ws://$relayHost/room/$it?role=phone", it)
                        }
                    }
                },
                label = { Text("验证码（= 电脑端配对码，4 位）") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    model.prefs.edit().putString("relay_host", relayHost).apply()
                    startConnect("ws://$relayHost/room/$code?role=phone", code)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = code.isNotBlank() && state !is ConnState.Connecting,
            ) { Text("连接") }
            Spacer(Modifier.height(12.dp))
            Text(
                "验证码模式经中继服务器转发，手机与电脑可以不在同一网络。房间号即配对码，电脑端已用同一码加入房间。",
                fontSize = 12.sp, color = Color(0xFF94A3B8),
            )
        }

        Spacer(Modifier.weight(1f))
        GitHubFooter()
    }

    if (showPin) {
        AlertDialog(
            onDismissRequest = { showPin = false },
            title = { Text("输入配对码") },
            text = {
                Column {
                    Text("在电脑端托盘/连接面板查看配对码（局域网 4 位数字；公网模式为 8 位强码）",
                        fontSize = 12.sp, color = Color(0xFF64748B))
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = {
                            // 允许 4 位数字 PIN 或 8 位字母数字强码
                            val clean = it.filter { c -> c.isLetterOrDigit() }.uppercase().take(16)
                            pin = clean
                            // 满 4 位自动提交（局域网 PIN）；强码需点确认
                            if (clean.length == 4 && !pinAutoSubmitted) {
                                pinAutoSubmitted = true
                                showPin = false
                                model.client.submitPin(clean)
                            } else if (clean.length < 4) {
                                pinAutoSubmitted = false
                            }
                        },
                        singleLine = true, label = { Text("配对码") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showPin = false; model.client.submitPin(pin) }) {
                    Text("配对并连接")
                }
            },
            dismissButton = { TextButton(onClick = { showPin = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun Row2(current: Int, onSelect: (Int) -> Unit) {
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("局域网" to 0, "验证码" to 1).forEach { (label, idx) ->
            val selected = current == idx
            Button(
                onClick = { onSelect(idx) },
                modifier = Modifier.weight(1f),
            ) { Text(label) }
        }
    }
}