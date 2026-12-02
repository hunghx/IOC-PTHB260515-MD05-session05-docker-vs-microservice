# Build tuan tu tung service (tranh tai thu vien dong thoi gay loi TLS handshake)
$ErrorActionPreference = 'Stop'
$env:DOCKER_BUILDKIT = '1'
Set-Location $PSScriptRoot
foreach ($s in 'eureka-server','course-service','order-service','enrollment-service','api-gateway') {
    Write-Host "=== Building $s ===" -ForegroundColor Cyan
    $ok = $false
    for ($i = 1; $i -le 3 -and -not $ok; $i++) {
        docker build -t "elearning/${s}:latest" ".\$s"
        if ($LASTEXITCODE -eq 0) { $ok = $true } else { Write-Host "Retry $i for $s..." -ForegroundColor Yellow }
    }
    if (-not $ok) { throw "Build failed: $s" }
}
Write-Host "All images built. Run: docker compose up -d" -ForegroundColor Green
