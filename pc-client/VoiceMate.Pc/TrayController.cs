using System.Net;
using System.Net.Sockets;

namespace VoiceMate.Pc;

/// <summary>托盘图标 + 右键菜单 + 连接面板窗口。</summary>
public class TrayController : IDisposable
{
    private readonly VoiceMateApp _app;
    private readonly NotifyIcon _icon;
    private readonly ContextMenuStrip _menu;
    private readonly ToolStripMenuItem _statusItem;
    private StatusForm? _form;
    private PublicForm? _publicForm;

    public TrayController(VoiceMateApp app)
    {
        _app = app;

        _menu = new ContextMenuStrip();
        _statusItem = new ToolStripMenuItem { Enabled = false };
        var panelItem = new ToolStripMenuItem("连接面板…", null, (_, __) => ShowForm());
        var publicItem = new ToolStripMenuItem("公网访问（跨网络）…", null, (_, __) => ShowPublicForm());
        var regenItem = new ToolStripMenuItem("重新生成配对码", null, (_, __) => RegeneratePin());
        var copyItem = new ToolStripMenuItem("复制局域网地址", null, (_, __) => CopyAddress());
        var exitItem = new ToolStripMenuItem("退出", null, (_, __) => _app.ExitApp());
        _menu.Items.Add(_statusItem);
        _menu.Items.Add(new ToolStripSeparator());
        _menu.Items.Add(panelItem);
        _menu.Items.Add(publicItem);
        _menu.Items.Add(regenItem);
        _menu.Items.Add(copyItem);
        _menu.Items.Add(new ToolStripSeparator());
        _menu.Items.Add(exitItem);

        _icon = new NotifyIcon
        {
            Icon = AppIcon.Load(),
            Text = "VoiceMate",
            Visible = true,
            ContextMenuStrip = _menu,
        };
        _icon.DoubleClick += (_, __) => ShowForm();

        app.Server.StateChanged += Refresh;
        Refresh();

        _icon.ShowBalloonTip(6000, "VoiceMate 已启动",
            $"{Address()}\n配对码 {_app.Cfg.Pin}", ToolTipIcon.Info);
    }

    private string Address()
    {
        return $"ws://{NetInfo.LanIp()}:{_app.Cfg.Port}/voicemate";
    }

    private void Refresh()
    {
        var text = $"PIN {_app.Cfg.Pin} · {_app.Server.ConnectedCount} 台设备";
        _statusItem.Text = text;
        _icon.Text = "VoiceMate · " + text;
        if (_form != null && !_form.IsDisposed) _form.RefreshInfo();
    }

    private void RegeneratePin()
    {
        _app.Cfg.Pin = Random.Shared.Next(1000, 10000).ToString("D4");
        _app.Cfg.Save();
        Refresh();
        _icon.ShowBalloonTip(4000, "VoiceMate", "新配对码：" + _app.Cfg.Pin, ToolTipIcon.Info);
    }

    private void CopyAddress()
    {
        try { Clipboard.SetText(Address()); } catch { }
        _icon.ShowBalloonTip(2500, "VoiceMate", "已复制：" + Address(), ToolTipIcon.Info);
    }

    /// <summary>--panel：启动时立即显示连接面板（验证/调试用）。</summary>
    public void ShowPanelNow() => ShowForm();

    /// <summary>公网访问设置窗口（跨网络直连 + 公网二维码）。</summary>
    public void ShowPublicForm()
    {
        if (_publicForm == null || _publicForm.IsDisposed)
        {
            _publicForm = new PublicForm(_app.Cfg);
            _publicForm.FormClosed += (_, __) => _publicForm = null;
        }
        _publicForm.Show();
        _publicForm.Activate();
    }

    private void ShowForm()
    {
        if (_form == null || _form.IsDisposed)
        {
            _form = new StatusForm(_app);
            _form.FormClosed += (_, __) => _form = null;
        }
        _form.Show();
        _form.Activate();
    }

    public void Dispose()
    {
        _app.Server.StateChanged -= Refresh;
        _icon.Visible = false;
        _icon.Dispose();
        _form?.Dispose();
        _publicForm?.Dispose();
    }
}

/// <summary>
/// 连接面板：监听地址、配对码、已连设备、实时日志，
/// 以及并排的两张二维码 —— ① 局域网地址，② 公网地址（可在输入框里改，改完自动重绘）。
/// </summary>
public class StatusForm : Form
{
    private const int QrBox = 176;          // 二维码显示尺寸
    private const int QrRender = 352;       // 编码分辨率（2x，缩放后更清晰）
    private const int CardWidth = 350;
    private const int Card2X = 378;         // 第二张卡片的横坐标
    private const int QrY = 58;
    private const int CapY = 240;

