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

/// <summary>连接面板：监听地址、配对码、已连设备、实时日志。</summary>
public class StatusForm : Form
{
    private readonly VoiceMateApp _app;
    private readonly Label _addrLabel;
    private readonly Label _devLabel;
    private readonly Label _pinLabel;
    private readonly TextBox _logBox;
    private readonly PictureBox _qrPic;
    private readonly Label _qrCaption;
    private string _lastQrContent = "";

    public StatusForm(VoiceMateApp app)
    {
        _app = app;
        Text = "VoiceMate · 连接面板";
        Icon = AppIcon.Load();
        Width = 560;
        Height = 440;
        StartPosition = FormStartPosition.CenterScreen;
        ShowInTaskbar = false;
        MinimizeBox = false;
        MaximizeBox = false;
        FormBorderStyle = FormBorderStyle.FixedSingle;

        var top = new Panel { Dock = DockStyle.Top, Height = 92, Padding = new Padding(14, 10, 14, 6) };
        _addrLabel = new Label { AutoSize = true, Location = new Point(14, 10), Font = new Font("Segoe UI", 9.5F) };
        _devLabel = new Label { AutoSize = true, Location = new Point(14, 34), Font = new Font("Segoe UI", 9F), ForeColor = Color.Gray };
        _pinLabel = new Label { AutoSize = true, Location = new Point(14, 54), Font = new Font("Segoe UI", 15F, FontStyle.Bold), ForeColor = Color.FromArgb(29, 78, 216) };
        top.Controls.Add(_addrLabel);
        top.Controls.Add(_devLabel);
        top.Controls.Add(_pinLabel);

        _logBox = new TextBox
        {
            Multiline = true,
            ReadOnly = true,
            ScrollBars = ScrollBars.Vertical,
            Dock = DockStyle.Fill,
            BackColor = Color.White,
            Font = new Font("Consolas", 9F),
        };

        // 底部：扫码连接二维码直接内嵌在面板里（不再弹窗），日志区域相应缩小
        var qrPanel = new Panel { Dock = DockStyle.Bottom, Height = 192 };
        _qrPic = new PictureBox
        {
            SizeMode = PictureBoxSizeMode.Zoom,
            Location = new Point(16, 12),
            Size = new Size(164, 164),
        };
        _qrCaption = new Label
        {
            AutoSize = false,
            Location = new Point(198, 14),
            Size = new Size(338, 164),
            Font = new Font("Segoe UI", 9F),
            ForeColor = Color.FromArgb(100, 116, 139),
        };
        qrPanel.Controls.Add(_qrPic);
        qrPanel.Controls.Add(_qrCaption);

        Controls.Add(_logBox);
        Controls.Add(qrPanel);
        Controls.Add(top);

        RefreshInfo();
        _app.Server.StateChanged += RefreshInfo;
        Log.Line += line =>
        {
            if (IsDisposed) return;
            if (InvokeRequired) { try { BeginInvoke(() => AppendLog(line)); } catch { } }
            else AppendLog(line);
        };
    }

    public void RefreshInfo()
    {
        if (IsDisposed) return;
        _addrLabel.Text = "监听：" + _app.Server.ListenUrl + "　→　" + $"ws://{NetInfo.LanIp()}:{_app.Cfg.Port}/voicemate";
        var sessions = _app.Server.Sessions.Where(s => s.Authenticated).ToList();
        _devLabel.Text = sessions.Count == 0
            ? "已连接设备：无"
            : "已连接：" + string.Join("、", sessions.Select(s => $"{s.Remote}（{s.DeviceName}）"));
        var relayText = _app.Relay == null
            ? "中继：未启用"
            : _app.Relay.Connected
                ? $"中继：已连接 · 验证码 {_app.Relay.RoomCode}（手机验证码模式填这个）"
                : "中继：连接中…";
        _pinLabel.Text = "配对码 " + _app.Cfg.Pin + "　" + relayText;

        // 地址/端口/配对码变化时重绘二维码（内容不变则复用，避免频繁编码）
        var qrContent = NetInfo.BuildQrContent(_app.Cfg);
        if (qrContent != _lastQrContent)
        {
            _lastQrContent = qrContent;
            var old = _qrPic.Image;
            _qrPic.Image = QrForm.RenderQr(qrContent, 328);
            old?.Dispose();
            _qrCaption.Text =
                "📱 扫码连接\n用手机端语音伴侣扫描左侧二维码：\n自动填入电脑地址与配对码，一键连接。\n\n" + qrContent;
        }
    }

    private void AppendLog(string line)
    {
        _logBox.AppendText(line + Environment.NewLine);
    }
}