`Designed, not built yet` DispatchFlow will run on **one AWS server in Tel Aviv**, for one delivery company
and on that company's account. Until there is a company, the same design runs on our own account for a pilot that we stage with classmates. The server
waits for sign-in (UC-01 and UC-02), since the core refuses to start there without it. Figure 2.2 shows the parts, and Table 2.3 how each concern is handled.

<!-- figure height=100 -->
```mermaid
flowchart LR
    clients["Browser and<br/>phone app<br/>(HTTPS)"] --> caddy
    github["GitHub's registry<br/>(images, pulled)"] --> core
    subgraph aws["AWS, Tel Aviv region"]
        subgraph vm["One server: 4 CPUs, 16 GB, Ubuntu, Docker Compose"]
            caddy["caddy"] --> core["core"]
            core --> optimizer["optimizer"]
            core --> osrm["osrm"]
            core --> db[("postgres")]
            core --> proofs[("signatures,<br/>photos")]
            core -.-> monitoring["monitoring,<br/>GlitchTip"]
        end
        db & proofs --> s3[("S3<br/>(backups)")]
        core --> ses["SES<br/>(email)"]
        monitoring --> sns["SNS<br/>(alerts)"]
    end
    core --> outside["Esri, SMS,<br/>push"]
```
*Figure 2.2: Deployment on AWS. Everything we store stays in Israel.*

**Why one server.** The system serves one company: at most 200 orders and 15 vehicles a day. A second server
would double the cost and add a cluster to look after. The price is that a broken server means an outage until
we restore it, which we plan to do within 4 hours.

**Table 2.3.** How the server is built, reached and kept safe.

| Concern | Design |
|---|---|
| Building it | Terraform describes the server, disk, network and permissions as code, so a lost server is rebuilt the same way each time |
| Network | Only ports 80 and 443 are open. Port 80 only redirects to HTTPS |
| Certificates | Caddy gets and renews them from Let's Encrypt by itself |
| Our own access | AWS Session Manager, for named team members with a second sign-in factor. There is no SSH port, and AWS records who opened each session |
| Deploying | GitHub Actions builds the images and stores them in GitHub's registry, where the server fetches them. After a member approves, it signs in to AWS with a short-lived identity and may run one command: start these exact images. No AWS password is stored at GitHub |
| Passwords and keys | AWS Parameter Store, encrypted. The server writes them at deploy to a file only its administrator can read |
| Backups | Every hour, the database and new signatures and photos go encrypted to S3, AWS's file storage. S3 locks each copy for 35 days, so not even a hijacked server can delete it. The disk is also copied daily |
| Monitoring | Prometheus, Loki, Tempo and Grafana on the server keep 7 days of measurements, logs and traces, and GlitchTip collects the apps' errors. Alerts reach us by email, without personal data |
| Outages | AWS asks the system for its health from outside every 30 seconds and emails one of us after two failures in a row |

**Memory.** The planned limits add up to about 14 GB of the 16 GB: 3 GB each for the core, the optimizer and the
monitoring, 2.5 GB for OSRM, 2 GB for PostgreSQL, and 0.25 GB each for Caddy and the backup. That leaves about 2 GB
for the operating system and GlitchTip, which collects the apps' errors. Nominatim, a second geocoder for addresses that Esri can't find, needs 2 to 3 GB more.
That has to come from OSRM's share, since with all of Israel's roads it took 0.25 GB. We measure the whole set
before we say that it fits.

**Cost.** At AWS's list prices of 29 December 2026, with VAT, this server costs about **₪573 a month** when paid
by the hour, which is ₪23 above our limit of ₪550. The dollar stood at ₪3.32; at the ₪3.17 of the ARD, the same server costs ₪547. Reserving it for a year, with nothing paid upfront, would bring it
to about **₪392**. A two-week staged pilot is paid by the hour, for about ₪264. A company that stays would have to
reserve the server to keep within the limit, and that isn't decided yet. The server is most of the bill ($125 of $146
a month). The rest assumes an 80 GB disk with its copies and 50 GB of backups. SMS messages are paid separately.

**Not proven yet.** The backup tool, restic, writes small lock files of its own, and its users report trouble when
the storage forbids deleting them. We test it against a locked S3 bucket before relying on it, and have
kept room to change the tool.
