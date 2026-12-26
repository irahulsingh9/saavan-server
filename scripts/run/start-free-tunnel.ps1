param(
    [string]$LocalUrl = "http://127.0.0.1:8081"
)

$ErrorActionPreference = "Stop"

$cloudflared = Join-Path $env:USERPROFILE "tools\cloudflared\cloudflared.exe"
if (-not (Test-Path $cloudflared)) {
    New-Item -ItemType Directory -Force (Split-Path $cloudflared) | Out-Null
    $download = "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-windows-amd64.exe"
    Write-Host "Downloading cloudflared (free tunnel client)..."
    Invoke-WebRequest -Uri $download -OutFile $cloudflared
}

try {
    $health = Invoke-WebRequest -UseBasicParsing -Uri "$LocalUrl/health" -TimeoutSec 5
    Write-Host "Local server is up: $($health.Content)"
} catch {
    Write-Host "Warning: local server not reachable at $LocalUrl. Start it first:"
    Write-Host "  `$env:SPRING_PROFILES_ACTIVE='dev'; `$env:SAAVAN_SMS_SHOW_OTP='true'; mvn -pl server-spring spring-boot:run"
}

Write-Host ""
Write-Host "Starting free HTTPS tunnel. No account and no domain needed."
Write-Host "Copy the https://....trycloudflare.com link below into the Saavan app."
Write-Host "Keep this window open. The link changes every time you restart the script."
Write-Host ""

& $cloudflared tunnel --no-autoupdate --url $LocalUrl
