using System.Runtime.InteropServices;

namespace VoiceMate.Pc;

/// <summary>把协议消息翻译成 SendInput 序列：文字、功能键、组合键、鼠标移动/点击/滚轮。</summary>
public static class InputInjector
{
    private static readonly object Gate = new();
    private static readonly int InputSize = Marshal.SizeOf<NativeInput.INPUT>();

    private static void Send(params NativeInput.INPUT[] inputs)
    {
        lock (Gate)
        {
            NativeInput.SendInput((uint)inputs.Length, inputs, InputSize);
        }
    }

    private static NativeInput.INPUT Key(ushort vk, uint flags) => new()
    {
        type = NativeInput.INPUT_KEYBOARD,
        ki = new NativeInput.KEYBDINPUT { wVk = vk, dwFlags = flags }
    };

    private static NativeInput.INPUT UnicodeKey(char c, uint flags) => new()
    {
        type = NativeInput.INPUT_KEYBOARD,
        ki = new NativeInput.KEYBDINPUT { wScan = c, dwFlags = flags | NativeInput.KEYEVENTF_UNICODE }
    };

    private static NativeInput.INPUT Mouse(uint flags, int dx = 0, int dy = 0, uint data = 0) => new()
    {
        type = NativeInput.INPUT_MOUSE,
        mi = new NativeInput.MOUSEINPUT { dx = dx, dy = dy, mouseData = data, dwFlags = flags }
    };

    /// <summary>在当前光标处逐字键入文本（UTF-16 单元级注入，兼容中文）。</summary>
    public static void TypeText(string text)
    {
        var list = new List<NativeInput.INPUT>(text.Length * 2);
        foreach (char c in text)
        {
            list.Add(UnicodeKey(c, 0));
            list.Add(UnicodeKey(c, NativeInput.KEYEVENTF_KEYUP));
        }
        Send(list.ToArray());
    }

    /// <summary>剪贴板 + Ctrl+V 降级注入（需在 STA 线程调用 SetText，见 Sta）。</summary>
    public static void PasteText(string text)
    {
        Sta.Post(() => Clipboard.SetText(text));
        // 等待剪贴板落地后再发 Ctrl+V
        var deadline = DateTime.UtcNow.AddMilliseconds(300);
        while (DateTime.UtcNow < deadline && !TryGetClipboardText(out _)) Thread.Sleep(10);
        PressKey("v", new[] { "ctrl" });
    }

    private static bool TryGetClipboardText(out string text)
    {
        text = "";
        try
        {
            text = Clipboard.ContainsText() ? Clipboard.GetText() : "";
            return true;
        }
        catch { return false; }
    }

    private static readonly Dictionary<string, ushort> KeyVks = new(StringComparer.OrdinalIgnoreCase)
    {
        ["enter"] = 0x0D, ["return"] = 0x0D, ["tab"] = 0x09, ["esc"] = 0x1B, ["escape"] = 0x1B,
        ["backspace"] = 0x08, ["delete"] = 0x2E, ["insert"] = 0x2D, ["space"] = 0x20,
        ["up"] = 0x26, ["down"] = 0x28, ["left"] = 0x25, ["right"] = 0x27,
        ["home"] = 0x24, ["end"] = 0x23, ["pageup"] = 0x21, ["pagedn"] = 0x22, ["pagedown"] = 0x22,
        ["f1"] = 0x70, ["f2"] = 0x71, ["f3"] = 0x72, ["f4"] = 0x73, ["f5"] = 0x74, ["f6"] = 0x75,
        ["f7"] = 0x76, ["f8"] = 0x77, ["f9"] = 0x78, ["f10"] = 0x79, ["f11"] = 0x7A, ["f12"] = 0x7B,
        ["a"] = 0x41, ["b"] = 0x42, ["c"] = 0x43, ["d"] = 0x44, ["e"] = 0x45, ["f"] = 0x46,
        ["g"] = 0x47, ["h"] = 0x48, ["i"] = 0x49, ["j"] = 0x4A, ["k"] = 0x4B, ["l"] = 0x4C,
        ["m"] = 0x4D, ["n"] = 0x4E, ["o"] = 0x4F, ["p"] = 0x50, ["q"] = 0x51, ["r"] = 0x52,
        ["s"] = 0x53, ["t"] = 0x54, ["u"] = 0x55, ["v"] = 0x56, ["w"] = 0x57, ["x"] = 0x58,
        ["y"] = 0x59, ["z"] = 0x5A,
    };

