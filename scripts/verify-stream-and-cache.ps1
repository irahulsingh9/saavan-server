param(
  [string] $BaseUrl = 'http://127.0.0.1:8081',
  [long] $TrackId = 1,
  [string] $StreamSecret = $env:SAAVAN_STREAM_SECRET
)
$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
$fails = 0

function Check($name, $ok, $detail) {
  if ($ok) { Write-Host "PASS  $name" -ForegroundColor Green }
  else { Write-Host "FAIL  $name :: $detail" -ForegroundColor Red; $script:fails++ }
}

function GetRaw($path, $headers = @{}) {
  try {
    $r = Invoke-WebRequest -Uri ($BaseUrl + $path) -Method Get -Headers $headers -UseBasicParsing -TimeoutSec 15
    return @{ code = [int]$r.StatusCode; headers = $r.Headers; body = $r.Content }
  } catch {
    $resp = $_.Exception.Response
    return @{ code = (if ($resp) { [int]$resp.StatusCode } else { 0 }); headers = (if ($resp) { $resp.Headers } else { @{} }); body = '' }
  }
}

# Cold-start probes and cache policy
$h = GetRaw '/health'
Check '/health returns 200' ($h.code -eq 200) "code=$($h.code)"
Check '/health no-store' ("$($h.headers['Cache-Control'])" -like '*no-store*') "cache=$($h.headers['Cache-Control'])"

# Retry /ready to simulate a cold start (up to 10 attempts x 1s)
$ready = $null
for ($i = 0; $i -lt 10; $i++) {
  $ready = GetRaw '/ready'
  if ($ready.code -eq 200) { break }
  Start-Sleep -Seconds 1
}
Check '/ready returns 200 after cold start' ($ready.code -eq 200) "code=$($ready.code)"
Check '/ready no-store' ("$($ready.headers['Cache-Control'])" -like '*no-store*') "cache=$($ready.headers['Cache-Control'])"

$index = GetRaw '/'
Check '/ no-store (dynamic content)' ("$($index.headers['Cache-Control'])" -like '*no-store*') "cache=$($index.headers['Cache-Control'])"

$asset = GetRaw '/assets/saavan_icon.png'
if ($asset.code -eq 200) {
  Check '/assets cached publicly' ("$($asset.headers['Cache-Control'])" -like '*public*') "cache=$($asset.headers['Cache-Control'])"
}

# Signed audio URL with Range support (uses local SAAVAN_STREAM_SECRET)
if ([string]::IsNullOrWhiteSpace($StreamSecret)) {
  Write-Host 'INFO  Set SAAVAN_STREAM_SECRET to also test signed audio Range requests.'
} else {
  $expires = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds() + 240
  $hmac = New-Object System.Security.Cryptography.HMACSHA256([Text.Encoding]::UTF8.GetBytes($StreamSecret))
  $sig = -join ($hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes("$TrackId`:$expires")) | ForEach-Object { $_.ToString('x2') })
  $path = "/music/stream/$TrackId`?expires=$expires&sig=$sig"

  $range = GetRaw $path @{ 'Range' = 'bytes=0-1023' }
  Check 'signed stream Range 206' ($range.code -eq 206) "code=$($range.code)"
  Check 'Content-Range header present' ("$($range.headers['Content-Range'])" -like 'bytes 0-1023/*') "content-range=$($range.headers['Content-Range'])"
  Check 'audio edge-cacheable' ("$($range.headers['Cache-Control'])" -like '*public*max-age*') "cache=$($range.headers['Cache-Control'])"

  $bad = GetRaw $path @{ 'Range' = 'bytes=9999999999-' }
  Check 'invalid Range returns 416' ($bad.code -eq 416) "code=$($bad.code)"
}

if ($fails -gt 0) { Write-Host "$fails check(s) FAILED" -ForegroundColor Red; exit 1 }
Write-Host 'All stream/cache checks passed.' -ForegroundColor Green
