# Saavan Windows Server hardening script.
# Run from an elevated PowerShell on the server after reading docs/security/OPERATIONS.md.
# Review every line before running. It changes firewall rules and RDP settings.
#
# Example:
#   .\harden-server.ps1 -AdminIp "203.0.113.10" -SkipRdpRestriction:$false

param(
    [string]$AdminIp = "",
    [switch]$SkipRdpRestriction
)

$ErrorActionPreference = "Stop"

Write-Host "1) Firewall profiles on, default inbound deny"
Set-NetFirewallProfile -Profile Domain, Private, Public -Enabled True -DefaultInboundAction Block -DefaultOutboundAction Allow

Write-Host "2) Allow public web ports only (80, 443)"
New-NetFirewallRule -DisplayName "Saavan HTTPS 443" -Direction Inbound -Protocol TCP -LocalPort 443 -Action Allow -Profile Any -ErrorAction SilentlyContinue | Out-Null
New-NetFirewallRule -DisplayName "Saavan HTTP 80 redirect" -Direction Inbound -Protocol TCP -LocalPort 80 -Action Allow -Profile Any -ErrorAction SilentlyContinue | Out-Null

if (-not $SkipRdpRestriction) {
    if (-not $AdminIp) { throw "Pass -AdminIp <authorized ip> or -SkipRdpRestriction. Public RDP is not allowed." }
    Write-Host "3) Restrict RDP 3389 to $AdminIp only"
    Get-NetFirewallRule -DisplayGroup "Remote Desktop" -ErrorAction SilentlyContinue | Disable-NetFirewallRule
    New-NetFirewallRule -DisplayName "Saavan RDP admin only" -Direction Inbound -Protocol TCP -LocalPort 3389 -RemoteAddress $AdminIp -Action Allow -Profile Any -ErrorAction SilentlyContinue | Out-Null
}

Write-Host "4) Turn off RDP when not needed (recommended when a VPN is used)"
# Uncomment the next line to disable RDP completely:
# Set-ItemProperty -Path "HKLM:\System\CurrentControlSet\Control\Terminal Server" -Name "fDenyTSConnections" -Value 1

Write-Host "5) Ensure the backend and database ports are not allowed publicly"
# Port 8081 (Spring) and 5432 (PostgreSQL) must not have inbound allow rules.
Get-NetFirewallRule -Direction Inbound -Enabled True | Where-Object { $_.DisplayName -match "Saavan" -and $_.DisplayName -match "5432|8081" } | Remove-NetFirewallRule -ErrorAction SilentlyContinue

Write-Host "6) Enable PowerShell script block logging"
$psLog = "HKLM:\SOFTWARE\Policies\Microsoft\Windows\PowerShell\ScriptBlockLogging"
New-Item -Path $psLog -Force | Out-Null
Set-ItemProperty -Path $psLog -Name "EnableScriptBlockLogging" -Value 1

Write-Host "7) Enable audit policy for logon and process tracking"
auditpol /set /subcategory:"Logon" /success:enable /failure:enable | Out-Null
auditpol /set /subcategory:"Process Creation" /success:enable | Out-Null

Write-Host "8) Check Defender real-time protection and BitLocker status"
Get-MpComputerStatus | Select-Object RealTimeProtectionEnabled, AntivirusSignatureLastUpdated
Get-BitLockerVolume -MountPoint "C:" | Select-Object MountPoint, ProtectionStatus, EncryptionPercentage

Write-Host "Done. Now review docs/security/OPERATIONS.md and finish the manual checklist (updates, accounts, services, backups)."
