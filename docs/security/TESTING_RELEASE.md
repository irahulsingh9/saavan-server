# Security Testing, DevSecOps and Release Approval

Covers plan sections 12, 13, 16.

## Automated tests already in the repo

- `mvn -pl server-spring test`: OTP service, auth HTTP endpoints (400/401/403/409/429), refresh rotation/reuse, stream URL signer. 31 tests.
- `mvn -pl server-plain,server-micronaut test`: OTP verify flow tests.
- `mvn -pl data-scala test`: analytics and repository tests.
- Android: `gradlew assembleDebug` (and release build) compiles the hardened app.

## Manual / external security testing before production (section 12)

Run on authorized systems only, with testing limits agreed in writing. Never use production data.

- [ ] SQL injection: test login, OTP, track id and query parameters with payloads.
- [ ] XSS: not applicable to JSON API; check any web UI/admin page if added later.
- [ ] API authentication: call every protected endpoint without a token, with an expired token, with a wrong-issuer/audience token, with a tampered JWT signature. Expect 401.
- [ ] API authorization / IDOR: confirm a user cannot read another user's data; tracks and streams require valid token or signed URL.
- [ ] OTP brute force: 5 wrong attempts then confirm "Too many attempts"; 6th verify call gets 429; 6th request for same phone gets 429; resend within 60 seconds gets 409.
- [ ] JWT tampering: change claims or signature and expect 401.
- [ ] Refresh token replay: reuse an old refresh token -> 401; confirm the whole family is revoked.
- [ ] Session hijacking / logout: old refresh token fails after logout; logout-all revokes all sessions.
- [ ] Privilege escalation: `saavan_app` cannot CREATE TABLE/TRUNCATE/ALTER; `saavan_readonly` cannot write.
- [ ] File access: request `/music/stream/1` without signature -> 403; with expired/tampered signature -> 403; try `../` paths in ids.
- [ ] Unauthorized music download: check that stream URLs expire in 5 minutes and cannot be reused after expiry.
- [ ] Network port scan (`nmap` from outside): only 80/443 reachable; 3389 restricted; 5432 and 8081 closed publicly.
- [ ] Dependency scanning: run OWASP Dependency-Check for Maven/Gradle and review high/critical findings.
- [ ] Android security: check Keystore-encrypted storage, no cleartext traffic in release, R8 enabled, exported components only launcher.
- [ ] Backup recovery: restore DB from encrypted backup into staging and check data.
- [ ] DDoS resilience: review ISP mitigation and proxy rate limits; never run a real flood test on production.
- Benchmarks: OWASP ASVS, OWASP API Security Top 10, OWASP MASVS.

## Development and deployment security (section 13)

- Use separate dev, staging, production environments and databases.
- Never commit secrets: `.gitignore` excludes `security-keys/`, `*.pem`, `.env*`, keystore files. Use env vars or a secret store.
- Code review before production deploy; review DB migrations before running Flyway.
- Dependency vulnerability scanning and SAST in the pipeline (for example OWASP Dependency-Check Maven plugin, Semgrep) before release.
- DAST against staging with OWASP ZAP.
- Protect production deploy permissions; record who deployed what and when.
- Secure release signing key for Android (kept outside repo); rollback plan = previous jar/APK + DB migration rollback procedure.
- Production access audit: review who has server/RDP/DB admin access monthly.

## Production release approval checklist (section 16)

- [ ] Windows Server security baseline applied (`scripts/windows/harden-server.ps1` + manual items).
- [ ] Firewall rules reviewed and exported.
- [ ] RDP restricted to VPN/admin IP or disabled.
- [ ] PostgreSQL isolated from public internet; `pg_hba.conf` applied with SCRAM and TLS.
- [ ] HTTPS and TLS correctly configured on the reverse proxy; HTTP redirects to HTTPS.
- [ ] Java backend authentication secured (JWT RS256, keys outside source, production secrets set).
- [ ] API authorization verified (401/403 tests passed).
- [ ] OTP abuse protections implemented and tested.
- [ ] Refresh token rotation implemented and tested.
- [ ] Database permissions audited (`roles.sql` applied, app uses `saavan_app`, not superuser).
- [ ] Android sensitive storage protected (Keystore encryption, no backup, release hardening).
- [ ] Music files privately stored; signed URLs working and expiring.
- [ ] WAF and DDoS mitigation configured.
- [ ] Security monitoring enabled (Wazuh/Suricata/Prometheus/Grafana/Defender).
- [ ] Security alerts tested.
- [ ] Encrypted backups verified (checksum + restore test done).
- [ ] Disaster recovery tested and recorded.
- [ ] Dependency scanning completed.
- [ ] Penetration testing completed.
- [ ] Critical and high-risk findings resolved or formally risk-accepted.
- [ ] Incident response procedure documented and shared (`INCIDENT_RESPONSE.md`).
- [ ] Production deployment approved by owner.
