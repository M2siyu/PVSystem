# Export linux/arm64 offline images to offline-images/ (Windows, Docker, network required).
# Usage (repo root):
#   .\scripts\export-arm64-offline.ps1
#   .\scripts\export-arm64-offline.ps1 -SkipAppBuild
# Intranet: copy offline-images/ (4 tar + manifest.json), docker-compose.yml, scripts/load-arm64-offline.sh
#           ./scripts/load-arm64-offline.sh && export PV_LAN_HOST=... && docker compose up -d --no-build --pull never
#           内网包无单独毕昇 tar（毕昇在 backend/Dockerfile 的 bisheng-base 阶段，已打入 backend 镜像）。

param(
    [switch]$SkipAppBuild
)

$ErrorActionPreference = "Stop"
$Platform = "linux/arm64"
$WantArch = "arm64"
$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$OutDir = Join-Path $Root "offline-images"

# 拷至内网 ARM 机的离线包（4 个 tar）；毕昇 JDK 在 backend/Dockerfile 多阶段内，无单独 tar
$IntranetDeployImages = @(
    @{ Image = "redis:7-alpine"; File = "redis-7-alpine.tar" },
    @{ Image = "zlmediakit/zlmediakit:master"; File = "zlmediakit-master.tar" },
    @{ Image = "pvsystem/backend:offline"; File = "pvsystem-backend-offline.tar" },
    @{ Image = "pvsystem/frontend:offline"; File = "pvsystem-frontend-offline.tar" }
)

$MirrorMap = @{
    "redis:7-alpine"               = "docker.m.daocloud.io/library/redis:7-alpine"
    "zlmediakit/zlmediakit:master" = "docker.m.daocloud.io/zlmediakit/zlmediakit:master"
    "oraclelinux:8"                = "docker.m.daocloud.io/library/oraclelinux:8"
    "node:16.20.2-alpine"          = "docker.m.daocloud.io/library/node:16-alpine"
    "nginx:alpine"                 = "docker.m.daocloud.io/library/nginx:alpine"
    "jrottenberg/ffmpeg:4.4-alpine" = "docker.m.daocloud.io/jrottenberg/ffmpeg:4.4-alpine"
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Test-ImagePresent([string]$Image) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "SilentlyContinue"
    docker image inspect $Image 2>$null | Out-Null
    $ok = $LASTEXITCODE -eq 0
    $ErrorActionPreference = $prev
    return $ok
}

function Get-ImageArch([string]$Image) {
    if (-not (Test-ImagePresent $Image)) { return $null }
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "SilentlyContinue"
    $arch = docker image inspect $Image --format "{{.Architecture}}" 2>$null
    $ErrorActionPreference = $prev
    if ($LASTEXITCODE -ne 0) { return $null }
    return $arch
}

function Assert-ImageArch([string]$Image) {
    $arch = Get-ImageArch $Image
    if ($arch -and $arch -ne $WantArch) {
        throw "Image $Image has arch=$arch, expected $WantArch. Run: docker rmi $Image then re-export."
    }
}

function Get-TarArch([string]$TarPath) {
    $tmp = Join-Path $env:TEMP ("pv-arch-" + [guid]::NewGuid().ToString("n").Substring(0, 8))
    New-Item -ItemType Directory -Force -Path $tmp | Out-Null
    try {
        tar -xf $TarPath -C $tmp manifest.json 2>$null
        if (-not (Test-Path "$tmp\manifest.json")) { return $null }
        $m = Get-Content "$tmp\manifest.json" -Raw | ConvertFrom-Json
        $cfg = $m[0].Config
        tar -xf $TarPath -C $tmp $cfg 2>$null
        return (Get-Content (Join-Path $tmp $cfg) -Raw | ConvertFrom-Json).architecture
    } finally {
        Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
    }
}

function Ensure-Buildx {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "SilentlyContinue"
    docker buildx inspect pv-arm64-offline 2>$null | Out-Null
    if ($LASTEXITCODE -ne 0) {
        Write-Host "==> Creating buildx builder pv-arm64-offline (ARM64 cross-build on Windows)"
        docker buildx create --name pv-arm64-offline --driver docker-container --use | Out-Null
        if ($LASTEXITCODE -ne 0) {
            Write-Host "    Fallback to default buildx"
            docker buildx use default | Out-Null
        }
    } else {
        docker buildx use pv-arm64-offline | Out-Null
    }
    $ErrorActionPreference = $prev
}

