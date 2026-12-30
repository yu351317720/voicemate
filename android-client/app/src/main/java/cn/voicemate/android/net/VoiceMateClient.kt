package cn.voicemate.android.net

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/** 电脑端活动窗口列表项。 */
data class WinItem(val hwnd: Long, val title: String, val proc: String)

/** 连接方式：局域网直连 / 中继 / 公网（内网穿透，如 cpolar）。 */
enum class ConnVia { Lan, Relay, Public }

sealed class ConnState {
    data object Disconnected : ConnState()
    data class Connecting(val url: String) : ConnState()
    data class Connected(val pcName: String, val via: ConnVia) : ConnState()
    /** reason == "need_pin" 表示没有可用令牌，UI 应弹出配对码输入。 */
    data class Failed(val reason: String) : ConnState()
}

/** 依据连接 URL 判定方式：/room/ = 中继；wss:// 或非 IP 域名 = 公网；其余（IP 直连）= 局域网。 */
fun connVia(url: String): ConnVia {
    if (url.contains("/room/")) return ConnVia.Relay
    if (url.startsWith("wss://", ignoreCase = true)) return ConnVia.Public
    val host = url.substringAfter("://").substringBefore(":").substringBefore("/")
    val isIp = host.isNotEmpty() && host.all { it.isDigit() || it == '.' }
    return if (isIp) ConnVia.Lan else ConnVia.Public
}

/**
 * 与电脑端（LAN 或中继）的唯一通道：WebSocket + 协议消息。
 * 令牌按地址持久化，配对过一次后免 PIN 直连。
 */
class VoiceMateClient(private val context: Context) {

    private val http = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private var socket: WebSocket? = null

    /** need_pin 状态下保持的连接：等待用户在原连接上补交配对码，避免重连竞态。 */
    private var pendingSocket: WebSocket? = null

    val state = MutableStateFlow<ConnState>(ConnState.Disconnected)

    /** 电脑端回推的真实光标：[x, y, screenW, screenH]，供镜像显示。 */
    val cursor = MutableStateFlow<IntArray?>(null)

    /** 电脑端活动窗口列表（程序控制页窗口卡片展示与点选切换）。 */
    val windows = MutableStateFlow<List<WinItem>>(emptyList())

    /** 电脑端当前前台窗口 hwnd：点选高亮 + "再按一次=最小化"判定。 */
    val foregroundHwnd = MutableStateFlow(0L)

    /** 锁定（点亮）中的鼠标键："left"/"middle"/"right"，null = 无。切换标签页不丢失。 */
    val heldButton = MutableStateFlow<String?>(null)
    private var holdJob: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastUrl: String = ""
    private var reconnectGen = 0
    private var reconnectAttempts = 0
    private var intentional = false

    private fun prefs() = context.getSharedPreferences("voicemate", Context.MODE_PRIVATE)

    private fun tokenFor(url: String) = prefs().getString("token_$url", null)

    private fun saveToken(url: String, token: String) {
        prefs().edit().putString("token_$url", token).apply()
    }

    private fun d(msg: String) = android.util.Log.d("VoiceMate", msg)

