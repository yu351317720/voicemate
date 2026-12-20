using System.Net.WebSockets;

namespace VoiceMate.Pc;

/// <summary>
/// 验证码模式：电脑端以 role=pc 加入中继房间（房间号 = 4 位配对码），
/// 手机的 auth/后续帧经中继原样转发进来，交给 DeviceSession 处理。
/// 断线指数退避重连；手机离线时房间循环等待。
/// </summary>
public class RelayClient
{
    private readonly AppConfig _cfg;
    private readonly Action<string> _log;

    public event Action? StateChanged;
    public bool Connected { get; private set; }
    public string RoomCode => _cfg.Pin;

    public RelayClient(AppConfig cfg, Action<string> log)
    {
        _cfg = cfg;
        _log = log;
    }

    public async Task RunLoopAsync(CancellationToken ct)
    {
        var backoff = 1000;
        while (!ct.IsCancellationRequested)
        {
            ClientWebSocket? ws = null;
            try
            {
                ws = new ClientWebSocket();
                var uri = new Uri($"ws://{_cfg.RelayHost}/room/{_cfg.Pin}?role=pc");
                await ws.ConnectAsync(uri, ct);
                Connected = true;
                backoff = 1000;
                _log($"relay connected: room {_cfg.Pin}");
                StateChanged?.Invoke();

                // 把中继 socket 交给会话层：等手机的首帧 auth 并处理后续消息
                var session = new DeviceSession(ws, "relay:" + _cfg.Pin, _cfg, _ =>
                {
                    Connected = false;
                    StateChanged?.Invoke();
                });
                await session.RunAsync();
                Connected = false;
            }
            catch (OperationCanceledException) { break; }
            catch (Exception ex)
            {
                _log($"relay error: {ex.Message}");
            }
            finally
            {
                Connected = false;
                StateChanged?.Invoke();
            }

            try { await Task.Delay(backoff, ct); } catch { break; }
            backoff = Math.Min(backoff * 2, 30000);
        }
    }
}