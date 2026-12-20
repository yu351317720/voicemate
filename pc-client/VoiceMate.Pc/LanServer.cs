using System.Net;
using System.Net.WebSockets;

namespace VoiceMate.Pc;

/// <summary>
/// 局域网 WebSocket 服务：监听 0.0.0.0:&lt;port&gt;，路径 /voicemate。
/// 每个 WebSocket 连接包装为一个 DeviceSession。
/// </summary>
public class LanServer
{
    private readonly AppConfig _cfg;
    private readonly List<DeviceSession> _sessions = new();
    private readonly object _gate = new();
    private HttpListener? _listener;

    public string ListenUrl { get; private set; } = "";
    public event Action? StateChanged;

    public LanServer(AppConfig cfg)
    {
        _cfg = cfg;
    }

    public int ConnectedCount
    {
        get { lock (_gate) return _sessions.Count(s => s.Authenticated); }
    }

    public IReadOnlyList<DeviceSession> Sessions
    {
        get { lock (_gate) return _sessions.ToList(); }
    }

    public async Task StartAsync()
    {
        try
        {
            // 依次尝试：管理员前缀（+，局域网可达）→ 回环前缀（非管理员开发机兜底）
            var candidates = new List<string[]>
            {
                new[] { $"http://+:{_cfg.Port}/" },
                new[] { $"http://localhost:{_cfg.Port}/", $"http://127.0.0.1:{_cfg.Port}/" },
            };
            foreach (var group in candidates)
            {
                var l = new HttpListener();
                try
                {
                    foreach (var p in group) l.Prefixes.Add(p);
                    l.Start();
                    _listener = l;
                    ListenUrl = string.Join(" + ", group);
                    Log.Write($"LAN server listening on {ListenUrl}");
                    StateChanged?.Invoke();
                    await AcceptLoopAsync();
                    return;
                }
                catch (Exception ex)
                {
                    Log.Write($"bind failed [{string.Join(",", group)}]: {ex.GetType().Name}: {ex.Message}");
                    try { l.Close(); } catch { /* ignore */ }
                }
            }
            Log.Write($"ERROR: no prefix could bind port {_cfg.Port}");
        }
        catch (Exception ex)
        {
            Log.Write($"StartAsync fatal: {ex.Message}");
        }
    }

    private async Task AcceptLoopAsync()
    {
        var listener = _listener!;
        while (listener.IsListening)
        {
            HttpListenerContext ctx;
            try { ctx = await listener.GetContextAsync(); }
            catch { break; }

            Log.Write($"http req: host={ctx.Request.Url.Host} path={ctx.Request.Url.AbsolutePath} ws={ctx.Request.IsWebSocketRequest}");
            if (!ctx.Request.IsWebSocketRequest)
            {
                ctx.Response.StatusCode = 400;
                ctx.Response.Close();
                continue;
            }

            try
            {
                var wsCtx = await ctx.AcceptWebSocketAsync(null);
                var remote = ctx.Request.RemoteEndPoint?.Address.ToString() ?? "?";
                var session = new DeviceSession(wsCtx.WebSocket, remote, _cfg, OnSessionClosed);
                lock (_gate) _sessions.Add(session);
                StateChanged?.Invoke();
                _ = Task.Run(async () =>
                {
                    await session.RunAsync();
                    lock (_gate) _sessions.Remove(session);
                    StateChanged?.Invoke();
                });
            }
            catch (Exception ex)
            {
                Log.Write($"accept error: {ex.Message}");
                try { ctx.Response.StatusCode = 500; ctx.Response.Close(); } catch { }
            }
        }
    }

    private void OnSessionClosed(DeviceSession session)
    {
        Log.Write($"device disconnected: {session.Remote}");
        StateChanged?.Invoke();
    }

    public void Stop()
    {
        try { _listener?.Stop(); } catch { }
        lock (_gate)
        {
            foreach (var s in _sessions.ToList()) s.CloseForShutdown();
        }
    }
}