    private readonly VoiceMateApp _app;
    private readonly Label _addrLabel;
    private readonly Label _devLabel;
    private readonly Label _pinLabel;
    private readonly TextBox _logBox;

    // ① 局域网二维码
    private readonly PictureBox _lanQr;
    private string _lastLanQr = "";

    // ② 公网二维码（地址可改）
    private readonly TextBox _pubUrlBox;
    private readonly PictureBox _pubQr;
    private readonly Label _pubHint;
    private string _lastPubQr = "";

    public StatusForm(VoiceMateApp app)
    {
        _app = app;
        Text = "VoiceMate · 连接面板";
        Icon = AppIcon.Load();
        ClientSize = new Size(760, 620);
        StartPosition = FormStartPosition.CenterScreen;
        ShowInTaskbar = false;
        MinimizeBox = false;
        MaximizeBox = false;
        FormBorderStyle = FormBorderStyle.FixedSingle;

        // ---- 顶部：监听地址 / 已连设备 / 配对码 ----
        var top = new Panel { Dock = DockStyle.Top, Height = 92, Padding = new Padding(14, 10, 14, 6) };
        _addrLabel = new Label { AutoSize = true, Location = new Point(14, 10), Font = new Font("Segoe UI", 9.5F) };
        _devLabel = new Label { AutoSize = true, Location = new Point(14, 34), Font = new Font("Segoe UI", 9F), ForeColor = Color.Gray };
        _pinLabel = new Label { AutoSize = true, Location = new Point(14, 54), Font = new Font("Segoe UI", 12F, FontStyle.Bold), ForeColor = Color.FromArgb(29, 78, 216) };
        top.Controls.AddRange(new Control[] { _addrLabel, _devLabel, _pinLabel });

        // ---- 中部：两张并排的二维码 ----
        var qrArea = new Panel { Dock = DockStyle.Bottom, Height = 292, Padding = new Padding(12, 8, 12, 8) };

        var lanTitle = new Label
        {
            AutoSize = true,
            Location = new Point(12, 6),
            Text = "① 局域网 · 同一 Wi-Fi",
            Font = new Font("Segoe UI", 10F, FontStyle.Bold),
            ForeColor = Color.FromArgb(29, 78, 216),
        };
        var lanHint = new Label
        {
            AutoSize = true,
            Location = new Point(12, 32),
            Text = "手机和电脑连同一个网络时扫这张",
            Font = new Font("Segoe UI", 8.5F),
            ForeColor = Color.FromArgb(100, 116, 139),
        };
        _lanQr = new PictureBox
        {
            SizeMode = PictureBoxSizeMode.Zoom,
            Location = new Point(12 + (CardWidth - QrBox) / 2, QrY),
            Size = new Size(QrBox, QrBox),
        };
        var lanCap = new Label
        {
            AutoSize = false,
            Location = new Point(12, CapY),
            Size = new Size(CardWidth, 44),
            Font = new Font("Segoe UI", 8.5F),
            ForeColor = Color.FromArgb(100, 116, 139),
            Text = "扫码自动填入电脑地址与配对码，一键连接。",
        };

        var pubTitle = new Label
        {
            AutoSize = true,
            Location = new Point(Card2X, 6),
            Text = "② 公网 · 跨网络",
            Font = new Font("Segoe UI", 10F, FontStyle.Bold),
            ForeColor = Color.FromArgb(16, 122, 82),
        };
        _pubUrlBox = new TextBox
        {
            Location = new Point(Card2X, 32),
            Width = CardWidth,
            Font = new Font("Segoe UI", 9.5F),
        };
        _pubUrlBox.TextChanged += (_, __) => OnPublicUrlChanged();
        _pubQr = new PictureBox
        {
            SizeMode = PictureBoxSizeMode.Zoom,
            Location = new Point(Card2X + (CardWidth - QrBox) / 2, QrY),
            Size = new Size(QrBox, QrBox),
        };
        _pubHint = new Label
        {
            Location = _pubQr.Location,
            Size = new Size(QrBox, QrBox),
            TextAlign = ContentAlignment.MiddleCenter,
            Font = new Font("Segoe UI", 9F),
            ForeColor = Color.FromArgb(148, 163, 184),
            BackColor = Color.FromArgb(241, 245, 249),
            Text = "在上方粘贴公网地址\n这里生成二维码",
        };
        var pubCap = new Label
        {
            AutoSize = false,
            Location = new Point(Card2X, CapY),
            Size = new Size(CardWidth, 44),
            Font = new Font("Segoe UI", 8.5F),
            ForeColor = Color.FromArgb(100, 116, 139),
            Text = "手机在其它网络时扫这张。cpolar 域名变了？把新地址粘到上面，二维码自动更新。",
        };

        qrArea.Controls.AddRange(new Control[]
        {
            lanTitle, lanHint, _lanQr, lanCap,
            pubTitle, _pubUrlBox, _pubQr, _pubHint, pubCap,
        });

        // ---- 底部：实时日志 ----
        _logBox = new TextBox
        {
            Multiline = true,
            ReadOnly = true,
            ScrollBars = ScrollBars.Vertical,
            Dock = DockStyle.Fill,
            BackColor = Color.White,
            Font = new Font("Consolas", 9F),
        };

        // Dock 顺序：先加 Fill，再加 Bottom，最后加 Top（WinForms 后加的先显示）
        Controls.Add(_logBox);
        Controls.Add(qrArea);
        Controls.Add(top);

        _pubUrlBox.Text = _app.Cfg.PublicUrl ?? "";
        RefreshInfo();
        _app.Cfg.Changed += RefreshInfo;
        _app.Server.StateChanged += RefreshInfo;
        Log.Line += line =>
        {
            if (IsDisposed) return;
            if (InvokeRequired) { try { BeginInvoke(() => AppendLog(line)); } catch { } }
            else AppendLog(line);
        };
    }

