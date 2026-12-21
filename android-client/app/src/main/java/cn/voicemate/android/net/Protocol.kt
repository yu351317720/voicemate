package cn.voicemate.android.net

import org.json.JSONObject

/** 与 PROTOCOL.md 一一对应的消息构造。 */
object Protocol {
    fun auth(pin: String? = null, token: String? = null): String {
        val o = JSONObject().put("t", "auth")
        if (pin != null) o.put("pin", pin)
        if (token != null) o.put("token", token)
        return o.toString()
    }

    fun text(content: String): String =
        JSONObject().put("t", "text").put("content", content).toString()

    fun key(k: String): String =
        JSONObject().put("t", "key").put("key", k).toString()

    fun combo(mods: List<String>, key: String): String =
        JSONObject().put("t", "combo").put("mods", org.json.JSONArray(mods)).put("key", key).toString()

    fun mouseAbs(fx: Double, fy: Double): String =
        JSONObject().put("t", "mouse_abs").put("fx", fx).put("fy", fy).toString()

    fun mouseRel(dx: Int, dy: Int): String =
        JSONObject().put("t", "mouse_rel").put("dx", dx).put("dy", dy).toString()

    fun click(btn: String, action: String): String =
        JSONObject().put("t", "click").put("btn", btn).put("action", action).toString()

    /** 锁定按键心跳：只续约电脑端防卡键计时，不注入输入。 */
    fun clickHold(btn: String): String =
        JSONObject().put("t", "click_hold").put("btn", btn).toString()

    fun scroll(dy: Int): String =
        JSONObject().put("t", "scroll").put("dy", dy).toString()

    fun ping(): String = JSONObject().put("t", "ping").toString()

    fun clear(): String = JSONObject().put("t", "clear").toString()

    fun listWindows(): String = JSONObject().put("t", "list_windows").toString()

    fun activateWin(hwnd: Long): String =
        JSONObject().put("t", "activate_win").put("hwnd", hwnd).toString()

    fun minimizeWin(hwnd: Long): String =
        JSONObject().put("t", "minimize_win").put("hwnd", hwnd).toString()

    fun closeWin(hwnd: Long): String =
        JSONObject().put("t", "close_win").put("hwnd", hwnd).toString()

    fun parse(json: String): JSONObject? = try {
        JSONObject(json)
    } catch (e: Exception) {
        null
    }
}