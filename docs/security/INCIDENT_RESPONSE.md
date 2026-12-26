# Saavan Incident Response

Plan section 14. Keep an offline copy of this file and emergency contacts on the server room wall or offline drive.

## Incident categories

Unauthorized server access, database compromise, user account compromise, OTP abuse, malware/ransomware, DDoS, music storage compromise, API abuse, data leakage.

## Response steps (run in order)

1. **Detect** - record time, source (alert, log, user report), and affected service.
2. **Identify** - list affected services, accounts, tokens and data. Check `audit_logs`, Windows Event Logs, proxy/WAF logs, Wazuh alerts.
3. **Contain** - isolate the machine from the network (disable NIC or firewall block), stop the backend service, block the attacking IP on firewall/proxy. Keep disk and memory evidence if possible.
4. **Revoke** - rotate DB passwords, `SAAVAN_OTP_HMAC_KEY`, `SAAVAN_STREAM_SECRET`, `SAAVAN_BACKUP_KEY`, and JWT keys (`security-keys/`). Restart backend after rotating JWT keys (invalidates all access tokens). Call `POST /auth/logout-all` or revoke `refresh_tokens` rows for affected users. Disable compromised OS accounts.
5. **Preserve evidence** - copy logs before cleanup: `audit_logs`, PostgreSQL logs, IIS/proxy logs, Windows Event Logs, Wazuh archives. Store in a safe location.
6. **Remove root cause** - patch the vulnerability, fix the misconfiguration, remove malware, rebuild the host if compromise is deep.
7. **Restore** - restore from a verified backup using `scripts/backup/restore-db.ps1` and the music backup. Confirm checksum first.
8. **Verify integrity** - scan the host, check file hashes, confirm no unknown services, accounts, firewall rules, or database roles remain. Confirm OTP, login, refresh, logout, streaming work.
9. **Restore service** - bring the backend online, watch logs and alerts closely for 24 hours.
10. **Document** - write a short report: timeline, impact, data affected, what fixed it, follow-up tasks with owners and dates.

## Emergency access

- Keep an offline password vault with: break-glass admin credentials, BitLocker recovery keys, backup encryption key, and emergency contacts.
- Keep a printed/offline copy of `OPERATIONS.md` recovery steps.
- If ransomware is suspected: do not pay; disconnect the host; restore from an offline/immutable backup after rebuilding.

## User communication

If user data or accounts were affected, notify affected users with what happened and what they must do (for example log in again to get new tokens). Never include secrets in the notice.