function Pull-Arm64Image([string]$Image) {
    if (Test-ImagePresent $Image) {
        $arch = Get-ImageArch $Image
        if ($arch -eq $WantArch) {
            Write-Host "    Already present: $Image ($arch)"
            return
        }
        Write-Host "    Wrong arch ($arch), re-pulling $Image"
    }

    docker pull --platform $Platform $Image 2>&1 | Out-Null
    if ($LASTEXITCODE -eq 0) {
        $arch = Get-ImageArch $Image
        if ($arch -eq $WantArch) { return }
    }

    if ($MirrorMap.ContainsKey($Image)) {
        $mirror = $MirrorMap[$Image]
        Write-Host "    Pull via mirror: $mirror"
        docker pull --platform $Platform $mirror
        if ($LASTEXITCODE -ne 0) { throw "Pull failed: $Image (mirror $mirror)" }
        docker tag $mirror $Image
        Assert-ImageArch $Image
        return
    }

    throw "Pull failed: $Image (configure Docker registry-mirrors or check network)"
}

function Save-DeployImage($Entry) {
    Assert-ImageArch $Entry.Image
    $tar = Join-Path $OutDir $Entry.File
    Write-Host "    Save $($Entry.Image) -> $($Entry.File)"
    docker save -o $tar $Entry.Image
    if ($LASTEXITCODE -ne 0) { throw "docker save failed: $($Entry.Image)" }
    $tarArch = Get-TarArch $tar
    if ($tarArch -ne $WantArch) {
        throw "$($Entry.File) arch=$tarArch, expected $WantArch"
    }
}

