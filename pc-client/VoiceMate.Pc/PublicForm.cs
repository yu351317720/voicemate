namespace VoiceMate.Pc;

/// <summary>
/// 公网访问设置（跨网络直连，配合 cpolar 等内网穿透工具）：
/// 填入公网地址 → 生成公网二维码 → 手机在外网扫码即可连接。
/// 公网模式启用后改用 8 位强码，并对鉴权失败做限流。
/// </summary>
public class PublicForm : Form
{
    private readonly AppConfig _cfg;
    private readonly TextBox _urlBox;
    private readonly CheckBox _enabledBox;
    private readonly Label _codeLabel;
    private readonly Label _urlLabel;
    private readonly PictureBox _qrPic;
    private readonly Label _hintLabel;
    private readonly Button _copyBtn;
    private string _lastQr = "";

    public PublicForm(AppConfig cfg)
    {
        _cfg = cfg;
        Text = "VoiceMate · 公网访问（跨网络）";
        Width = 600;
        Height = 520;
        StartPosition = FormStartPosition.CenterScreen;
        ShowInTaskbar = false;
        MinimizeBox = false;
        MaximizeBox = false;
        FormBorderStyle = FormBorderStyle.FixedSingle;

        var top = new Panel { Dock = DockStyle.Top, Height = 176, Padding = new Padding(14, 10, 14, 6) };

        var title = new Label
        {
            AutoSize = true,
            Location = new Point(14, 8),
            Text = "跨网络连接（手机不在同一 Wi-Fi 时）",
            Font = new Font("Segoe UI", 11F, FontStyle.Bold),
            ForeColor = Color.FromArgb(29, 78, 216),
        };

        _enabledBox = new CheckBox
        {
            Location = new Point(14, 36),
            Text = "启用公网模式（改用 8 位强码 + 鉴权限流，更安全）",
            AutoSize = true,
            Checked = cfg.PublicMode,
        };
        _enabledBox.CheckedChanged += (_, __) => { cfg.PublicMode = _enabledBox.Checked; SaveAndRefresh(); };

        var urlCaption = new Label
        {
            AutoSize = true,
            Location = new Point(14, 66),
            Text = "cpolar 公网地址：",
            Font = new Font("Segoe UI", 9F),
        };
        _urlBox = new TextBox
        {
            Location = new Point(118, 63),
            Width = 440,
            Text = cfg.PublicUrl,
            Font = new Font("Segoe UI", 9.5F),
        };
        _urlBox.TextChanged += (_, __) =>
        {
            cfg.PublicUrl = _urlBox.Text.Trim();
            // 填了公网地址就自动启用公网模式（改用 8 位强码，公网抗爆破）
            if (cfg.PublicUrl.Length > 0 && !cfg.PublicMode) cfg.PublicMode = true;
            SaveAndRefresh();
        };

        _codeLabel = new Label
        {
            AutoSize = true,
            Location = new Point(14, 100),
            Font = new Font("Consolas", 16F, FontStyle.Bold),
            ForeColor = Color.FromArgb(16, 185, 129),
        };

        _urlLabel = new Label
        {
            AutoSize = true,
            Location = new Point(14, 134),
            Font = new Font("Segoe UI", 8.5F),
            ForeColor = Color.FromArgb(100, 116, 139),
        };

        top.Controls.AddRange(new Control[] { title, _enabledBox, urlCaption, _urlBox, _codeLabel, _urlLabel });

        _qrPic = new PictureBox
        {
            SizeMode = PictureBoxSizeMode.Zoom,
            Location = new Point(16, 16),
            Size = new Size(200, 200),
        };

        _hintLabel = new Label
        {
            AutoSize = false,
            Location = new Point(232, 16),
            Size = new Size(340, 200),
            Font = new Font("Segoe UI", 9F),
            ForeColor = Color.FromArgb(71, 85, 105),
        };

        var bottom = new Panel { Dock = DockStyle.Bottom, Height = 74, Padding = new Padding(14, 8, 14, 8) };
        _copyBtn = new Button
        {
            Text = "复制公网连接串",
            Location = new Point(14, 12),
            Width = 150,
            Height = 32,
        };
        _copyBtn.Click += (_, __) =>
        {
            try
            {
                Clipboard.SetText(NetInfo.BuildPublicQrContent(_cfg));
                _copyBtn.Text = "✓ 已复制";
            }
            catch { _copyBtn.Text = "复制失败"; }
        };
        var closeBtn = new Button
        {
            Text = "关闭",
            Location = new Point(176, 12),
            Width = 90,
            Height = 32,
        };
        closeBtn.Click += (_, __) => Close();
        bottom.Controls.AddRange(new Control[] { _copyBtn, closeBtn });

        // 中部：左侧二维码 + 右侧说明（放在 Fill 容器里，避免盖住顶部设置区）
        var middle = new Panel { Dock = DockStyle.Fill, Padding = new Padding(16, 12, 16, 8) };
        _qrPic = new PictureBox
        {
            SizeMode = PictureBoxSizeMode.Zoom,
            Location = new Point(0, 0),
            Size = new Size(200, 200),
        };
        _hintLabel = new Label
        {
            AutoSize = false,
            Location = new Point(216, 0),
            Size = new Size(340, 210),
            Font = new Font("Segoe UI", 9F),
            ForeColor = Color.FromArgb(71, 85, 105),
        };
        middle.Controls.AddRange(new Control[] { _qrPic, _hintLabel });

        // Dock 顺序：先加 Fill，再加 Bottom，最后加 Top（WinForms 后加的先显示）
        Controls.Add(middle);
        Controls.Add(bottom);
        Controls.Add(top);

        _cfg.Changed += OnCfgChanged;
        RefreshAll();
    }

