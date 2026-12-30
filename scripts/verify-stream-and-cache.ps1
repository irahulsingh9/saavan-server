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

Add-Type -AssemblyName System.Net.Http
$httpClient = [System.Net.Http.HttpClient]::new()
$httpClient.Timeout = [TimeSpan]::FromSeconds(15)

function GetRaw($path, $range = '') {
  $req = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::Get, ($BaseUrl + $path))
  if ($range) { $req.Headers.TryAddWithoutValidation('Range', $range) | Out-Null }
  $resp = $httpClient.SendAsync($req).Result
  $hdrs = @{}
  foreach ($h in $resp.Headers) {
    $key = if ($hdrs.ContainsKey($h.Key)) { $h.Key + '-resp' } else { $h.Key }
    $hdrs[$key] = ($h.Value -join ', ')
  }
  foreach ($h in $resp.Content.Headers) {
    $key = if ($hdrs.ContainsKey($h.Key)) { $h.Key + '-content' } else { $h.Key }
    $hdrs[$key] = ($h.Value -join ', ')
  }
  return @{ code = [int]$resp.StatusCode; headers = $hdrs; body = $resp.Content.ReadAsStringAsync().Result }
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
  $hmac = [System.Security.Cryptography.HMACSHA256]::new([Text.Encoding]::UTF8.GetBytes($StreamSecret))
  $sig = -join ($hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes("$TrackId`:$expires")) | ForEach-Object { $_.ToString('x2') })
  $path = "/music/stream/$TrackId`?expires=$expires&sig=$sig"

  $range = GetRaw $path 'bytes=0-1023'
  Check 'signed stream Range 206' ($range.code -eq 206) "code=$($range.code)"
  Check 'Content-Range header present' ("$($range.headers['Content-Range'])" -like 'bytes 0-1023/*') "content-range=$($range.headers['Content-Range'])"
  Check 'audio edge-cacheable' ("$($range.headers['Cache-Control'])" -like '*public*max-age*') "cache=$($range.headers['Cache-Control'])"

  $bad = GetRaw $path 'bytes=9999999999-'
  Check 'invalid Range returns 416' ($bad.code -eq 416) "code=$($bad.code)"
}

if ($fails -gt 0) { Write-Host "$fails check(s) FAILED" -ForegroundColor Red; exit 1 }
Write-Host 'All stream/cache checks passed.' -ForegroundColor Green