function Invoke-DockerQuiet([string[]]$DockerArgs) {
    # 避免 $ErrorActionPreference=Stop 时 docker 写 stderr 导致脚本终止
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & docker @DockerArgs 2>&1 | Out-Null
        return $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Restore-LocalDevDependencyImages {
    $serverArch = $null
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "SilentlyContinue"
    $serverArch = docker version --format "{{.Server.Arch}}" 2>$null
    $ErrorActionPreference = $prev
    if ($serverArch -ne "amd64") {
        Write-Host "==> Skip restoring amd64 redis/zlm (Docker server arch=$serverArch)"
        return
    }
    # 与 dev-docker-deps.bat 一致走镜像站；导出后 redis/zlm 标签常为 arm64，需拉回 amd64 供本机 IDEA 开发
    $pairs = @(
        @{ Mirror = "docker.m.daocloud.io/library/redis:7-alpine"; Target = "redis:7-alpine" },
        @{ Mirror = "docker.m.daocloud.io/zlmediakit/zlmediakit:master"; Target = "zlmediakit/zlmediakit:master" }
    )
    Write-Host "==> Restore linux/amd64 redis/zlm for local dev (optional; export already succeeded)"
    foreach ($p in $pairs) {
        $target = $p.Target
        Write-Host "    $target"
        $arch = Get-ImageArch $target
        if ($arch -eq "amd64") {
            Write-Host "    Already amd64, skip pull"
            continue
        }
        $code = Invoke-DockerQuiet @("pull", "--platform", "linux/amd64", $p.Mirror)
        if ($code -eq 0) {
            Invoke-DockerQuiet @("tag", $p.Mirror, $target) | Out-Null
            continue
        }
        Write-Host "    Warning: pull amd64 failed for $target (exit $code) — run scripts\dev-docker-deps.bat before local dev" -ForegroundColor Yellow
    }
}

function Verify-Package {
    Write-Host "==> Verify intranet package arch ($WantArch), 4 tar ..."
    foreach ($entry in $IntranetDeployImages) {
        $tar = Join-Path $OutDir $entry.File
        if (-not (Test-Path $tar)) { throw "Missing $tar" }
        $arch = Get-TarArch $tar
        if ($arch -ne $WantArch) { throw "$($entry.File) arch=$arch" }
        Write-Host "    OK $($entry.File)"
    }
}

Write-Host "==> PVSystem ARM64 offline export (platform $Platform)"
Ensure-Buildx

Write-Host "==> Pull ARM64 base images ..."
foreach ($img in @("redis:7-alpine", "zlmediakit/zlmediakit:master")) {
    Write-Host "    $img"
    Pull-Arm64Image $img
}

if (-not $SkipAppBuild) {
    Write-Host "==> Build app images (backend/Dockerfile: Bisheng + Maven; frontend: npm) ..."
    $prevPlatform = $env:DOCKER_DEFAULT_PLATFORM
    $prevComposeBuild = $env:COMPOSE_DOCKER_CLI_BUILD
    $prevBuildKit = $env:DOCKER_BUILDKIT
    $env:DOCKER_DEFAULT_PLATFORM = $Platform
    $env:COMPOSE_DOCKER_CLI_BUILD = "1"
    $env:DOCKER_BUILDKIT = "1"
    Push-Location $Root
    try {
        docker compose build backend frontend
        if ($LASTEXITCODE -ne 0) { throw "docker compose build failed" }
    } finally {
        Pop-Location
        if ($null -ne $prevPlatform) { $env:DOCKER_DEFAULT_PLATFORM = $prevPlatform }
        else { Remove-Item Env:DOCKER_DEFAULT_PLATFORM -ErrorAction SilentlyContinue }
        if ($null -ne $prevComposeBuild) { $env:COMPOSE_DOCKER_CLI_BUILD = $prevComposeBuild }
        else { Remove-Item Env:COMPOSE_DOCKER_CLI_BUILD -ErrorAction SilentlyContinue }
        if ($null -ne $prevBuildKit) { $env:DOCKER_BUILDKIT = $prevBuildKit }
        else { Remove-Item Env:DOCKER_BUILDKIT -ErrorAction SilentlyContinue }
    }
    foreach ($entry in $IntranetDeployImages) {
        if ($entry.Image -match "^pvsystem/(backend|frontend):") {
            Assert-ImageArch $entry.Image
        }
    }
} else {
    Write-Host "==> Skip app build (-SkipAppBuild)"
    foreach ($entry in $IntranetDeployImages) {
        if ($entry.Image -match "^pvsystem/") {
            if (-not (Test-ImagePresent $entry.Image)) {
                throw "Missing image $($entry.Image)"
            }
            Assert-ImageArch $entry.Image
        }
    }
}

Write-Host "==> Save intranet package (4 tar) to $OutDir ..."
foreach ($entry in $IntranetDeployImages) {
    if (-not (Test-ImagePresent $entry.Image)) {
        throw "Missing image: $($entry.Image)"
    }
    Save-DeployImage $entry
}

Verify-Package

$manifestImages = foreach ($e in $IntranetDeployImages) {
    @{ image = $e.Image; file = $e.File; platform = $Platform }
}
@{
    exportedAt        = (Get-Date -Format "o")
    platform          = $Platform
    packageTarCount   = 4
    backendDockerfile = "backend/Dockerfile (bisheng-base + build + runtime stages)"
    offlineDeploy     = "load images then: docker compose up -d --no-build --pull never"
    images            = $manifestImages
} | ConvertTo-Json -Depth 6 | ForEach-Object {
    $manifestPath = Join-Path $OutDir "manifest.json"
    $utf8NoBom = New-Object System.Text.UTF8Encoding $false
    [System.IO.File]::WriteAllText($manifestPath, $_, $utf8NoBom)
}

$keep = $IntranetDeployImages | ForEach-Object { $_.File }
Get-ChildItem $OutDir -Filter "*.tar" -ErrorAction SilentlyContinue | ForEach-Object {
    if ($keep -notcontains $_.Name) {
        Write-Host "    Remove obsolete $($_.Name)"
        Remove-Item $_.FullName -Force
    }
}

Write-Host ""
Write-Host "==> Offline package ready (4 tar + manifest.json in offline-images/)"

try {
    Restore-LocalDevDependencyImages
} catch {
    Write-Host "    Warning: restore amd64 redis/zlm failed: $_" -ForegroundColor Yellow
    Write-Host "    Run scripts\dev-docker-deps.bat before local IDEA dev." -ForegroundColor Yellow
}

Write-Host ""
Write-Host "Done. Copy to intranet ARM server (4 tar + manifest.json):"
Write-Host "  offline-images/  docker-compose.yml  scripts/load-arm64-offline.sh"
Write-Host "On intranet:"
Write-Host "  chmod +x scripts/load-arm64-offline.sh"
Write-Host "  ./scripts/load-arm64-offline.sh"
Write-Host "  export PV_LAN_HOST=192.168.x.x"
Write-Host "  docker compose up -d --no-build --pull never"
