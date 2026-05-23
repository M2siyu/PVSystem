# 校验 offline-images/ 内网包（固定 4 个 arm64 tar + manifest.json；不含毕昇基础 tar）
# 用法（仓库根目录，export 之后）: .\scripts\verify-arm64-offline.ps1

param([string]$ExpectArch = "arm64")

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$OutDir = Join-Path $Root "offline-images"
$manifestPath = Join-Path $OutDir "manifest.json"

$IntranetTars = @(
    "redis-7-alpine.tar",
    "zlmediakit-master.tar",
    "pvsystem-backend-offline.tar",
    "pvsystem-frontend-offline.tar"
)
$BishengTar = "pvsystem-bisheng-jdk11-11.tar"

function Get-TarArch([string]$TarPath) {
    $tmp = Join-Path $env:TEMP ("pv-v-" + [guid]::NewGuid().ToString("n").Substring(0, 8))
    New-Item -ItemType Directory -Force -Path $tmp | Out-Null
    try {
        tar -xf $TarPath -C $tmp manifest.json 2>$null
        $m = Get-Content "$tmp\manifest.json" -Raw | ConvertFrom-Json
        $cfg = $m[0].Config
        tar -xf $TarPath -C $tmp $cfg 2>$null
        return (Get-Content (Join-Path $tmp $cfg) -Raw | ConvertFrom-Json).architecture
    } finally {
        Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
    }
}

if (-not (Test-Path $manifestPath)) {
    throw "Missing $manifestPath. Run .\scripts\export-arm64-offline.ps1 first."
}

$m = Get-Content $manifestPath -Raw | ConvertFrom-Json
Write-Host "manifest: platform=$($m.platform) packageTarCount=$($m.packageTarCount) exportedAt=$($m.exportedAt)"

if ($m.packageTarCount -and [int]$m.packageTarCount -ne 4) {
    throw "manifest packageTarCount=$($m.packageTarCount), expected 4."
}

$manifestFiles = @($m.images | ForEach-Object { $_.file })
if ($manifestFiles -contains $BishengTar) {
    throw "manifest still lists $BishengTar. Re-run .\scripts\export-arm64-offline.ps1 (intranet package is 4 tar only)."
}

$expectedSet = [System.Collections.Generic.HashSet[string]]::new([string[]]$IntranetTars)
$manifestSet = [System.Collections.Generic.HashSet[string]]::new([string[]]$manifestFiles)
if (-not $manifestSet.SetEquals($expectedSet)) {
    $missing = $IntranetTars | Where-Object { $_ -notin $manifestFiles }
    $extra = $manifestFiles | Where-Object { $_ -notin $IntranetTars }
    $parts = @("manifest images list does not match required 4 intranet tar files.")
    if ($missing) { $parts += "Missing in manifest: $($missing -join ', ')" }
    if ($extra) { $parts += "Extra in manifest: $($extra -join ', ')" }
    throw ($parts -join " ")
}

$allTars = Get-ChildItem $OutDir -Filter "*.tar" -ErrorAction SilentlyContinue
if (-not $allTars) {
    throw "No .tar files in $OutDir. Run .\scripts\export-arm64-offline.ps1 first."
}

$onDisk = @($allTars | ForEach-Object { $_.Name })
if ($onDisk -contains $BishengTar) {
    throw "Found obsolete $BishengTar in $OutDir. Remove it or re-run export (bisheng is embedded in backend image)."
}

$missingOnDisk = $IntranetTars | Where-Object { $_ -notin $onDisk }
if ($missingOnDisk) {
    throw "Missing tar on disk: $($missingOnDisk -join ', ')"
}

$extraOnDisk = $onDisk | Where-Object { $_ -notin $IntranetTars }
if ($extraOnDisk) {
    throw "Unexpected tar in $OutDir : $($extraOnDisk -join ', ')"
}

$failed = $false
Write-Host "==> Verify 4 intranet tar files (arch $ExpectArch) ..."
foreach ($name in $IntranetTars) {
    $path = Join-Path $OutDir $name
    $arch = Get-TarArch $path
    $ok = ($arch -eq $ExpectArch)
    if (-not $ok) { $failed = $true }
    $mark = if ($ok) { "OK" } else { "FAIL" }
    Write-Host ("{0,-42} arch={1} {2}" -f $name, $arch, $mark)
}

if ($failed) { throw "Offline package verification failed." }
Write-Host "Verification passed (4 tar intranet package, no bisheng base tar)."
