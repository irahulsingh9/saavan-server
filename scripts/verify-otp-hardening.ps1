param(
  [string] $BaseUrl = 'http://127.0.0.1:8081',
  [string] $LogPath = "$env:TEMP\saavan-local-server.log"
)
$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
$fails = 0

function Check($name, $ok, $detail) {
  if ($ok) { Write-Host "PASS  $name" -ForegroundColor Green }
  else { Write-Host "FAIL  $name :: $detail" -ForegroundColor Red; $script:fails++ }
}

function PostJson($path, $obj, $device) {
  try {
    $r = Invoke-WebRequest -Uri ($BaseUrl + $path) -Method Post `
      -Headers @{ 'X-Device-Id' = $device } -ContentType 'application/json' `
      -Body ($obj | ConvertTo-Json -Compress) -UseBasicParsing -TimeoutSec 15
    return @{ code = [int]$r.StatusCode; body = $r.Content; cache = $r.Headers['Cache-Control'] }
  } catch {
    $resp = $_.Exception.Response
    $code = if ($resp) { [int]$resp.StatusCode } else { 0 }
    $body = ''
    if ($resp) {
      $reader = New-Object System.IO.StreamReader($resp.GetResponseStream())
      $body = $reader.ReadToEnd()
    }
    return @{ code = $code; body = $body; cache = if ($resp) { $resp.Headers['Cache-Control'] } else { '' } }
  }
}

function NewPhone { '+91' + (Get-Random -Minimum 6000000000 -Maximum 9999999999) }

Write-Host "OTP hardening check against $BaseUrl"

# 1. Request + 60s resend cooldown + no-store cache header.
$phone = NewPhone
$device = 'verify-' + [guid]::NewGuid().ToString('N').Substring(0, 12)
$r1 = PostJson '/auth/otp/request' @{ phone = $phone } $device
Check 'OTP request succeeds' ($r1.code -eq 200) "code=$($r1.code) body=$($r1.body)"
Check 'auth response no-store' ("$($r1.cache)" -like '*no-store*') "Cache-Control=$($r1.cache)"
$r2 = PostJson '/auth/otp/request' @{ phone = $phone } $device
Check 'immediate resend cooldown (409)' ($r2.code -eq 409) "code=$($r2.code) body=$($r2.body)"

# 2. Request flood from one device across distinct phones: device limit is 10 / 10 min.
$floodDevice = 'flood-' + [guid]::NewGuid().ToString('N').Substring(0, 12)
$floodCodes = @()
for ($i = 1; $i -le 11; $i++) {
  $r = PostJson '/auth/otp/request' @{ phone = (NewPhone) } $floodDevice
  $floodCodes += $r.code
}
Check 'OTP device flood blocked (429)' ($floodCodes[-1] -eq 429) ("codes=" + ($floodCodes -join ','))

# 3. Verify brute force: 5 wrong OTPs hit the per-request attempt limit (409); more hits rate limit (429).
$bfPhone = NewPhone
$bfDevice = 'bf-' + [guid]::NewGuid().ToString('N').Substring(0, 12)
$init = PostJson '/auth/otp/request' @{ phone = $bfPhone } $bfDevice
Check 'brute-force setup OTP request' ($init.code -eq 200) "code=$($init.code) body=$($init.body)"
$bfCodes = @()
for ($i = 1; $i -le 12; $i++) {
  $wrong = ('{0:D6}' -f ((100000 + $i * 11111) % 1000000))
  $r = PostJson '/auth/otp/verify' @{ phone = $bfPhone; otp = $wrong } $bfDevice
  $bfCodes += $r.code
  if ($r.code -eq 429 -or $r.code -eq 409) { break }
}
$last = $bfCodes[-1]
Check 'OTP brute force blocked (429/409)' ($last -eq 429 -or $last -eq 409) ("codes=" + ($bfCodes -join ','))

# 4. Optional one-time-use / replay check using the OTP printed by ConsoleSmsSender in the local log.
if (Test-Path $LogPath) {
  $mask = $phone.Substring($phone.Length - 4)
  $line = Get-Content -LiteralPath $LogPath -Tail 200 |
    Where-Object { $_ -match "\[SMS->\*\*\*\*$mask\] Your Saavan OTP is ([0-9]{6})" } |
    Select-Object -Last 1
  if ($line -and $line -match 'Your Saavan OTP is ([0-9]{6})') {
    $otp = $Matches[1]
    $ok = PostJson '/auth/otp/verify' @{ phone = $phone; otp = $otp; requestId = $r1.body | ConvertFrom-Json | Select-Object -ExpandProperty requestId } $device
    Check 'valid OTP succeeds (200)' ($ok.code -eq 200) "code=$($ok.code) body=$($ok.body)"
    $replay = PostJson '/auth/otp/verify' @{ phone = $phone; otp = $otp } $device
    Check 'OTP replay blocked (409/429)' ($replay.code -eq 409 -or $replay.code -eq 429) "code=$($replay.code) body=$($replay.body)"
  } else {
    Write-Host 'INFO  No console OTP line found for the first test phone; skipped replay check.'
  }
}

if ($fails -gt 0) { Write-Host "$fails check(s) FAILED" -ForegroundColor Red; exit 1 }
Write-Host 'All OTP hardening checks passed.' -ForegroundColor Green
