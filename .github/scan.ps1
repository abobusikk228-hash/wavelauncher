# Проверяет файл встроенным антивирусом Windows и показывает название находки, если она есть.
param([Parameter(Mandatory)][string]$File)
$tool = Join-Path $env:ProgramFiles 'Windows Defender\MpCmdRun.exe'
$path = (Resolve-Path $File).Path
# На свежей машине антивирус может как раз обновлять сам себя и не отвечать (0x80070652): ждём, пока закончит
foreach ($try in 1..8) {
    & $tool -SignatureUpdate
    if ($LASTEXITCODE -eq 0) { break }
    Start-Sleep -Seconds 15
}
try {
    Get-MpComputerStatus | Format-List AMServiceEnabled, AMProductVersion, AntivirusSignatureVersion, AntivirusSignatureLastUpdated
} catch {
    Write-Host "::warning::Microsoft Defender did not report its status: $_"
}
# С -DisableRemediation антивирус ничего не удаляет и не пропускает папки из списка исключений.
# Повторяем, только если проверка не состоялась; находка ошибкой с hr не бывает
foreach ($try in 1..4) {
    $out = & $tool -Scan -ScanType 3 -File $path -DisableRemediation | Out-String
    $code = $LASTEXITCODE
    Write-Host $out
    if ($code -eq 0 -or $out -match 'Threat' -or $out -notmatch 'hr\s*=') { break }
    Start-Sleep -Seconds 20
}
if ($code -ne 0 -or $out -notmatch 'found no threats') {
    Write-Host "::error::Microsoft Defender: exit code $code"
    exit 1
}
