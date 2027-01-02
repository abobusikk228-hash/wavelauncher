# Лаунчер просит Windows запускать игру на мощной видеокарте, но не спорит с тем, что человек выбрал сам.
param([Parameter(Mandatory)][string]$File)
$ErrorActionPreference = 'Stop'
$jar = (Resolve-Path $File).Path
$work = Join-Path ([IO.Path]::GetTempPath()) "card-$PID"
& "$env:JAVA_HOME_21_X64\bin\javac.exe" -encoding UTF-8 -cp $jar -d "$work\classes" "$PSScriptRoot\Card.java"
if ($LASTEXITCODE) { throw 'Card.java did not compile' }
$key = 'HKCU:\Software\Microsoft\DirectX\UserGpuPreferences'
# Буквы не из кодировки Windows тоже должны дойти до реестра целыми
$home_ = "$work\Игры $([char]0x017D)"
$first = "$home_\java\first\bin\javaw.exe"
$second = "$home_\java\second\bin\javaw.exe"
$foreign = "$work\elsewhere\bin\javaw.exe"
New-Item -ItemType Directory -Force "$home_\java\first", "$home_\java\second" | Out-Null

function Invoke-Card([string[]]$What, [int]$Code = 0) {
    # Параметры с такими буквами Java в Windows читает неверно, поэтому через файл
    $list = "$work\args.txt"
    $line = @("-Dwave.home=$home_", '-cp', "$jar;$work\classes", 'wave.core.Card') + $What | ForEach-Object { '"' + $_.Replace('\', '\\') + '"' }
    [IO.File]::WriteAllLines($list, $line)
    $out = & "$env:JAVA_HOME_21_X64\bin\java.exe" '-Dfile.encoding=UTF-8' '-Dsun.jnu.encoding=UTF-8' "@$list" 2>&1
    if ($LASTEXITCODE -ne $Code -or $out) { throw "$What failed with ${LASTEXITCODE}: $out" }
}
function Get-Choice([string]$Java) {
    if (-not (Test-Path $key)) { return $null }
    (Get-Item -LiteralPath $key).GetValue($Java)
}

# Список видеокарт читается без прав администратора. На сервере GitHub настоящей нет ни одной
$class = 'HKLM\SYSTEM\CurrentControlSet\Control\Class\{4d36e968-e325-11ce-bfc1-08002be10318}'
$list = (& reg.exe query $class /s /v MatchingDeviceId 2>$null) -join "`n"
Write-Host "Adapters, code ${LASTEXITCODE}:`n$list"
if ($list -notmatch 'MatchingDeviceId\s+REG_SZ\s+\S') { throw 'The list of graphics cards looks different' }
Invoke-Card worth 10
Invoke-Card count, 'x PCI\VEN_10DE&DEV_1C8C&SUBSYS_11 y pci\ven_8086&dev_3e9b z root\virtual pci\ven_10de&dev_1c8c&rev_a1' 12

# Включает просьбу только человек: без неё в реестр ничего не пишется
Invoke-Card quiet, $first
if (Get-Choice $first) { throw 'Written without being asked' }
Invoke-Card prefer, $first
if ((Get-Choice $first) -ne 'GpuPreference=2;') { Get-Item $key | Out-String | Write-Host; throw "Not asked: $(Get-Choice $first)" }
Set-ItemProperty -LiteralPath $key -Name $second -Value 'GpuPreference=1;'
Invoke-Card prefer, $second
if ((Get-Choice $second) -ne 'GpuPreference=1;') { throw 'The choice of the person was changed' }
# Такую же запись человек мог сделать и сам: её лаунчер потом не убирает
$own = "$home_\java\own\bin\javaw.exe"
Set-ItemProperty -LiteralPath $key -Name $own -Value 'GpuPreference=2;'
Invoke-Card prefer, $own
Invoke-Card prefer, $foreign
if (Get-Choice $foreign) { throw 'A foreign Java was touched' }
Set-ItemProperty -LiteralPath $key -Name $foreign -Value 'GpuPreference=1;'
Invoke-Card forget
if (Get-Choice $first) { throw 'The request is still there' }
if ((Get-Choice $foreign) -ne 'GpuPreference=1;' -or (Get-Choice $second) -ne 'GpuPreference=1;' -or (Get-Choice $own) -ne 'GpuPreference=2;') { throw 'A foreign record was removed' }
$foreign, $second, $own | ForEach-Object { Remove-ItemProperty -LiteralPath $key -Name $_ }
Remove-Item -LiteralPath $work -Recurse -Force
Write-Host 'Graphics card: asked, respected and forgotten'
