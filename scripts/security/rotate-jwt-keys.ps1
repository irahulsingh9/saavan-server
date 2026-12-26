param(
    [string]$KeyDir = "C:\Saavan\security-keys"
)
# Rotate the JWT signing key without breaking active sessions.
# 1) Run this script, 2) restart the Spring backend.
# The old public key is kept as jwt-public-old-<time>.pem, so tokens signed with the old
# private key stay valid until they expire (max 15 minutes). The backend then generates a
# new RSA key pair on startup.
# Delete jwt-public-old-*.pem files that are older than 1 hour.

$ErrorActionPreference = "Stop"

$priv = Join-Path $KeyDir "jwt-private.pem"
$pub = Join-Path $KeyDir "jwt-public.pem"
if (-not (Test-Path $priv) -or -not (Test-Path $pub)) {
    throw "No current JWT key pair in $KeyDir. Start the backend once first."
}

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$oldPub = Join-Path $KeyDir "jwt-public-old-$stamp.pem"
Copy-Item $pub $oldPub
Remove-Item $priv -Force
Remove-Item $pub -Force

Get-ChildItem $KeyDir -Filter "jwt-public-old-*.pem" |
    Where-Object { $_.LastWriteTime -lt (Get-Date).AddHours(-1) } |
    Remove-Item -Force

Write-Host "Old public key saved as $oldPub"
Write-Host "Restart the backend now. A new RSA key pair will be generated."
