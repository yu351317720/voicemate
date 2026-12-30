param([string]$TitleLike = "*公网*", [string]$Out = "shot.png", [string]$ProcName = "VoiceMate.Pc")
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
$sig = @'
using System;using System.Text;using System.Drawing;using System.Drawing.Imaging;
using System.Collections.Generic;using System.Runtime.InteropServices;using System.Text.RegularExpressions;
public class WinShot {
  public delegate bool EnumProc(IntPtr h, IntPtr l);
  [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc cb, IntPtr l);
  [DllImport("user32.dll")] public static extern int GetWindowText(IntPtr h, StringBuilder s, int c);
  [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int c);
  [StructLayout(LayoutKind.Sequential)] public struct RECT { public int L, T, R, B; }

  static string WildcardToRegex(string p) {
    return "^" + Regex.Escape(p).Replace("\\*", ".*").Replace("\\?", ".") + "$";
  }
  public static string Shot(uint targetPid, string titleLike, string outPath) {
    IntPtr found = IntPtr.Zero; string foundTitle = "";
    EnumWindows(delegate(IntPtr h, IntPtr l) {
      var sb = new StringBuilder(512); GetWindowText(h, sb, 512);
      uint pid; GetWindowThreadProcessId(h, out pid);
      if (pid == targetPid && sb.Length > 0 && IsWindowVisible(h) &&
          Regex.IsMatch(sb.ToString(), WildcardToRegex(titleLike))) { found = h; foundTitle = sb.ToString(); return false; }
      return true;
    }, IntPtr.Zero);
    if (found == IntPtr.Zero) return "NOT_FOUND";
    ShowWindow(found, 9); SetForegroundWindow(found);
    System.Threading.Thread.Sleep(900);
    RECT r; GetWindowRect(found, out r);
    int w = r.R - r.L, ht = r.B - r.T;
    using (var bmp = new Bitmap(w, ht))
    using (var g = Graphics.FromImage(bmp)) {
      g.CopyFromScreen(r.L, r.T, 0, 0, bmp.Size);
      bmp.Save(outPath, ImageFormat.Png);
    }
    return "OK|" + foundTitle + "|" + w + "x" + ht;
  }
}
'@
Add-Type -TypeDefinition $sig -ReferencedAssemblies System.Drawing, System.Windows.Forms

$target = Get-Process $ProcName -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $target) { Write-Host "$ProcName 未运行"; exit 1 }
$res = [WinShot]::Shot([uint32]$target.Id, $TitleLike, $Out)
Write-Host $res
if ($res -eq "NOT_FOUND") {
  Write-Host "可见窗口列表："
  foreach ($p in (Get-Process $ProcName)) { Write-Host ("  pid=" + $p.Id + " title='" + $p.MainWindowTitle + "'") }
  exit 1
}
