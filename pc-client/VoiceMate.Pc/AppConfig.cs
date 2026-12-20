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
                if (cfg != null) return cfg;
            }
        }
        catch { /* 损坏则重建 */ }
        var fresh = new AppConfig { Pin = Random.Shared.Next(1000, 10000).ToString("D4") };
        fresh.Save();
        return fresh;
    }

    public void Save()
    {
        File.WriteAllText(ConfigPath,
            JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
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