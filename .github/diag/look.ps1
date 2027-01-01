# Временная проверка: что видит человек с русским именем пользователя на английской Windows
param([string]$Exe, [string]$Name)
Add-Type @'
using System; using System.Text; using System.Collections.Generic; using System.Runtime.InteropServices;
public static class W {
  delegate bool P(IntPtr h, IntPtr l);
  [DllImport("user32.dll")] static extern bool EnumWindows(P p, IntPtr l);
  [DllImport("user32.dll")] static extern bool EnumChildWindows(IntPtr h, P p, IntPtr l);
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] static extern int GetWindowTextW(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] static extern int GetClassNameW(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint p);
  [DllImport("user32.dll")] static extern bool PostMessageW(IntPtr h, uint m, IntPtr w, IntPtr l);
  [DllImport("kernel32.dll")] public static extern uint GetACP();
  [DllImport("kernel32.dll", CharSet=CharSet.Unicode)] static extern uint GetShortPathNameW(string a, StringBuilder b, uint n);
  public static string Short(string p){ var b=new StringBuilder(1024); GetShortPathNameW(p,b,1024); return b.ToString(); }
  static string T(IntPtr h){ var b=new StringBuilder(4096); GetWindowTextW(h,b,4096); return b.ToString(); }
  static string C(IntPtr h){ var b=new StringBuilder(256); GetClassNameW(h,b,256); return b.ToString(); }
  public static List<string> List(int[] pids, bool close){
    var r=new List<string>();
    EnumWindows((h,l)=>{ uint p; GetWindowThreadProcessId(h,out p); if(IsWindowVisible(h) && Array.IndexOf(pids,(int)p)>=0){
      var s=C(h)+" | "+T(h)+" |"; EnumChildWindows(h,(c,m)=>{ if(T(c)!="") s+=" ["+T(c)+"]"; return true; },IntPtr.Zero); r.Add(s);
      if(close && C(h)=="#32770") PostMessageW(h,0x10,IntPtr.Zero,IntPtr.Zero); } return true; },IntPtr.Zero);
    return r; }
}
'@
function Say($t) { Write-Host "::notice::$($t -replace "`r?`n", ' // ')" }
$root = "C:\Users\$Name\AppData\Roaming"
New-Item -ItemType Directory -Force $root | Out-Null
$env:APPDATA = $root
Say "[$Name] ACP $([W]::GetACP()), short path: $([W]::Short($root))"
$seen = @{}
$p = Start-Process (Resolve-Path $Exe).Path -PassThru
for ($i = 0; $i -lt 240; $i++) {
    Start-Sleep -Milliseconds 500
    $ids = @(Get-Process | Where-Object { $_.Name -in 'javaw', 'Wavelauncher', 'java' } | ForEach-Object Id)
    if (-not $ids) { break }
    foreach ($w in [W]::List($ids, $false)) {
        if ($w -match 'WavelauncherSetup') { $w = 'WavelauncherSetup' }
        if (-not $seen[$w]) { $seen[$w] = 1; Say "[$Name] $([int]($i/2)) s: $w" }
    }
    if ($seen.Keys -match '^SunAwt') { Start-Sleep 3; break }
    [void][W]::List($ids, $true)
}
$java = Get-ChildItem "$([W]::Short($root))\Wavelauncher\java" -Recurse -Filter java.exe -ErrorAction SilentlyContinue | Select-Object -First 1
if ($java) {
    $home2 = "$([W]::Short($root))\Wavelauncher"
    $jar = (Get-ChildItem "$home2\launcher" -Filter *.jar | Select-Object -First 1).Name
    $exe2 = "$home2\java\java-runtime-epsilon\bin\java.exe"
    $out = & $exe2 "-Dwave.home=$home2" -jar "$home2\launcher\$jar" --help 2>&1 | Out-String
    Say "[$Name] --help: exit $LASTEXITCODE $($out.Substring(0, [Math]::Min(600, $out.Length)))"
    if (-not ($seen.Keys -match '^SunAwt')) {
        $out = & $exe2 "-Dwave.home=$home2" -jar "$home2\launcher\$jar" 2>&1 | Out-String
        Say "[$Name] window: exit $LASTEXITCODE $($out.Substring(0, [Math]::Min(1500, $out.Length)))"
    }
}
Get-Process javaw, Wavelauncher -ErrorAction SilentlyContinue | Stop-Process -Force
