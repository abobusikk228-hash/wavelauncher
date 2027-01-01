# Проверяет файл встроенным антивирусом Windows и показывает название находки, если она есть.
param([Parameter(Mandatory)][string]$File)
$tool = Join-Path $env:ProgramFiles 'Windows Defender\MpCmdRun.exe'
$path = (Resolve-Path $File).Path
& $tool -SignatureUpdate
Get-MpComputerStatus | Format-List AMServiceEnabled, AMProductVersion, AntivirusSignatureVersion, AntivirusSignatureLastUpdated
# С -DisableRemediation антивирус ничего не удаляет и не пропускает папки из списка исключений
& $tool -Scan -ScanType 3 -File $path -DisableRemediation
$code = $LASTEXITCODE
if ($code -ne 0) {
    Write-Host "::error::Microsoft Defender: exit code $code"
    exit 1
}
