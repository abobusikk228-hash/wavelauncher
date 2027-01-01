# Русское имя пользователя на английской Windows: Java не открывает файлы из такой папки,
# и лаунчер должен сам взять другую. Запускать после start.ps1: Java к этому времени уже скачана.
param([Parameter(Mandatory)][string]$File)
$ErrorActionPreference = 'Stop'
$user = 'C:\Users\Кирилл\AppData'
New-Item -ItemType Directory -Force "$user\Roaming\Wavelauncher", "$user\Local\Temp" | Out-Null
Copy-Item "$env:APPDATA\Wavelauncher\java" "$user\Roaming\Wavelauncher\java" -Recurse
$env:APPDATA = "$user\Roaming"
$env:TEMP = $env:TMP = "$user\Local\Temp"
$env:_JAVA_OPTIONS = '-Xms2g'
$exe = (Resolve-Path $File).Path
foreach ($try in 1, 2) {
    Start-Process $exe
    $window = $null
    for ($i = 0; $i -lt 60 -and -not $window; $i++) {
        Start-Sleep 1
        $window = Get-Process javaw -ErrorAction SilentlyContinue | Where-Object MainWindowTitle -eq 'Wavelauncher'
    }
    if (-not $window) {
        Get-Process | Where-Object MainWindowTitle | Format-Table Name, MainWindowTitle
        Get-Content "$env:ProgramData\Wavelauncher-*\launcher\start.log" -ErrorAction SilentlyContinue
        throw 'The launcher window did not open'
    }
    Write-Host "Start ${try}: the window opened after $i s"
    $window | Stop-Process
    $window.WaitForExit()
    $data = @(Get-Item "$env:ProgramData\Wavelauncher-*")
    # Такой файл остаётся, если компьютер выключился во время записи: второй раз лаунчер должен открыться и с ним
    [IO.File]::WriteAllBytes("$($data[0])\settings.json", [byte[]]::new(400))
}
if ($data.Count -ne 1) { throw "Folders: $data" }
if (Test-Path "$user\Roaming\Wavelauncher\java") { throw 'Java was downloaded again instead of being moved' }
# В папке вход в аккаунт: посторонним туда нельзя
$acl = Get-Acl $data[0]
$who = @($acl.Access | ForEach-Object { $_.IdentityReference.Value } | Sort-Object)
Write-Host "$($data[0]): owner $($acl.Owner), access $($who -join ', ')"
$own = [Security.Principal.WindowsIdentity]::GetCurrent().Name
$extra = $who | Where-Object { $_ -notin $own, 'NT AUTHORITY\SYSTEM', 'BUILTIN\Administrators' }
if ($extra -or -not $acl.AreAccessRulesProtected -or $acl.Owner -ne $own) { throw 'The folder is open to other users' }
