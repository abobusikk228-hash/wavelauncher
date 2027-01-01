# Проверка сборки на вирусы вместе с антивирусом Windows. «Вирус» здесь EICAR: безвредная строка,
# которую все антивирусы договорились считать вирусом. Запускать после start.ps1: Java к этому времени уже скачана.
param([Parameter(Mandatory)][string]$File)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
$jar = (Resolve-Path $File).Path
$java = Get-ChildItem "$env:APPDATA\Wavelauncher\java" -Recurse -Filter java.exe | Select-Object -First 1 -ExpandProperty FullName
if (-not $java) { throw 'No Java' }
$data = Join-Path ([IO.Path]::GetTempPath()) "guard-$PID"

function Invoke-Launcher {
    $ErrorActionPreference = 'Continue'
    $watch = [Diagnostics.Stopwatch]::StartNew()
    $script:out = & $java "-Dwave.home=$data" '-Duser.language=en' -jar $jar @args 2>&1 | Out-String
    $script:code = $LASTEXITCODE
    Write-Host "$args`: exit code $code, $([int]$watch.ElapsedMilliseconds) ms`n$out"
}

function New-Pack([string]$To, [string]$Name, [string]$Text) {
    $memory = [IO.MemoryStream]::new()
    $zip = [IO.Compression.ZipArchive]::new($memory, 'Create', $true)
    $writer = [IO.StreamWriter]::new($zip.CreateEntry($Name).Open())
    $writer.Write($Text)
    $writer.Dispose()
    $zip.Dispose()
    [IO.File]::WriteAllBytes($To, $memory.ToArray())
}

Invoke-Launcher --create Test 1.21.1
if ($code) { throw 'The instance was not created' }
$packs = New-Item -ItemType Directory -Force "$data\instances\Test\minecraft\resourcepacks"
New-Pack "$packs\clean.zip" 'pack.mcmeta' '{"pack":{"pack_format":34,"description":"Clean"}}'
Invoke-Launcher --scan Test
if ($code -or $out -notmatch 'Windows antivirus included') { throw 'The clean instance did not pass' }

# Буквы не из ASCII антивирус печатает по-своему, а лаунчер всё равно должен узнать файл
$test = 'X5O!P%@AP[4\PZX54(P^)7CC)7}$' + 'EICAR-STANDARD-' + 'ANTIVIRUS-TEST-FILE!$H+H*'
New-Pack "$packs\Пак с вирусом.zip" 'eicar.com' $test
Invoke-Launcher --scan Test
if ($code -ne 1 -or $out -notmatch 'EICAR') { throw 'The test virus was not found' }
if (-not (Test-Path "$packs\Пак с вирусом.zip")) { throw 'The file was removed without asking' }
Remove-Item $data -Recurse -Force
# Иначе шаг закончится кодом последней команды, а там была находка
exit 0