    /// <summary>配置在别处被改（如连接面板粘贴了新公网地址）→ 同步输入框并重绘。</summary>
    private void OnCfgChanged()
    {
        if (IsDisposed) return;
        if (InvokeRequired) { try { BeginInvoke(OnCfgChanged); } catch { } return; }
        var url = (_cfg.PublicUrl ?? "").Trim();
        if (_urlBox.Text != url) _urlBox.Text = url;
        RefreshAll();
    }

    private void SaveAndRefresh()
    {
        _cfg.Save();
        RefreshAll();
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing) _cfg.Changed -= OnCfgChanged;
        base.Dispose(disposing);
    }

    private void RefreshAll()
    {
        var code = _cfg.EnsureStrongPin();
        _codeLabel.Text = _cfg.PublicMode ? $"配对强码  {code}" : $"局域网配对码  {_cfg.Pin}";

        var url = (_cfg.PublicUrl ?? "").Trim();
        if (url.Length == 0)
        {
            _urlLabel.Text = "填入 cpolar 的公网地址后，这里显示手机要连接的地址";
            _qrPic.Image = null;
            _hintLabel.Text =
                "使用步骤：\n" +
                "1. 电脑上启动 cpolar，把本地 8765 端口映射出去\n" +
                "   （cpolar http 8765 或在面板里配置隧道指向 8765）\n" +
                "2. 把 cpolar 给出的公网地址填到上面的输入框\n" +
                "   例：https://xxxx.cpolar.top\n" +
                "3. 手机用「语音伴侣」扫码连接这张二维码\n\n" +
                "提示：cpolar 免费版每次重启域名会变，记得回来刷新。\n" +
                "TLS 在 cpolar 边缘终止，电脑端本地仍是明文 HTTP，无需额外配置。";
        }
        else
        {
            var content = NetInfo.BuildPublicQrContent(_cfg);
            _urlLabel.Text = "手机连接地址：" + content;
            if (content != _lastQr)
            {
                _lastQr = content;
                var old = _qrPic.Image;
                _qrPic.Image = QrForm.RenderQr(content, 400);
                old?.Dispose();
            }
            _hintLabel.Text =
                "手机扫码即可连接（不在同一 Wi-Fi 也能用）。\n\n" +
                "⚠ 安全提示：\n" +
                "· 公网模式下务必开启上面的「启用公网模式」，用 8 位强码\n" +
                "· 4 位 PIN 只有 1 万种，公网可被暴力猜中\n" +
                "· 已开启：同一 IP 连续 5 次失败会被锁定 60 秒\n" +
                "· 用完建议关掉 cpolar 隧道\n\n" +
                "cpolar 免费版每次重启域名会变，记得回来重新填地址。";
        }
    }
}
