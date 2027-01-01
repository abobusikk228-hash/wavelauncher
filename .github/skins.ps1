# Дополнение со скинами подключается к каждой игре, и если Java его не откроет, не откроется и игра.
# Папка с пробелом и буквами не из ASCII: на этой Windows они есть в кодировке системы, как русские на русской.
param([Parameter(Mandatory)][string]$File)
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:TEMP 'Jürgen Müller'
New-Item -ItemType Directory -Force $dir | Out-Null
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path $File).Path)
try { [IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry('agent/wave-skins.jar'), "$dir\wave-skins.jar", $true) } finally { $zip.Dispose() }
$all = @(Get-ChildItem "$env:APPDATA\Wavelauncher\java" -Recurse -Filter java.exe | ForEach-Object FullName)
$all += @($env:JAVA_HOME_8_X64, $env:JAVA_HOME_25_X64 | Where-Object { $_ } | ForEach-Object { "$_\bin\java.exe" })
if (-not $all) { throw 'No Java' }
foreach ($java in $all) {
    & $java "-javaagent:$dir\wave-skins.jar=http://127.0.0.1:9/1,0123456789abcdef0123456789abcdef" -version
    if ($LASTEXITCODE) { throw "$java did not start with the add-on" }
    Write-Host "${java}: works"
}
