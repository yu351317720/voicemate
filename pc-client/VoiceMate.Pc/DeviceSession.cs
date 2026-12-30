using System.Net.WebSockets;
using System.Text;
using System.Text.Json;

namespace VoiceMate.Pc;

/// <summary>
/// 一条已连接设备的会话：鉴权 → 消息分发（文字/按键/鼠标）→ 光标位置回推。
/// LAN 与中继模式共用：谁把 WebSocket 递进来，谁就负责创建会话。
/// </summary>
public class DeviceSession
{
    private readonly WebSocket _ws;
    private readonly AppConfig _cfg;
    private readonly Action<DeviceSession> _onClosed;
    private readonly CancellationTokenSource _cts = new();

    public string Remote { get; }
    public bool Authenticated { get; private set; }
    public string? DeviceName { get; private set; }

    private string _injectMode = "type";
    private volatile bool _closed;

    public DeviceSession(WebSocket ws, string remote, AppConfig cfg, Action<DeviceSession> onClosed)
    {
        _ws = ws;
        Remote = remote;
        _cfg = cfg;
        _onClosed = onClosed;
    }

    public async Task RunAsync()
    {
        try
        {
            // 1) 等待鉴权帧（跳过中继控制帧如 relay_joined；120s 总超时）
            using var authTimeout = new CancellationTokenSource(TimeSpan.FromSeconds(120));
            string? first = null;
            while (true)
            {
                var frame = await ReceiveAsync(authTimeout.Token).ConfigureAwait(false);
                if (frame == null) break;
                if (GetTopT(frame) == "auth") { first = frame; break; }
            }
            if (first == null || !TryAuthenticate(first))
            {
                CloseQuietly();
                return;
            }
            Authenticated = true;
            Log.Write($"device authenticated: {Remote} ({DeviceName})");

            // 2) 光标位置回推循环（约 7Hz，供手机端镜像显示）+ 悬空 down 清理
            var cursorLoop = Task.Run(() => CursorLoopAsync());

            // 3) 主消息循环
            while (!_closed)
            {
                var msg = await ReceiveAsync(_cts.Token).ConfigureAwait(false);
                if (msg == null) break;
                Dispatch(msg);
            }
            await cursorLoop;
        }
        catch (OperationCanceledException) { }
        catch (WebSocketException) { }
        catch (Exception ex)
        {
            Log.Write($"session error [{Remote}]: {ex.Message}");
        }
        finally
        {
            Authenticated = false;
            _cts.Cancel();
            CloseQuietly();
            _onClosed(this);
        }
    }

    private static string? GetTopT(string raw)
    {
        try
        {
            using var doc = JsonDocument.Parse(raw);
            return doc.RootElement.TryGetProperty("t", out var t) ? t.GetString() : null;
        }
        catch { return null; }
    }

    /// <summary>按远端 IP 记录鉴权失败次数，防止公网暴露时被暴力猜码。</summary>
    private static readonly Dictionary<string, (int Fails, DateTime First)> AuthFails = new();
    private const int MaxAuthFails = 5;
    private static readonly TimeSpan AuthLockWindow = TimeSpan.FromMinutes(1);
    private static readonly TimeSpan AuthLockDuration = TimeSpan.FromSeconds(60);

    private bool TryAuthenticate(string raw)
    {
        // 公网暴露时同一 IP 连续失败过多 → 临时锁定
        lock (AuthFails)
        {
            if (AuthFails.TryGetValue(Remote, out var rec))
            {
                var waited = DateTime.UtcNow - rec.First;
                if (rec.Fails >= MaxAuthFails && waited < AuthLockWindow + AuthLockDuration)
                {
                    var left = (int)(AuthLockWindow + AuthLockDuration - waited).TotalSeconds;
                    SendJson(new { t = "auth_fail", reason = "too_many_attempts", retryAfter = left });
                    return false;
                }
                if (waited >= AuthLockWindow) AuthFails.Remove(Remote); // 窗口过期，重新计数
            }
        }

        JsonDocument doc;
        try { doc = JsonDocument.Parse(raw); }
        catch { SendJson(new { t = "auth_fail", reason = "bad_json" }); return false; }

        using (doc)
        {
            var root = doc.RootElement;
            if (root.TryGetProperty("t", out var tEl) && tEl.GetString() == "auth")
            {
                if (root.TryGetProperty("token", out var tokenEl) &&
                    _cfg.Tokens.Contains(tokenEl.GetString() ?? ""))
                {
                    ClearAuthFails();
                    DeviceName = "paired-device";
                    SendJson(new { t = "auth_ok", token = tokenEl.GetString(), pcName = Environment.MachineName });
                    return true;
                }
                var given = root.TryGetProperty("pin", out var pinEl) ? pinEl.GetString() ?? "" : "";
                // 接受 4 位 PIN；公网模式下同时接受 8 位强码
                var ok = given == _cfg.Pin ||
                         (_cfg.PublicMode && !string.IsNullOrEmpty(_cfg.StrongPin) && given == _cfg.StrongPin);
                if (ok)
                {
                    ClearAuthFails();
                    var newToken = _cfg.IssueToken();
                    DeviceName = "new-pairing";
                    SendJson(new { t = "auth_ok", token = newToken, pcName = Environment.MachineName });
                    return true;
                }
                RecordAuthFail();
                SendJson(new { t = "auth_fail", reason = root.TryGetProperty("token", out _) ? "unknown_token" : "pin_mismatch" });
                return false;
            }
            SendJson(new { t = "auth_fail", reason = "expected_auth_first" });
            return false;
        }
    }

