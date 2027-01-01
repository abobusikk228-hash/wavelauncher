# Обновление на настоящей Windows. Местный сервер отвечает, как GitHub, и раздаёт «версию 99.0.0».
# Запускать после start.ps1: Java к этому времени уже скачана.
param([Parameter(Mandatory)][string]$File, [Parameter(Mandatory)][string]$Jar)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
$exe = (Resolve-Path $File).Path
$data = Join-Path $env:APPDATA 'Wavelauncher'
$launcher = Join-Path $data 'launcher'
$work = (New-Item -ItemType Directory (Join-Path ([IO.Path]::GetTempPath()) "update-$PID")).FullName

# Копия лаунчера с другим номером; с -Broken она проходит проверку, но окно открыть не может
function New-Version([string]$Version, [string]$To, [switch]$Broken) {
    Copy-Item $Jar $To
    $zip = [IO.Compression.ZipFile]::Open($To, 'Update')
    $entry = $zip.GetEntry('wavelauncher.properties')
    $reader = [IO.StreamReader]::new($entry.Open())
    $text = $reader.ReadToEnd() -replace '(?m)^version=.*$', "version=$Version"
    $reader.Dispose()
    $entry.Delete()
    $writer = [IO.StreamWriter]::new($zip.CreateEntry('wavelauncher.properties').Open())
    $writer.Write($text)
    $writer.Dispose()
    if ($Broken) { $zip.GetEntry('wave/ui/MainWindow.class').Delete() }
    $zip.Dispose()
    (Get-FileHash $To -Algorithm SHA256).Hash.ToLower()
}

# Открывает лаунчер, возвращает имя jar, который он запустил, и закрывает окно
function Open-Launcher {
    Start-Process $exe
    for ($i = 0; $i -lt 90; $i++) {
        Start-Sleep 1
        $window = Get-Process javaw -ErrorAction SilentlyContinue | Where-Object MainWindowTitle -eq 'Wavelauncher'
        if (-not $window) { continue }
        $line = (Get-CimInstance Win32_Process -Filter "ProcessId=$($window.Id)").CommandLine
        Start-Sleep 3
        $window | Stop-Process
        $window.WaitForExit()
        return [regex]::Match($line, 'Wavelauncher-[^\\" ]+\.jar').Value
    }
    throw 'The launcher window did not open'
}

$new = Join-Path $work 'Wavelauncher.jar'
$sum = New-Version '99.0.0' $new
@{
    tag_name = 'v99.0.0'
    assets = @(@{
        name = 'Wavelauncher.jar'; state = 'uploaded'; size = (Get-Item $new).Length; digest = "sha256:$sum"
        browser_download_url = 'http://127.0.0.1:8765/Wavelauncher.jar'
    })
} | ConvertTo-Json -Depth 4 | Set-Content (Join-Path $work 'latest.json')
$server = Start-Process python -ArgumentList '-m', 'http.server', '8765', '--bind', '127.0.0.1', '--directory', "`"$work`"" -PassThru
try {
    $env:JAVA_TOOL_OPTIONS = '-Dwave.updates=http://127.0.0.1:8765/latest.json'
    Start-Sleep 2
    Start-Process $exe -ArgumentList '--update'
    for ($i = 0; $i -lt 60 -and -not (Test-Path "$launcher\update.json"); $i++) { Start-Sleep 1 }
    $opened = Open-Launcher
    Write-Host "After the update: $opened"
    if ($opened -ne 'Wavelauncher-99.0.0.jar') { throw 'The new version did not open' }

    $sum = New-Version '99.0.1' "$launcher\Wavelauncher-99.0.1.jar" -Broken
    @{ version = '99.0.1'; file = 'Wavelauncher-99.0.1.jar'; sha256 = $sum } | ConvertTo-Json | Set-Content "$launcher\update.json"
    $opened = Open-Launcher
    Write-Host "After a broken update: $opened"
    if ($opened -notmatch '^Wavelauncher-[0-9a-f]{8}\.jar$') { throw 'The built-in version did not open' }
    if ((Get-Content "$data\settings.json" -Raw | ConvertFrom-Json).badUpdate -ne '99.0.1') { throw 'The broken version is not remembered' }
} finally {
    $server | Stop-Process
}
