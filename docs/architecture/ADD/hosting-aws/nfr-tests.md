**Table 7.12.** The five requirements that depend on the server. All of them wait for the AWS server.

| Row | What it demands | How we test it |
|---|---|---|
| NFR-26 | All traffic is encrypted, and unencrypted requests are refused or redirected | A script calls every public address over HTTP and expects a redirect, then checks the certificate and the TLS version over HTTPS. A scan confirms that only ports 80 and 443 answer |
| NFR-28 | Hourly encrypted backups off the server, which it can't delete, and a restore within 4 hours | A restore drill, timed: Terraform builds a second server, the last S3 backup is restored, and row counts and the files' fingerprints are compared. Then, with the server's own permissions, we try to delete a backup and expect a refusal |
| NFR-29 | Down at most 1% of operating hours, and an alert within 10 minutes | AWS's outside health check records every failure, and we add up its log each month. Once, we stop the core on purpose and time the email |
| NFR-40 | The self-check against OWASP ASVS 5.0, Level 1, passes before real data | A checklist, each item linked to a test or a review, and an automatic scan (ZAP) of a test copy of the system |
| NFR-209 | The server, its data and its backups are in Israel | A check on the Terraform code refuses any region but `il-central-1`, and a script lists the server, disk and bucket with their regions |
