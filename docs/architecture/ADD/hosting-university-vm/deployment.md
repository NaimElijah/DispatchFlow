`Designed, not built yet` The course version will run on **one virtual machine (VM) that the university
provides**: the usability rounds after the first, the demos and, once the university approves handling classmates' data, a
staged pilot. We have asked for the VM, and it isn't approved yet. The university's rules allow academic use
only, so a delivery company would get its own server. The VM runs the same containers as that server, with four differences. It leaves out the error collector (GlitchTip),
the second geocoder and the storage of traces. And it sends no email or SMS: Mailpit catches each email, and a team
member passes its link on, and SMS messages go to a stand-in, since only a company's own server may hold the SMS
provider's key. The VM waits for sign-in (UC-01 and UC-02), since the core refuses to start there without it. Figure 2.2 shows the parts, and Table 2.3 how each concern is handled.

<!-- figure height=100 -->
```mermaid
flowchart LR
    clients["Browser and<br/>phone app<br/>(HTTPS)"] --> caddy
    github["GitHub's registry<br/>(images, pulled)"] --> core
    subgraph vm["University network, one VM: 4 CPUs, 16 GB, Ubuntu, Docker Compose"]
        caddy["caddy"] --> core["core"]
        core --> optimizer["optimizer"]
        core --> osrm["osrm"]
        core --> mail["mailpit,<br/>SMS stand-in"]
        core --> db[("postgres")]
        core --> proofs[("signatures,<br/>photos")]
        core -.-> monitoring["monitoring"]
        db & proofs --> backup[("hourly<br/>backups")]
    end
    backup ~~~ laptop["A member's laptop<br/>(pulls daily, by VPN)"]
    laptop --> backup
    monitoring --> health["Healthchecks.io<br/>(alerts)"]
    core --> outside["Esri, push"]
```
*Figure 2.2: Deployment on the university's VM.*

**Why one machine.** The system serves one company: at most 200 orders and 15 vehicles a day. The price is that a
broken VM means an outage until we restore it, on the same VM or on a new one.

**Table 2.3.** How the VM is set up, reached and kept safe.

| Concern | Design |
|---|---|
| Building it | The university creates the VM. A script of ours installs Docker, the accounts, the firewall and automatic security updates, so a new VM is set up the same way |
| Network | Caddy is the only container that opens ports, 80 and 443. Docker's open ports bypass Ubuntu's own firewall, so no other container may open one |
| Certificates | Caddy gets them from Let's Encrypt if the ports can be reached from the internet. If not, the university issues one, or Caddy signs its own and we install it on the demo's computers |
| Our own access | SSH through the university's VPN, with a personal account and key for each of the four of us. The VM's log records each sign-in |
| Deploying | GitHub Actions builds the images and stores them in GitHub's registry. A member connects through the VPN and runs our deploy script. GitHub can't start it by itself: it can't reach the VM, and its own agent isn't safe to run for a public repository |
| Passwords and keys | One file on the VM that only its administrator can read. Two named members also hold the backups' password |
| Backups | Every hour an encrypted copy of the database, signatures and photos is made on the VM. Once a day, and before each demo or study round, a member's laptop pulls a copy. The VM can't reach that copy, so it can't delete it |
| Monitoring | Prometheus, Loki and Grafana on the VM keep 7 days of measurements and logs |
| Outages | Every minute the VM checks the system's health and reports it to Healthchecks.io, which emails one of us when the reports stop. It doesn't notice a VM that runs but can't be reached |
| Virus protection | The university requires an approved antivirus on every server. We install the one it names |

**Memory.** The full design's limits add up to about 14 GB, and an antivirus can take 3 to 4 GB more (ClamAV's own
advice), which is too much for 16 GB. So the VM gets smaller limits: 3 GB each for the core and the optimizer, 2 GB for
PostgreSQL, 1.5 GB for the monitoring without traces, 1 GB for OSRM, which took 0.25 GB with all of Israel's roads,
and 0.6 GB for Caddy, the backup and Mailpit together. That is about 11 GB, or 14 to 15 GB with the antivirus, and
leaves 1 to 2 GB for the operating system. We measure it all before the first round that uses the VM.

**Cost.** The VM costs us nothing. The same system on a rented AWS server in Tel Aviv would cost about ₪573 a month
at the list prices of 29 December 2026, with VAT.

**What it gives up.** A lost VM loses up to a day of data, not the hour that NFR-28 allows. The passwords have no
separate vault, the copies on the laptop have no lock against deletion, and the VM's administrators could change the
record of who signed in. The apps' errors aren't collected. With synthetic data, that costs us at most a day's work.
Before any real personal data is stored, we close these gaps or run the staged pilot on AWS instead.

**Not known yet.** We are waiting for the university to say whether the VM can be reached from the internet, who
issues the certificate, which antivirus it approves, whether we may send email through its servers, and which
data centre holds the VM. If the ports stay closed, the study rounds run on campus or through the VPN, and the phone
app is tested there too.