    /// <summary>公网地址被修改：落盘 + 自动启用公网模式（改用 8 位强码，公网抗爆破）。</summary>
    private void OnPublicUrlChanged()
    {
        var url = _pubUrlBox.Text.Trim();
        _app.Cfg.PublicUrl = url;
        if (url.Length > 0 && !_app.Cfg.PublicMode) _app.Cfg.PublicMode = true;
        _app.Cfg.Save();   // 触发 Changed → RefreshInfo 重绘二维码
    }

    public void RefreshInfo()
    {
        if (IsDisposed) return;
        var cfg = _app.Cfg;
        _addrLabel.Text = "监听：" + _app.Server.ListenUrl + "　→　" + $"ws://{NetInfo.LanIp()}:{cfg.Port}/voicemate";
        var sessions = _app.Server.Sessions.Where(s => s.Authenticated).ToList();
        _devLabel.Text = sessions.Count == 0
            ? "已连接设备：无"
            : "已连接：" + string.Join("、", sessions.Select(s => $"{s.Remote}（{s.DeviceName}）"));
        var relayText = _app.Relay == null
            ? "中继：未启用"
            : _app.Relay.Connected
                ? $"中继：已连接 · 验证码 {_app.Relay.RoomCode}（手机验证码模式填这个）"
                : "中继：连接中…";
        var strongText = cfg.PublicMode && !string.IsNullOrEmpty(cfg.StrongPin)
            ? "　公网强码 " + cfg.StrongPin
            : "";
        _pinLabel.Text = "配对码 " + cfg.Pin + strongText + "　" + relayText;

        // ① 局域网二维码：地址/端口/配对码变化时重绘（内容不变则复用）
        var lanContent = NetInfo.BuildQrContent(cfg);
        if (lanContent != _lastLanQr)
        {
            _lastLanQr = lanContent;
            var old = _lanQr.Image;
            _lanQr.Image = QrForm.RenderQr(lanContent, QrRender);
            old?.Dispose();
        }

        // ② 公网二维码：外部（公网访问窗口）改了地址也同步过来
        var url = (cfg.PublicUrl ?? "").Trim();
        if (_pubUrlBox.Text != url) _pubUrlBox.Text = url;
        _pubQr.Visible = url.Length > 0;
        _pubHint.Visible = url.Length == 0;
        if (url.Length > 0)
        {
            var pubContent = NetInfo.BuildPublicQrContent(cfg);
            if (pubContent != _lastPubQr)
            {
                _lastPubQr = pubContent;
                var old = _pubQr.Image;
                _pubQr.Image = QrForm.RenderQr(pubContent, QrRender);
                old?.Dispose();
            }
        }
    }

    private void AppendLog(string line)
    {
        _logBox.AppendText(line + Environment.NewLine);
    }
}