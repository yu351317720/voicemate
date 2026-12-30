using System.Drawing;
using System.Drawing.Imaging;
using System.Net;
using System.Net.Sockets;
using ZXing;
using ZXing.Common;

namespace VoiceMate.Pc;

/// <summary>局域网地址探测（托盘 / 面板 / 二维码共用）。</summary>
public static class NetInfo
{
    private static readonly string[] VirtualAliases =
        ["vmware", "virtual", "vethernet", "hyper-v", "loopback", "pseudo", "isatap", "teredo", "tap"];

    /// <summary>局域网地址：优先物理网卡。DNS 解析会把 VMware/Hyper-V 虚拟网卡排在前面，
    /// 手机在 Wi-Fi 上连不上虚拟网段，必须跳过。</summary>
    public static string LanIp()
    {
        try
        {
            foreach (var ni in System.Net.NetworkInformation.NetworkInterface.GetAllNetworkInterfaces())
            {
                if (ni.OperationalStatus != System.Net.NetworkInformation.OperationalStatus.Up) continue;
                var alias = ni.Name.ToLowerInvariant();
                if (VirtualAliases.Any(v => alias.Contains(v))) continue;
                foreach (var ua in ni.GetIPProperties().UnicastAddresses)
                    if (ua.Address.AddressFamily == AddressFamily.InterNetwork
                        && !ua.Address.ToString().StartsWith("169.254"))
                        return ua.Address.ToString();
            }
            foreach (var a in Dns.GetHostAddresses(Dns.GetHostName()))
                if (a.AddressFamily == AddressFamily.InterNetwork && !a.ToString().StartsWith("169.254"))
                    return a.ToString();
        }
        catch { }
        return "127.0.0.1";
    }

    /// <summary>二维码内容：voicemate://host:port/voicemate?pin=xxxx（扫后自动填地址+配对码）。</summary>
    public static string BuildQrContent(AppConfig cfg)
        => $"voicemate://{LanIp()}:{cfg.Port}/voicemate?pin={cfg.Pin}";

    /// <summary>
    /// 公网二维码内容：voicemate://wss://公网域名/voicemate?pin=强码
    /// （cpolar 这类内网穿透的公网侧是 HTTPS，故用 wss://；电脑端本地仍是明文 HTTP，无需 TLS）。
    /// </summary>
    public static string BuildPublicQrContent(AppConfig cfg)
    {
        var url = (cfg.PublicUrl ?? "").Trim().TrimEnd('/');
        if (url.Length == 0) return BuildQrContent(cfg);
        string hostPart;
        if (url.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
            hostPart = "wss://" + url["https://".Length..];
        else if (url.StartsWith("http://", StringComparison.OrdinalIgnoreCase))
            hostPart = "ws://" + url["http://".Length..];
        else if (url.StartsWith("ws://", StringComparison.OrdinalIgnoreCase) ||
                 url.StartsWith("wss://", StringComparison.OrdinalIgnoreCase))
            hostPart = url;
        else
            hostPart = "wss://" + url;
        // 公网模式下确保强码已生成（老配置文件可能没有）
        if (cfg.PublicMode) cfg.EnsureStrongPin();
        return $"voicemate://{hostPart}/voicemate?pin={cfg.PublicCode}";
    }
}

/// <summary>扫码连接二维码窗口。</summary>
public class QrForm : Form
{
    public QrForm(string content)
    {
        Text = "VoiceMate · 扫码连接";
        FormBorderStyle = FormBorderStyle.FixedSingle;
        MaximizeBox = false;
        MinimizeBox = false;
        ShowInTaskbar = false;
        StartPosition = FormStartPosition.CenterScreen;

        var bmp = RenderQr(content, 360);
        var pic = new PictureBox
        {
            Image = bmp,
            SizeMode = PictureBoxSizeMode.AutoSize,
            Location = new Point(24, 24),
        };
        var label = new Label
        {
            AutoSize = true,
            Location = new Point(24, pic.Height + 40),
            Text = content + "\n用手机端语音伴侣扫一下：自动填入地址与配对码",
            Font = new Font("Segoe UI", 9F),
            ForeColor = Color.FromArgb(100, 116, 139),
        };
        ClientSize = new Size(pic.Width + 48, pic.Height + 120);
        Controls.Add(pic);
        Controls.Add(label);
    }

    /// <summary>--qr 模式：把二维码写到文件（验证用）。</summary>
    public static void WriteFile(string path, AppConfig cfg)
    {
        RenderQr(NetInfo.BuildQrContent(cfg), 480).Save(path, ImageFormat.Png);
    }

    /// <summary>ZXing PixelData 编码 + LockBits 拷贝成 Bitmap（含 2 模块静区）。</summary>
    public static Bitmap RenderQr(string content, int size)
    {
        var writer = new BarcodeWriterPixelData
        {
            Format = BarcodeFormat.QR_CODE,
            Options = new EncodingOptions { Width = size, Height = size, Margin = 2 },
        };
        var pd = writer.Write(content);
        var bmp = new Bitmap(pd.Width, pd.Height, System.Drawing.Imaging.PixelFormat.Format32bppArgb);
        var rect = new Rectangle(0, 0, pd.Width, pd.Height);
        var bits = bmp.LockBits(rect, System.Drawing.Imaging.ImageLockMode.WriteOnly,
            System.Drawing.Imaging.PixelFormat.Format32bppArgb);
        System.Runtime.InteropServices.Marshal.Copy(pd.Pixels, 0, bits.Scan0, pd.Pixels.Length);
        bmp.UnlockBits(bits);
        return bmp;
    }
}