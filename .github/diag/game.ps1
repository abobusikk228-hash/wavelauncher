param([string]$Exe, [string]$Name, [string]$Version)
function Say($t) { Write-Host "::notice::$($t -replace "`r?`n", ' // ')" }
$root = "C:\Users\$Name\AppData"
New-Item -ItemType Directory -Force "$root\Roaming", "$root\Local\Temp" | Out-Null
$env:APPDATA = "$root\Roaming"; $env:TEMP = $env:TMP = "$root\Local\Temp"
Start-Process (Resolve-Path $Exe).Path
for ($i = 0; $i -lt 120; $i++) { Start-Sleep 1; $w = Get-Process javaw -ErrorAction SilentlyContinue | Where-Object MainWindowTitle -eq 'Wavelauncher'; if ($w) { break } }
if (-not $w) { Say "[$Name] no window"; exit 1 }
$w | Stop-Process; $w.WaitForExit()
$data = (Get-Item "$env:ProgramData\Wavelauncher-*", "$env:APPDATA\Wavelauncher" -ErrorAction SilentlyContinue | Where-Object { Test-Path "$_\java" } | Select-Object -First 1).FullName
if ($data -match 'ProgramData') { $env:TEMP = $env:TMP = "$data\temp" }
$java = "$data\java\java-runtime-epsilon\bin\java.exe"
$jar = (Get-Item "$data\launcher\Wavelauncher-*.jar").FullName
& $java "-Dwave.home=$data" -jar $jar --create game $Version *> create.txt
$p = Start-Process $java -ArgumentList "-Dwave.home=$data", '-jar', $jar, '--launch', 'game', '--nick', 'Tester' -RedirectStandardOutput out.txt -RedirectStandardError err.txt -PassThru -NoNewWindow
if (-not $p.WaitForExit(240000)) { Say "[$Name $Version] still running after 240 s" }
Say "[$Name $Version] $data; create: $((Get-Content create.txt -Tail 2) -join ' // ')"
$all = @(Get-Content out.txt, err.txt -Encoding utf8)
Say "[$Name $Version] lines: $($all.Count); $(($all | Select-String 'UnsatisfiedLink|LWJGL|GLFW|OpenGL|Setting user|Failed to|Could not|Reason|Pixel format|\?\?\?' | Select-Object -First 14) -join ' // ')"
Say "[$Name $Version] end: $(($all | Select-Object -Last 8) -join ' // ')"
Get-Process java, javaw -ErrorAction SilentlyContinue | Stop-Process -Force
