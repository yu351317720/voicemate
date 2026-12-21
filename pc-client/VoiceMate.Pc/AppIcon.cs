namespace VoiceMate.Pc;

/// <summary>内嵌 app.ico（托盘/连接面板窗体共用），加载失败退回系统默认图标。</summary>
internal static class AppIcon
{
    private static Icon? _cached;

    public static Icon Load()
    {
        if (_cached != null) return _cached;
        try
        {
            using var s = typeof(AppIcon).Assembly.GetManifestResourceStream("VoiceMate.Pc.app.ico");
            if (s != null) return _cached = new Icon(s);
        }
        catch { }
        return _cached = SystemIcons.Application;
    }
}
