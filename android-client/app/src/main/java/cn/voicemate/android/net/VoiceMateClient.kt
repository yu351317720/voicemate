package cn.voicemate.android.net

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

sealed class ConnState {
    data object Disconnected : ConnState()
    data class Connecting(val url: String) : ConnState()
    data class Connected(val pcName: String, val viaRelay: Boolean) : ConnState()
    /** reason == "need_pin" 表示没有可用令牌，UI 应弹出配对码输入。 */
    data class Failed(val reason: String) : ConnState()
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

    private fun prefs() = context.getSharedPreferences("voicemate", Context.MODE_PRIVATE)

    private fun tokenFor(url: String) = prefs().getString("token_$url", null)

    private fun saveToken(url: String, token: String) {
        prefs().edit().putString("token_$url", token).apply()
    }

    private fun d(msg: String) = android.util.Log.d("VoiceMate", msg)

    fun connect(url: String, pin: String?) {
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
                            viaRelay = url.contains("/room/"),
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
                    "pong" -> Unit
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                d("onFailure: $t")
                pendingSocket = null
                state.value = ConnState.Failed(t.message ?: "连接失败")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                d("onClosed code=$code reason=$reason")
                pendingSocket = null
                state.value = ConnState.Disconnected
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

    fun sendMouseAbs(fx: Float, fy: Float) = send(Protocol.mouseAbs(fx.toDouble(), fy.toDouble()))

    fun click(btn: String) {
        send(Protocol.click(btn, "down"))
        send(Protocol.click(btn, "up"))
    }

    fun disconnect() {
        socket?.close(1000, null)
        socket = null
        state.value = ConnState.Disconnected
    }
}