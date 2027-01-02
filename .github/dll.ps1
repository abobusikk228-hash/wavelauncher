# Браузер кладёт всё в одну папку. Чужая библиотека с именем системной рядом с Wavelauncher.exe не должна запускаться вместе с ним.
# Запускать после start.ps1: Java к этому времени уже скачана, и окно открывается сразу.
param([Parameter(Mandatory)][string]$File)
$ErrorActionPreference = 'Stop'
$dir = New-Item -ItemType Directory -Force (Join-Path ([IO.Path]::GetTempPath()) "downloads-$PID")
$env:PLANTED = "$dir\planted.txt"
Set-Content "$dir\planted.c" @'
#include <windows.h>
BOOL WINAPI DllMain(HINSTANCE me, DWORD why, LPVOID x) {
    char name[MAX_PATH], to[MAX_PATH];
    if (why == DLL_PROCESS_ATTACH && GetEnvironmentVariableA("PLANTED", to, MAX_PATH)) {
        DWORD n = GetModuleFileNameA(me, name, MAX_PATH), done;
        HANDLE f = CreateFileA(to, FILE_APPEND_DATA, 0, 0, OPEN_ALWAYS, 0, 0);
        WriteFile(f, name, n, &done, 0);
        WriteFile(f, "\n", 1, &done, 0);
        CloseHandle(f);
    }
    return TRUE;
}
'@
gcc -shared -s -o "$dir\planted.dll" "$dir\planted.c"
if ($LASTEXITCODE) { throw 'The library did not compile' }
# Сначала убедимся, что она о себе рассказывает
Start-Process rundll32 "`"$dir\planted.dll`",None" -PassThru | ForEach-Object { Start-Sleep 2; $_ | Stop-Process -ErrorAction SilentlyContinue }
if (-not (Test-Path $env:PLANTED)) { throw 'The library leaves no trace' }
Remove-Item $env:PLANTED

Copy-Item $File "$dir\Wavelauncher.exe"
$names = 'comctl32', 'uxtheme', 'dwmapi', 'version', 'cryptbase', 'cryptsp', 'winmm', 'powrprof', 'umpdc', 'textshaping', 'textinputframework', 'coreuicomponents', 'coremessaging', 'wintypes',
    'propsys', 'profapi', 'ntmarta', 'iphlpapi', 'dnsapi', 'mswsock', 'rasadhlp', 'userenv', 'secur32', 'sspicli', 'msimg32', 'oleacc', 'windowscodecs', 'apphelp', 'bcrypt', 'dbghelp', 'wtsapi32', 'winsta'
foreach ($n in $names) { Copy-Item "$dir\planted.dll" "$dir\$n.dll" }
$program = Start-Process "$dir\Wavelauncher.exe" -WorkingDirectory $dir -PassThru
$window = $null
for ($i = 0; $i -lt 90 -and -not $window; $i++) {
    Start-Sleep 1
    $window = Get-Process javaw -ErrorAction SilentlyContinue | Where-Object MainWindowTitle -eq 'Wavelauncher'
}
Start-Sleep 2
$window | Stop-Process
if (Test-Path $env:PLANTED) {
    Get-Content $env:PLANTED | Sort-Object -Unique
    throw 'A library from the downloads folder was started'
}
if (-not $window) { throw 'The launcher window did not open' }
Write-Host "None of $($names.Count) planted libraries was started"
Start-Sleep 1
Remove-Item $dir -Recurse -Force