    private static readonly Dictionary<string, ushort> ModVks = new(StringComparer.OrdinalIgnoreCase)
    {
        ["ctrl"] = 0x11, ["control"] = 0x11, ["alt"] = 0x12, ["shift"] = 0x10,
        ["win"] = 0x5B, ["meta"] = 0x5B,
    };

    /// <summary>按下 key（可带修饰键），完整 down/up 序列。</summary>
    public static void PressKey(string key, IReadOnlyList<string>? mods)
    {
        var list = new List<NativeInput.INPUT>();
        var pressedMods = new List<ushort>();
        foreach (var m in mods ?? Array.Empty<string>())
        {
            if (ModVks.TryGetValue(m, out var vk)) { list.Add(Key(vk, 0)); pressedMods.Add(vk); }
        }

        if (key.Length == 1)
        {
            var c = char.ToUpperInvariant(key[0]);
            if (KeyVks.ContainsKey(key))
            {
                list.Add(Key(KeyVks[key], 0));
                list.Add(Key(KeyVks[key], NativeInput.KEYEVENTF_KEYUP));
            }
            else
            {
                // 带修饰键的非映射字符：按住修饰键直接注入 Unicode 字符
                list.Add(UnicodeKey(c, 0));
                list.Add(UnicodeKey(c, NativeInput.KEYEVENTF_KEYUP));
            }
        }
        else if (KeyVks.TryGetValue(key, out var vk))
        {
            list.Add(Key(vk, 0));
            list.Add(Key(vk, NativeInput.KEYEVENTF_KEYUP));
        }
        else
        {
            Log.Write($"unknown key: {key}");
        }

        for (int i = pressedMods.Count - 1; i >= 0; i--)
            list.Add(Key(pressedMods[i], NativeInput.KEYEVENTF_KEYUP));

        Send(list.ToArray());
    }

    // ---- 鼠标 ----

    /// <summary>最小化窗口。</summary>
    public static void Minimize(IntPtr hWnd) => NativeInput.ShowWindow(hWnd, NativeInput.SW_MINIMIZE);

    public static void MoveRelative(int dx, int dy)
    {
        dx = Math.Clamp(dx, -200, 200);
        dy = Math.Clamp(dy, -200, 200);
        Send(Mouse(NativeInput.MOUSEEVENTF_MOVE, dx, dy));
    }

    public static void MoveAbsolute(int x, int y)
    {
        NativeInput.SetCursorPos(x, y);
    }

    public static void Click(string btn, string action)
    {
        uint down = btn.ToLowerInvariant() switch
        {
            "left" => NativeInput.MOUSEEVENTF_LEFTDOWN,
            "right" => NativeInput.MOUSEEVENTF_RIGHTDOWN,
            "middle" => NativeInput.MOUSEEVENTF_MIDDLEDOWN,
            _ => 0,
        };
        uint up = btn.ToLowerInvariant() switch
        {
            "left" => NativeInput.MOUSEEVENTF_LEFTUP,
            "right" => NativeInput.MOUSEEVENTF_RIGHTUP,
            "middle" => NativeInput.MOUSEEVENTF_MIDDLEUP,
            _ => 0,
        };
        if (down == 0) return;

        switch (action.ToLowerInvariant())
        {
            case "down":
                Send(Mouse(down));
                TouchPendingDown(btn);
                break;
            case "up":
                Send(Mouse(up));
                ClearPendingDown(btn);
                break;
            case "double":
                Send(Mouse(down), Mouse(up), Mouse(down), Mouse(up));
                break;
        }
    }

    private static readonly Dictionary<string, DateTime> PendingDown = new();

    /// <summary>登记/刷新某键的按下时间（click_hold 心跳也走这里），防卡键计时据此判断。</summary>
    public static void TouchPendingDown(string btn) => PendingDown[btn] = DateTime.UtcNow;
    private static void ClearPendingDown(string btn) => PendingDown.Remove(btn);

    /// <summary>仍有移动/滚轮输入到达说明拖拽是活的：刷新所有悬空 down 的计时。</summary>
    public static void RefreshPendingDowns()
    {
        foreach (var btn in PendingDown.Keys.ToList()) PendingDown[btn] = DateTime.UtcNow;
    }

