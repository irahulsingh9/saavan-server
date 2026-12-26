param(
    [string]$LocalUrl = "http://127.0.0.1:8081"
)

$ErrorActionPreference = "Stop"

# Step 1: start the server in its own window if it is not already up.
$up = $false
try {
    $health = Invoke-WebRequest -UseBasicParsing -Uri "$LocalUrl/health" -TimeoutSec 3
    $up = $true
    Write-Host "Server is already running: $($health.Content)"
} catch {
    Write-Host "Starting Saavan server in a new window..."
    Start-Process powershell.exe -ArgumentList "-NoExit", "-ExecutionPolicy", "Bypass", "-File", "`"$PSScriptRoot\run-server.ps1`""
    for ($i = 0; $i -lt 60; $i++) {
        Start-Sleep -Seconds 2
        try {
            $health = Invoke-WebRequest -UseBasicParsing -Uri "$LocalUrl/health" -TimeoutSec 3
            $up = $true
            Write-Host "Server is up: $($health.Content)"
            break
        } catch { }
    }
}

if (-not $up) {
    Write-Host "Server did not start in 2 minutes. Check the server window for errors."
    exit 1
}

# Step 2: open the free HTTPS tunnel and show the link.
& (Join-Path $PSScriptRoot "start-free-tunnel.ps1") -LocalUrl $LocalUrl
