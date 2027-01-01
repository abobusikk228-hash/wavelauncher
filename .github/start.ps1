# Первый запуск на чистой Windows: программа скачивает Java и открывает окно лаунчера.
param([Parameter(Mandatory)][string]$File)
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
function Save-Screen {
    $area = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
    $picture = New-Object System.Drawing.Bitmap $area.Width, $area.Height
    $canvas = [System.Drawing.Graphics]::FromImage($picture)
    $canvas.CopyFromScreen($area.Location, [System.Drawing.Point]::Empty, $area.Size)
    $picture.Save((Join-Path (Get-Location) 'screen.png'))
}
$program = Start-Process (Resolve-Path $File).Path -PassThru
$window = $null
for ($i = 0; $i -lt 240 -and -not $window; $i++) {
    Start-Sleep 1
    $window = Get-Process javaw -ErrorAction SilentlyContinue | Where-Object MainWindowTitle -eq 'Wavelauncher'
}
Start-Sleep 4
Save-Screen
if (-not $window) {
    Write-Host '::error::The launcher window did not open'
    Get-Process | Where-Object MainWindowTitle | Format-Table Name, MainWindowTitle
    exit 1
}
Write-Host "The window opened after $i s"
$window | Stop-Process