    private void RecordAuthFail()
    {
        lock (AuthFails)
        {
            var now = DateTime.UtcNow;
            if (AuthFails.TryGetValue(Remote, out var rec) && now - rec.First < AuthLockWindow)
                AuthFails[Remote] = (rec.Fails + 1, rec.First);
            else
                AuthFails[Remote] = (1, now);
        }
    }

    private void ClearAuthFails()
    {
        lock (AuthFails) AuthFails.Remove(Remote);
    }

    private void Dispatch(string raw)
    {
        try
        {
            using var doc = JsonDocument.Parse(raw);
            var root = doc.RootElement;
            if (!root.TryGetProperty("t", out var tEl)) return;

            switch (tEl.GetString())
            {
                case "text":
                {
                    var content = root.TryGetProperty("content", out var c) ? c.GetString() : null;
                    if (string.IsNullOrEmpty(content)) return;
                    if (_injectMode == "clipboard") InputInjector.PasteText(content);
                    else InputInjector.TypeText(content);
                    break;
                }
                case "key":
                {
                    var key = root.TryGetProperty("key", out var k) ? k.GetString() : null;
                    if (key != null) { Log.Write($"key {key}"); InputInjector.PressKey(key, null); }
                    break;
                }
                case "combo":
                {
                    var key = root.TryGetProperty("key", out var k) ? k.GetString() : null;
                    var mods = new List<string>();
                    if (root.TryGetProperty("mods", out var m) && m.ValueKind == JsonValueKind.Array)
                        foreach (var el in m.EnumerateArray())
                            if (el.GetString() is string s) mods.Add(s);
                    if (key != null) InputInjector.PressKey(key, mods);
                    break;
                }
                case "mouse_abs":
                {
                    var fx = GetDouble(root, "fx", 0.5);
                    var fy = GetDouble(root, "fy", 0.5);
                    var (w, h) = InputInjector.ScreenSize();
                    InputInjector.MoveAbsolute((int)(fx * w), (int)(fy * h));
                    break;
                }
                case "mouse_rel":
                {
                    var dx = (int)GetDouble(root, "dx", 0);
                    var dy = (int)GetDouble(root, "dy", 0);
                    InputInjector.MoveRelative(dx, dy);
                    InputInjector.RefreshPendingDowns(); // 锁定键/拖拽期间仍有移动 = down 是有意的
                    break;
                }
                case "click":
                {
                    var btn = root.TryGetProperty("btn", out var b) ? b.GetString() : "left";
                    var action = root.TryGetProperty("action", out var a) ? a.GetString() : "down";
                    Log.Write($"click {btn ?? "left"} {action ?? "down"}");
                    InputInjector.Click(btn ?? "left", action ?? "down");
                    break;
                }
                case "click_hold":
                {
                    // 锁定按键心跳：只刷新防卡键计时，不注入任何输入
                    var btn = root.TryGetProperty("btn", out var h) ? h.GetString() : "left";
                    InputInjector.TouchPendingDown(btn ?? "left");
                    break;
                }
                case "scroll":
                {
                    var dy = (int)GetDouble(root, "dy", -120);
                    InputInjector.Scroll(dy);
                    InputInjector.RefreshPendingDowns(); // 中键锁定滚动时同样视为活跃
                    break;
                }
                case "inject_mode":
                {
                    _injectMode = root.TryGetProperty("mode", out var m) ? m.GetString() ?? "type" : "type";
                    Log.Write($"inject mode -> {_injectMode}");
                    break;
                }
                case "activate":
                {
                    var exe = root.TryGetProperty("exe", out var e) ? e.GetString() : null;
                    if (!string.IsNullOrEmpty(InputInjector.ActivateApp(exe!)))
                        SendJson(new { t = "activated", exe });
                    else
                        SendJson(new { t = "activate_fail", exe });
                    break;
                }
                case "clear":
                    InputInjector.ClearFocusedInput();
                    break;
                case "list_windows":
                {
                    var list = WindowsManager.List();
                    Log.Write($"list_windows -> {list.Count}: " +
                              string.Join(" | ", list.Take(4).Select(w => w.Title)));
                    SendJson(new
                    {
                        t = "windows",
                        fg = WindowsManager.ForegroundHwnd(),
                        items = list.Select(w => new { hwnd = w.Hwnd, title = w.Title, proc = w.Process }),
                    });
                    break;
                }
                case "minimize_win":
                {
                    var hwnd = GetDouble(root, "hwnd", 0);
                    var ok = WindowsManager.Minimize((long)hwnd);
                    Log.Write($"minimize_win hwnd={hwnd} ok={ok}");
                    SendJson(new { t = ok ? "minimized" : "activate_fail", hwnd });
                    break;
                }
                case "close_win":
                {
                    // 礼貌关闭：PostMessage WM_CLOSE；有未保存内容的应用会自己弹保存提示
                    var hwnd = GetDouble(root, "hwnd", 0);
                    var ok = hwnd != 0 && WindowsManager.Close((long)hwnd);
                    Log.Write($"close_win hwnd={hwnd} ok={ok}");
                    SendJson(new { t = ok ? "closed" : "close_fail", hwnd });
                    break;
                }
                case "activate_win":
                {
                    var hwnd = GetDouble(root, "hwnd", 0);
                    var ok = hwnd != 0 && WindowsManager.Activate((long)hwnd);
                    Log.Write($"activate_win hwnd={hwnd} ok={ok}");
                    SendJson(new { t = ok ? "activated" : "activate_fail", hwnd });
                    break;
                }
                case "ping":
                    SendJson(new { t = "pong" });
                    break;
            }
        }
        catch (Exception ex)
        {
            Log.Write($"dispatch error: {ex.Message}");
        }
    }