    /// <summary>悬空的 down 超过 5s 自动补 up，防卡键。由会话的心跳循环调用；
    /// 手机端锁定按键（点亮）期间每 2s 发 click_hold 心跳续约，不会被误杀。</summary>
    public static void FlushStaleDowns()
    {
        foreach (var (btn, at) in PendingDown.ToList())
        {
            if (DateTime.UtcNow - at > TimeSpan.FromSeconds(5))
            {
                ClearPendingDown(btn);
                Click(btn, "up");
                Log.Write($"auto-released stale {btn} down");
            }
        }
    }

    public static void Scroll(int dy)
    {
        dy = Math.Clamp(dy, -600, 600);
        Send(Mouse(NativeInput.MOUSEEVENTF_WHEEL, data: unchecked((uint)dy)));
    }

    public static (int x, int y) GetCursor()
    {
        NativeInput.GetCursorPos(out var p);
        return (p.x, p.y);
    }

    public static (int w, int h) ScreenSize()
        => (NativeInput.GetSystemMetrics(NativeInput.SM_CXSCREEN),
            NativeInput.GetSystemMetrics(NativeInput.SM_CYSCREEN));

    /// <summary>把指定进程的主窗口带到前台。返回命中的进程名，未找到返回 null。</summary>
    public static string? ActivateApp(string exe)
    {
        var name = exe.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) ? exe : exe + ".exe";
        foreach (var p in System.Diagnostics.Process.GetProcesses())
        {
            try
            {
                if (p.ProcessName.Equals(Path.GetFileNameWithoutExtension(name), StringComparison.OrdinalIgnoreCase)
                    && p.MainWindowHandle != IntPtr.Zero)
                {
                    BringToFront(p.MainWindowHandle);
                    return p.ProcessName;
                }
            }
            catch { /* 权限等 */ }
        }
        return null;
    }

    /// <summary>清空电脑端当前聚焦的输入框：Ctrl+A 全选 → Backspace 删除。</summary>
    public static void ClearFocusedInput()
    {
        PressKey("a", new[] { "ctrl" });
        Thread.Sleep(30);
        PressKey("backspace", null);
    }

    /// <summary>
    /// 把窗口带到前台：先还原最小化，再借 AttachThreadInput 把当前前台窗口的
    /// 输入线程临时附加到本线程，绕过 Windows 的焦点抢占限制；
    /// SetForegroundWindow 失败时再用"最小化→还原"兜底（强制获得前台资格）。
    /// </summary>
    public static void BringToFront(IntPtr hWnd)
    {
        bool wasIconic = NativeInput.IsIconic(hWnd);
        if (wasIconic) NativeInput.ShowWindow(hWnd, NativeInput.SW_RESTORE);
        var fg = NativeInput.GetForegroundWindow();
        uint fgTid = fg != IntPtr.Zero ? NativeInput.GetWindowThreadProcessId(fg, IntPtr.Zero) : 0;
        uint myTid = NativeInput.GetCurrentThreadId();
        bool attached = fgTid != 0 && fgTid != myTid
            && NativeInput.AttachThreadInput(myTid, fgTid, true);
        bool ok = NativeInput.SetForegroundWindow(hWnd);
        if (!ok)
        {
            // 兜底：最小化再还原，让 Windows 重新授予该窗口前台资格
            NativeInput.ShowWindow(hWnd, NativeInput.SW_MINIMIZE);
            NativeInput.ShowWindow(hWnd, NativeInput.SW_RESTORE);
            ok = NativeInput.SetForegroundWindow(hWnd);
        }
        if (attached) NativeInput.AttachThreadInput(myTid, fgTid, false);
        Log.Write($"BringToFront hwnd={hWnd.ToInt64()} iconic={wasIconic} attached={attached} setFg={ok}");
    }
}

/// <summary>剪贴板等 Win32 操作需要 STA 线程。</summary>
internal static class Sta
{
    private static readonly System.Collections.Concurrent.BlockingCollection<Action> Queue = new();

    static Sta()
    {
        var t = new Thread(() =>
        {
            foreach (var action in Queue.GetConsumingEnumerable())
            {
                try { action(); } catch { /* 剪贴板被占用等，忽略 */ }
            }
        });
        t.SetApartmentState(ApartmentState.STA);
        t.IsBackground = true;
        t.Start();
    }

    public static void Post(Action action) => Queue.Add(action);
}