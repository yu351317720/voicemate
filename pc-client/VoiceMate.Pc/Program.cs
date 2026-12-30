namespace VoiceMate.Pc;

/// <summary>极简日志：文件 + 订阅者（面板/控制台）。</summary>
public static class Log
{
    private static readonly object Gate = new();
    private static readonly string LogFilePath =
        System.IO.Path.Combine(AppConfig.Dir, "voice.log");

    public static event Action<string>? Line;

    public static void Write(string line)
    {
        var text = $"[{DateTime.Now:HH:mm:ss.fff}] {line}";
        lock (Gate)
        {
            try { File.AppendAllText(LogFilePath, text + Environment.NewLine); } catch { }
        }
        Line?.Invoke(text);
    }
}

public class VoiceMateApp : ApplicationContext
{
    public AppConfig Cfg { get; }
    public LanServer Server { get; }

    private TrayController? _tray;
    private bool _headless;

    public RelayClient? Relay { get; }
    private readonly CancellationTokenSource _relayCts = new();

    public VoiceMateApp(bool headless, bool showPanel = false, bool showPublic = false)
    {
        _headless = headless;
        Cfg = AppConfig.Load();
        Server = new LanServer(Cfg);
        if (headless) Log.Line += Console.WriteLine;
        _ = Task.Run(Server.StartAsync);
        if (Cfg.RelayEnabled)
        {
            Relay = new RelayClient(Cfg, Log.Write);
            _ = Task.Run(() => Relay.RunLoopAsync(_relayCts.Token));
        }
        if (!headless)
        {
            _tray = new TrayController(this);
            if (showPanel) _tray.ShowPanelNow();
            if (showPublic) _tray.ShowPublicForm();
        }
    }

    /// <summary>--server-only：无托盘运行（调试/CI 用），Ctrl+C 退出。</summary>
    public async Task RunHeadlessAsync()
    {
        Console.WriteLine($"VoiceMate headless · ws://0.0.0.0:{Cfg.Port}/voicemate · PIN {Cfg.Pin}");
        var exit = new ManualResetEventSlim();
        Console.CancelKeyPress += (_, e) => { e.Cancel = true; exit.Set(); };
        await Task.Run(() => exit.Wait());
        Environment.Exit(0);
    }

    public void ExitApp()
    {
        _tray?.Dispose();
        Server.Stop();
        ExitThread();
    }
}

internal static class Program
{
    [STAThread]
    private static void Main(string[] args)
    {
        var qrMode = args.Contains("--qr", StringComparer.OrdinalIgnoreCase);
        if (qrMode)
        {
            Console.WriteLine("dbg: qr mode");
            var cfg = AppConfig.Load();
            Console.WriteLine("dbg: cfg loaded pin=" + cfg.Pin);
            var path = args.FirstOrDefault(a => a.StartsWith("--qr=", StringComparison.OrdinalIgnoreCase))?.Substring(5)
                       ?? System.IO.Path.Combine(AppConfig.Dir, "qr.png");
            Console.WriteLine("dbg: path=" + path);
            QrForm.WriteFile(path, cfg);
            Console.WriteLine("dbg: qr written");
            return;
        }

        var headless = args.Contains("--server-only", StringComparer.OrdinalIgnoreCase);
        var showPanel = args.Contains("--panel", StringComparer.OrdinalIgnoreCase);
        var showPublic = args.Contains("--public", StringComparer.OrdinalIgnoreCase);
        var app = new VoiceMateApp(headless, showPanel, showPublic);
        if (headless) app.RunHeadlessAsync().GetAwaiter().GetResult();
        else Application.Run(app);
    }
}