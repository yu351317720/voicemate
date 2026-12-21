using System.Diagnostics;
using System.Text;
using System.Windows.Automation;

namespace VoiceMate.Pc;

/// <summary>电脑端活动窗口列表项（发给手机端展示）。</summary>
public record WindowItem(long Hwnd, string Title, string Process);

/// <summary>
/// 枚举其他进程的顶层窗口；激活指定窗口并把光标聚焦到它的第一个可编辑控件。
/// </summary>
public static class WindowsManager
{
    /// <summary>列出可见、有标题、非工具窗、非被 DWM 隐藏的顶层窗口（跳过本进程），最多 24 个。</summary>
    public static List<WindowItem> List()
    {
        var result = new List<WindowItem>();
        var myProc = Environment.ProcessId;
        NativeInput.EnumWindows((hWnd, _) =>
        {
            try
            {
                if (!NativeInput.IsWindowVisible(hWnd)) return true;
                if ((NativeInput.GetWindowLong(hWnd, NativeInput.GWL_EXSTYLE)
                    & NativeInput.WS_EX_TOOLWINDOW) != 0) return true;
                var len = NativeInput.GetWindowTextLength(hWnd);
                if (len <= 0) return true;
                var sb = new StringBuilder(len + 1);
                NativeInput.GetWindowText(hWnd, sb, sb.Capacity);
                var title = sb.ToString().Trim();
                if (title.Length == 0 || title == "Program Manager") return true;
                // 被 DWM cloaked 的（挂起的 UWP 等）不列
                if (NativeInput.DwmGetWindowAttribute(hWnd, NativeInput.DWMWA_CLOAKED,
                        out var cloaked, sizeof(int)) == 0 && cloaked != 0) return true;
                NativeInput.GetWindowThreadProcessId(hWnd, out var pid);
                if (pid == myProc) return true;
                string proc;
                try { proc = Process.GetProcessById(pid).ProcessName; } catch { proc = ""; }
                result.Add(new WindowItem(hWnd.ToInt64(), title, proc));
            }
            catch { /* 个别窗口权限不足等，忽略 */ }
            return true;
        }, IntPtr.Zero);
        return result.Count > 24 ? result.Take(24).ToList() : result;
    }

    /// <summary>把窗口带到前台，并尽量把焦点放进第一个可编辑控件（输入框）。</summary>
    public static bool Activate(long hwnd)
    {
        var h = (IntPtr)hwnd;
        if (h == IntPtr.Zero || !NativeInput.IsWindow(h))
        {
            Log.Write($"activate: hwnd {hwnd} 无效");
            return false;
        }
        InputInjector.BringToFront(h);
        var fg = NativeInput.GetForegroundWindow();
        Log.Write($"activate hwnd={hwnd} -> fg={fg.ToInt64()} switched={fg == h}");
        try
        {
            var el = AutomationElement.FromHandle(h);
            var editable = new OrCondition(
                new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Edit),
                new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.Document),
                new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.ComboBox),
                new PropertyCondition(AutomationElement.ControlTypeProperty, ControlType.List));
            el.FindFirst(TreeScope.Descendants, editable)?.SetFocus();
        }
        catch { /* UIA 拿不到焦点也切换成功 */ }
        return true;
    }

    /// <summary>最小化指定窗口。</summary>
    public static bool Minimize(long hwnd)
    {
        var h = (IntPtr)hwnd;
        if (h == IntPtr.Zero || !NativeInput.IsWindow(h)) return false;
        InputInjector.Minimize(h);
        return true;
    }

    /// <summary>
    /// 礼貌关闭指定窗口：PostMessage WM_CLOSE（不阻塞、不强制杀进程；
    /// 有未保存内容的应用会自己弹保存提示，由用户在电脑上决定）。
    /// </summary>
    public static bool Close(long hwnd)
    {
        var h = (IntPtr)hwnd;
        if (h == IntPtr.Zero || !NativeInput.IsWindow(h)) return false;
        return NativeInput.PostMessage(h, NativeInput.WM_CLOSE, IntPtr.Zero, IntPtr.Zero);
    }

    /// <summary>当前前台窗口 hwnd（手机端"再按一次=最小化"与高亮判定用）。</summary>
    public static long ForegroundHwnd() => NativeInput.GetForegroundWindow().ToInt64();
}