    fun connect(url: String, pin: String?) {
        lastUrl = url
        reconnectGen++
        reconnectAttempts = 0
        intentional = false
        socket?.close(1000, null)
        d("connect $url pin=${pin != null}")
        state.value = ConnState.Connecting(url)
        val request = Request.Builder().url(url).build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                d("onOpen")
                val auth = when {
                    pin != null -> Protocol.auth(pin = pin)
                    tokenFor(url) != null -> Protocol.auth(token = tokenFor(url))
                    else -> null
                }
                if (auth == null) {
                    // 保持连接：等用户补交配对码后在原连接上鉴权
                    pendingSocket = webSocket
                    state.value = ConnState.Failed("need_pin")
                    return
                }
                webSocket.send(auth)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val obj = Protocol.parse(text) ?: return
                d("onMessage t=${obj.optString("t")}")
                when (obj.optString("t")) {
                    "auth_ok" -> {
                        pendingSocket = null
                        obj.optString("token").takeIf { it.isNotEmpty() }?.let { saveToken(url, it) }
                        state.value = ConnState.Connected(
                            pcName = obj.optString("pcName"),
                            via = connVia(url),
                        )
                    }
                    "auth_fail" -> {
                        val reason = obj.optString("reason")
                        if (reason == "unknown_token") {
                            // 令牌失效：清掉旧令牌，回落到配对码弹窗重新配对
                            prefs().edit().remove("token_$url").apply()
                            pendingSocket = webSocket
                            state.value = ConnState.Failed("need_pin")
                        } else {
                            pendingSocket = webSocket // 配对码错误可原连接重试
                            state.value = ConnState.Failed(reason)
                        }
                    }
                    "cursor" -> cursor.value = intArrayOf(
                        obj.optInt("x"), obj.optInt("y"),
                        obj.optInt("screenW"), obj.optInt("screenH"),
                    )
                    "windows" -> {
                        val arr = obj.optJSONArray("items") ?: org.json.JSONArray()
                        val list = ArrayList<WinItem>(arr.length())
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            list.add(WinItem(o.optLong("hwnd"), o.optString("title"), o.optString("proc")))
                        }
                        windows.value = list
                        foregroundHwnd.value = obj.optLong("fg", 0)
                    }
                    "pong" -> Unit
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                d("onFailure: $t")
                pendingSocket = null
                clearHeld()
                state.value = ConnState.Failed(t.message ?: "连接失败")
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                d("onClosed code=$code reason=$reason")
                pendingSocket = null
                clearHeld()
                state.value = ConnState.Disconnected
                scheduleReconnect()
            }
        })
    }

    fun send(json: String) {
        socket?.send(json)
    }

    /** 在 need_pin 保持的连接上补交配对码。 */
    fun submitPin(pin: String) {
        val ws = pendingSocket
        d("submitPin pending=${ws != null}")
        if (ws == null) return
        pendingSocket = null
        ws.send(Protocol.auth(pin = pin))
    }

    fun sendText(content: String) = send(Protocol.text(content))

    /** 一键清空电脑端当前输入框（Ctrl+A + Backspace）。 */
    fun clearInput() = send(Protocol.clear())

    /** 请求电脑端回推活动窗口列表。 */
    fun listWindows() = send(Protocol.listWindows())

    /** 切换前台到指定窗口并聚焦其输入框。 */
    fun activateWin(hwnd: Long) = send(Protocol.activateWin(hwnd))

    /** 最小化指定窗口（程序控制页再按一次当前窗口）。 */
    fun minimizeWin(hwnd: Long) = send(Protocol.minimizeWin(hwnd))

    /** 关闭指定窗口（卡片左滑露出红色关闭标记后点击；电脑端 WM_CLOSE 礼貌关闭）。 */
    fun closeWin(hwnd: Long) = send(Protocol.closeWin(hwnd))

    /** 功能键（发送键空输入 = 回车）。 */
    fun sendKey(k: String) = send(Protocol.key(k))

    fun sendMouseAbs(fx: Float, fy: Float) = send(Protocol.mouseAbs(fx.toDouble(), fy.toDouble()))

    fun click(btn: String) {
        send(Protocol.click(btn, "down"))
        send(Protocol.click(btn, "up"))
    }

    /** 单独按下/抬起鼠标键（触控板长按拖拽：down … up 之间移动光标）。 */
    fun clickAction(btn: String, action: String) = send(Protocol.click(btn, action))

    /**
     * 三键锁定：点一下 = 按下并点亮（每 2s 发 click_hold 心跳，防电脑端 5s 防卡键误释放）；
     * 再点同一键 = 抬起熄灭；点亮期间触控板滑动 = 拖拽(左)/滚动(中)/框选(右)。
     */
    fun toggleLatch(btn: String) {
        val cur = heldButton.value
        when {
            cur == btn -> { // 再点 = 松开
                clickAction(btn, "up")
                holdJob?.cancel()
                heldButton.value = null
            }
            else -> { // 新锁定（可能之前锁了别的键：先松开旧键）
                if (cur != null) clickAction(cur, "up")
                clickAction(btn, "down")
                heldButton.value = btn
                startHoldHeartbeat(btn)
            }
        }
    }

    private fun startHoldHeartbeat(btn: String) {
        holdJob?.cancel()
        holdJob = scope.launch {
            while (heldButton.value == btn) {
                delay(2000)
                if (heldButton.value != btn) break
                send(Protocol.clickHold(btn))
            }
        }
    }

    /** 断开/断线时熄灭锁定态（电脑端会在会话心跳里自动补 up）。 */
    private fun clearHeld() {
        holdJob?.cancel()
        holdJob = null
        heldButton.value = null
    }

    /** 滚轮：正值向上。 */
    fun scroll(dy: Int) = send(Protocol.scroll(dy))

    /** 相对位移（触控板相对移动模型）。 */
    fun sendMouseRel(dx: Int, dy: Int) = send(Protocol.mouseRel(dx, dy))

    /** 断线/失败后按指数退避自动重连（1s→2s→4s→…→30s 封顶），与 PROTOCOL §2.3 一致。 */
    private fun scheduleReconnect() {
        if (intentional || lastUrl.isEmpty()) return
        val gen = ++reconnectGen
        val delayMs = (1000L shl minOf(reconnectAttempts, 5)).coerceAtMost(30_000L)
        reconnectAttempts++
        d("reconnect in ${delayMs}ms (#$reconnectAttempts)")
        scope.launch {
            delay(delayMs)
            if (gen != reconnectGen) return@launch   // 被更新的 connect/disconnect 取代
            if (state.value is ConnState.Connected) return@launch
            state.value = ConnState.Connecting(lastUrl)
            connect(lastUrl, null)
        }
    }

    fun disconnect() {
        intentional = true
        socket?.close(1000, null)
        socket = null
        clearHeld()
        state.value = ConnState.Disconnected
    }
}