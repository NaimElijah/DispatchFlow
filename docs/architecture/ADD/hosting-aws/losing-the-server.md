**The server is lost.** Terraform builds a new one, and a script restores the last backup from S3, at most an hour
old. The aim is under 4 hours. A restore ends every session, so everyone signs in again, and it keeps messages
to customers off until an Admin turns them on, so nobody gets an old message twice. `Designed, not built yet`
