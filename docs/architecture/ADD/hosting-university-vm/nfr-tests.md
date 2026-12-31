**Table 7.12.** The five requirements that depend on the server. All of them wait for the university's VM.

| Row | What it demands | How we test it |
|---|---|---|
| NFR-26 | All traffic is encrypted, and unencrypted requests are refused or redirected | A script calls every address of ours over HTTP and expects a redirect, then checks the certificate and the TLS version over HTTPS. On the VM, `ss` lists the open ports: only 80, 443 and SSH |
| NFR-28 | Hourly encrypted backups off the server, which it can't delete, and a restore within 4 hours | **To be met only in part:** hourly on the VM, daily off it. A restore drill, timed: the last copy on the laptop is restored onto a clean Ubuntu machine, and row counts and the files' fingerprints are compared |
| NFR-29 | Down at most 1% of operating hours, and an alert within 10 minutes | Healthchecks.io keeps the times the VM's reports stopped, and we add them up each month. A VM that runs but can't be reached is missed. Once, we stop the core on purpose and time the email |
| NFR-40 | The self-check against OWASP ASVS 5.0, Level 1, passes before real data | A checklist, each item linked to a test or a review, and an automatic scan (ZAP). The scan runs on a laptop against the same containers, since the university forbids scanning on its network without permission |
| NFR-209 | The server, its data and its backups are in Israel | The university confirms in writing where the VM stands, and the backups' copies stay on our laptops in Israel |
