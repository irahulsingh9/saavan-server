param(
  [string] $BaseUrl = 'http://127.0.0.1:8081',
  [string] $Otp = ''
)
$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
$phone = '+91' + (Get-Random -Minimum 6000000000 -Maximum 9999999999)
$device = 'verify-' + [guid]::NewGuid().ToString('N').Substring(0, 12)
$fails = 0

function Check($name, $ok, $detail) {
  if ($ok) { Write-Host "PASS  $name" -ForegroundColor Green }
  else { Write-Host "FAIL  $name :: $detail" -ForegroundColor Red; $script:fails++ }
}

function PostJson($path, $obj) {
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

Write-Host "OTP hardening check against $BaseUrl (test phone: $phone)"

# 1. Request flood: phone limit is 5 / 10 min; 6th request must be 429.
$codes = @()
for ($i = 1; $i -le 6; $i++) {
  $r = PostJson '/auth/otp/request' @{ phone = $phone }
  $codes += $r.code
  if ($r.code -ne 200 -and $r.code -ne 429) { Check 'request unexpected status' $false "attempt $i => $($r.code) $($r.body)"; break }
  if ($r.cache) { Check 'auth response no-store' ($r.cache -like '*no-store*') "Cache-Control=$($r.cache)"; break }
}
Check 'OTP request flood blocked (429)' ($codes.Count -eq 6 -and $codes[5] -eq 429) ("codes=" + ($codes -join ','))

# 2. Verify brute force: wrong OTPs must hit attempt limit or verify rate limit (429/409).
$verifyCodes = @()
for ($i = 1; $i -le 12; $i++) {
  $wrong = ('{0:D6}' -f ((100000 + $i * 11111) % 1000000))
  $r = PostJson '/auth/otp/verify' @{ phone = $phone; otp = $wrong }
  $verifyCodes += $r.code
  if ($r.code -eq 429 -or $r.code -eq 409) { break }
}
$last = $verifyCodes[-1]
Check 'OTP brute force blocked (429/409)' ($last -eq 429 -or $last -eq 409) ("codes=" + ($verifyCodes -join ','))

# 3. Optional replay check: provide the real OTP from local server console (SAAVAN_SMS_SHOW_OTP=true).
if ($Otp -match '^[0-9]{6}$') {
  $r1 = PostJson '/auth/otp/verify' @{ phone = $phone; otp = $Otp }
  Check 'valid OTP succeeds' ($r1.code -eq 200) "code=$($r1.code) body=$($r1.body)"
  $r2 = PostJson '/auth/otp/verify' @{ phone = $phone; otp = $Otp }
  Check 'replay blocked (409)' ($r2.code -eq 409 -or $r2.code -eq 429) "code=$($r2.code) body=$($r2.body)"
} else {
  Write-Host 'INFO  Pass -Otp 123456 (from local server log) to also verify one-time consumption / replay protection.'
}

if ($fails -gt 0) { Write-Host "$fails check(s) FAILED" -ForegroundColor Red; exit 1 }
Write-Host 'All OTP hardening checks passed.' -ForegroundColor Green
