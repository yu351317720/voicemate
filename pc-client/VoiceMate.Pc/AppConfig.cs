using System.Security.Cryptography;
using System.Text.Json;

namespace VoiceMate.Pc;

/// <summary>持久化配置：%APPDATA%/VoiceMate/config.json</summary>
public class AppConfig
{
    public int Port { get; set; } = 8765;
    public string Pin { get; set; } = "0000";
    public List<string> Tokens { get; set; } = new();

    /// <summary>中继服务器地址（验证码模式）。</summary>
    public string RelayHost { get; set; } = "localhost:8790";
    public bool RelayEnabled { get; set; } = true;

    /// <summary>公网模式（跨网络直连，如 cpolar 内网穿透）：开启后使用强码 + 鉴权限流。</summary>
    public bool PublicMode { get; set; } = false;

    /// <summary>公网地址，如 https://abc.cpolar.top（cpolar 免费版每次重启会变）。</summary>
    public string PublicUrl { get; set; } = "";

    /// <summary>公网模式下的 8 位强码（比 4 位 PIN 抗爆破）。</summary>
    public string StrongPin { get; set; } = "";

    /// <summary>当前对外公布的配对码：公网模式用强码，否则用 4 位 PIN。</summary>
    public string PublicCode => PublicMode && !string.IsNullOrEmpty(StrongPin) ? StrongPin : Pin;

    /// <summary>取强码，没有就生成一个（8 位易读字符，去掉易混淆的 0/O/1/I）。</summary>
    public string EnsureStrongPin()
    {
        if (!string.IsNullOrEmpty(StrongPin)) return StrongPin;
        const string alphabet = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
        var buf = new byte[8];
        RandomNumberGenerator.Fill(buf);
        StrongPin = string.Concat(buf.Select(b => alphabet[b % alphabet.Length]));
        Save();
        return StrongPin;
    }

    public static string Dir
    {
        get
        {
            var dir = System.IO.Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "VoiceMate");
            Directory.CreateDirectory(dir);
            return dir;
        }
    }

    public static string ConfigPath => System.IO.Path.Combine(Dir, "config.json");

    public static AppConfig Load()
    {
        try
        {
            if (File.Exists(ConfigPath))
            {
                var cfg = JsonSerializer.Deserialize<AppConfig>(File.ReadAllText(ConfigPath));
                if (cfg != null)
                {
                    // 强码必须始终存在：否则用户没打开过"公网访问"窗口时，
                    // 公网模式会退化成 4 位 PIN（公网可爆破）。这里直接补生成。
                    if (string.IsNullOrEmpty(cfg.StrongPin)) cfg.EnsureStrongPin();
                    return cfg;
                }
            }
        }
        catch { /* 损坏则重建 */ }
        var fresh = new AppConfig { Pin = Random.Shared.Next(1000, 10000).ToString("D4") };
        fresh.EnsureStrongPin();
        fresh.Save();
        return fresh;
    }

    /// <summary>配置落盘后通知（面板 / 公网窗口据此同步刷新）。</summary>
    public event Action? Changed;

    public void Save()
    {
        File.WriteAllText(ConfigPath,
            JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
        Changed?.Invoke();
    }

    /// <summary>签发一个新的设备令牌（配对成功时调用）。</summary>
    public string IssueToken()
    {
        var buf = new byte[16];
        Random.Shared.NextBytes(buf);
        var token = Convert.ToHexString(buf);
        Tokens.Add(token);
        while (Tokens.Count > 16) Tokens.RemoveAt(0);
        Save();
        return token;
    }
}