    private static double GetDouble(JsonElement root, string name, double fallback)
    {
        if (root.TryGetProperty(name, out var el) &&
            el.ValueKind == JsonValueKind.Number && el.TryGetDouble(out var v)) return v;
        return fallback;
    }

    private async Task CursorLoopAsync()
    {
        while (!_closed && Authenticated && !_cts.IsCancellationRequested)
        {
            try
            {
                InputInjector.FlushStaleDowns();
                var (x, y) = InputInjector.GetCursor();
                var (w, h) = InputInjector.ScreenSize();
                SendJson(new { t = "cursor", x, y, screenW = w, screenH = h });
                await Task.Delay(140, _cts.Token).ConfigureAwait(false);
            }
            catch (OperationCanceledException) { break; }
            catch { break; }
        }
    }

    private async Task<string?> ReceiveAsync(CancellationToken ct)
    {
        var buffer = new byte[16 * 1024];
        var sb = new StringBuilder();
        while (true)
        {
            WebSocketReceiveResult result;
            try
            {
                result = await _ws.ReceiveAsync(buffer, ct).ConfigureAwait(false);
            }
            catch (OperationCanceledException) { return null; }
            catch (WebSocketException) { return null; }

            if (result.MessageType == WebSocketMessageType.Close) return null;
            sb.Append(Encoding.UTF8.GetString(buffer, 0, result.Count));
            if (result.EndOfMessage) return sb.ToString();
            if (sb.Length > 256 * 1024) return null; // 单帧上限保护
        }
    }

    private void SendJson(object obj)
    {
        if (_closed || _ws.State != WebSocketState.Open) return;
        try
        {
            var bytes = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(obj));
            var sendTask = _ws.SendAsync(bytes, WebSocketMessageType.Text, true, _cts.Token);
            // 心跳循环里 fire-and-forget 可接受；失败由下次循环暴露
            if (!sendTask.IsCompleted) sendTask.ContinueWith(t => { }, TaskScheduler.Default);
            else sendTask.GetAwaiter().GetResult();
        }
        catch { /* 连接已断 */ }
    }

    /// <summary>服务停止时由 LanServer 调用。</summary>
    public void CloseForShutdown() => CloseQuietly();

    private void CloseQuietly()
    {
        if (_closed) return;
        _closed = true;
        try
        {
            if (_ws.State == WebSocketState.Open)
                _ws.CloseAsync(WebSocketCloseStatus.NormalClosure, "bye", CancellationToken.None)
                   .GetAwaiter().GetResult();
        }
        catch { }
        _ws.Dispose();
    }
}