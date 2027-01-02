# Ключи входа лежат на диске зашифрованными средствами Windows. Запускать после start.ps1: Java к этому времени уже скачана.
param([Parameter(Mandatory)][string]$File)
$ErrorActionPreference = 'Stop'
$jar = (Resolve-Path $File).Path
$java = Get-ChildItem "$env:APPDATA\Wavelauncher\java" -Recurse -Filter java.exe | Select-Object -First 1 -ExpandProperty FullName
if (-not $java) { throw 'No Java' }
$work = Join-Path ([IO.Path]::GetTempPath()) "keys-$PID"
& "$env:JAVA_HOME_21_X64\bin\javac.exe" -encoding UTF-8 -cp $jar -d "$work\classes" "$PSScriptRoot\Keys.java"
if ($LASTEXITCODE) { throw 'Keys.java did not compile' }

function Test-Keys([string]$With, [string]$What) {
    & $With "-Dwave.home=$work\data" '--enable-native-access=ALL-UNNAMED' -cp "$jar;$work\classes" wave.core.Keys $What
    if ($LASTEXITCODE) { throw "${What}: failed" }
}
Test-Keys $java check
Test-Keys $java read
Test-Keys "$env:JAVA_HOME_21_X64\bin\java.exe" old
Test-Keys $java read

# Это и правда шифр Windows: она сама его открывает
Add-Type -AssemblyName System.Security
$sealed = (Get-Content "$work\data\accounts.json" -Raw | ConvertFrom-Json)[0].keys
$open = [Security.Cryptography.ProtectedData]::Unprotect([Convert]::FromBase64String($sealed.Substring(6)), $null, 'CurrentUser')
if ([Text.Encoding]::UTF8.GetString($open) -notmatch 'SECRET-TOKEN-1') { throw 'Windows opened something else' }
Remove-Item $work -Recurse -Force
