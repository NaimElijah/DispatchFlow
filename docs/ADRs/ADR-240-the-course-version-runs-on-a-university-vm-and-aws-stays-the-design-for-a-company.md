# ADR-240: The course version runs on a VM the university provides, and AWS stays the design for a company

- **Status:** Proposed; would amend ADR-079 and ADR-080
- **Date:** 2026-12-31

## Context

[ADR-078] hosts DispatchFlow on one AWS VM in Tel Aviv, on the delivery company's account. [ADR-080]
says what stands in while there is no company: a VM on the team's own AWS account for the usability
rounds, and a production-like one for a staged pilot.

There is no company yet, and Ben-Gurion University may give the project a VM. It has been asked for and
is not yet approved. The forces:

- **Money.** AWS's price list of 2026-12-29 puts [ADR-078]'s VM, with its disk, snapshots, backups and
  public address, at about ₪573 a month on demand with VAT, over [NFR-52]'s ₪550. A one-year
  reservation with nothing paid upfront brings it to about ₪392, and a two-week staged pilot is about
  ₪264. The disk, snapshot and backup sizes behind these figures are assumptions. The university's VM
  costs the team nothing.
- **Use.** The university's general computing policy (16-001, updated in November 2021) allows academic use
  only. Running a company's
  deliveries on its servers would need the approval of its management.
- **Access.** The policy has people reach the university's machines from outside through its VPN. It
  forbids sharing a login, and it forbids network scanning and looking for security holes.
- **Antivirus.** Every server on the university's network runs an antivirus the university approves.
- **Personal data.** It falls under the Privacy Protection Law and may need written approval. A staged
  pilot counts as real personal data ([FR-410]).
- **Unknowns.** Whether ports 80 and 443 can be reached from the internet, who issues the TLS
  certificate, which antivirus is approved, whether there is an email relay, and which data centre
  holds the VM ([NFR-209]).
- **Nothing is deployed yet.** The Alpha runs on a laptop, so no running system moves.

## Decision

If the university approves the VM:

1. **It hosts the course version:** the usability rounds ([FR-344]) after the first, which runs on a
   laptop, the demos and, once the
   university approves handling classmates' data, the staged pilot. It never serves a real company.
   [ADR-078] stays the design for a company, unchanged.
2. **The same Compose file runs on both,** with GlitchTip, Nominatim and Tempo left out here and Mailpit
   added.
   What surrounds the containers differs too: access, certificates, secrets, backups and alerts.
3. **Size asked for:** 4 vCPU (x86-64), 16 GB of memory, 100 GB of SSD, Ubuntu Server LTS.
4. **A setup script replaces Terraform,** since the university creates the VM. It installs Docker,
   creates the members' accounts, sets the firewall, and turns on unattended security updates and time
   synchronisation. Running it twice changes nothing the second time, so a new VM is set up the same way.
5. **Access:** each member has a personal account with an SSH key, through the university's VPN. The
   system log records each sign-in and each `sudo` command.
6. **Ports:** Caddy alone publishes ports, 80 and 443. Docker's published ports bypass Ubuntu's `ufw`
   firewall, so no other service publishes one.
7. **HTTPS, in this order:** Let's Encrypt through Caddy if the ports are public, a certificate the
   university issues if they are not, and Caddy's own certificate authority, installed on the demo
   machines, if neither is possible. HTTP is never served ([NFR-26]).
8. **Secrets** sit in one file that only root can read (mode 0600). The backup password is also held
   by two named members outside the VM ([NFR-251]).
9. **Backups:** restic makes an encrypted backup of the database and the proof files every hour, on the
   VM. Once a day, and before each study round or demo, a named member's laptop pulls a copy through the
   VPN. The VM has no access to that copy, so it can't delete it ([NFR-266]). Old copies are pruned on
   the laptop, by age.
10. **Email:** Mailpit catches every email, and a member hands the links to the participants. If the
    university offers a relay, account emails go through it instead. SMS goes to the fake gateway, since only
    production holds the provider's credential ([NFR-206]).
11. **Alerts:** each minute a script asks the health endpoint and, on a good answer, pings
    Healthchecks.io, which emails a named member when the pings stop ([NFR-128]). Alertmanager and the
    backup job report their failures to it too. No alert holds personal data ([NFR-268]).
12. **Deploying:** GitHub Actions builds the images and pushes them to GHCR. A member signs in through
    the VPN and runs the deploy script with the images' digests. No GitHub runner is installed on the
    VM: GitHub advises against one for a public repository.
13. **The running-app security scan** runs on a laptop against the same Compose file, never against this
    VM without written permission.
14. **Memory:** the full design's limits add up to about 14 GB, and an antivirus such as ClamAV asks for 3 to
    4 GB more. So the limits here are 3 GB each for the core and the optimizer, 2 GB for PostgreSQL, 1.5 GB for
    the monitoring without Tempo, 1 GB for OSRM and about 0.6 GB for Caddy, the backup and Mailpit. All of
    Israel's roads take OSRM 250 MiB once loaded ([ADR-185]), and its files are prepared elsewhere. That is about
    11 GB, 14 to 15 GB with the antivirus. It is measured before the first round that uses the VM.

If the university declines, or hasn't answered when the environment is needed, [ADR-080] stands as it is.

### What this VM does not meet

| Row | As written | On this VM |
|---|---|---|
| [NFR-28] | Off the VM every hour during operating hours | Every hour on the VM, once a day off it. Losing the VM loses up to a day |
| [NFR-74], [ADR-079] | Errors of both apps reach the team, through GlitchTip | Not collected |
| [NFR-128] | An outage alerts within 10 minutes | Only one that stops the VM or the system, not one that cuts it off from outside |
| [NFR-229] | SSM records each session | The VM's own log does, which its administrators can change |
| [NFR-251], [NFR-273] | The key in a secret manager, under a KMS key | In a root-only file, and with two members |
| [NFR-266] | A versioned bucket with a 35-day lock | A copy the VM can't reach, with no lock |
| [NFR-278] | Pruned inside the AWS region in Israel | Pruned on a member's laptop, in Israel |

With synthetic data these gaps cost at most a day's work. They are closed before the VM holds real
personal data, or the staged pilot runs on AWS.

## Consequences

- **Easy:** no hosting bill, and no AWS account to run the system. The research machines stay as [ADR-080]
  has them. The Compose file is used on a real server months before a company appears.
- **Hard:** two ways to run around one Compose file. The AWS half stays untested until there is a company.
- **Hard:** a deploy needs a member on the VPN, and a daily copy needs a laptop that is on.
- **Cost:** nothing for hosting. The setup script, the deploy script and the pull of the backups have to
  be written.
- **Risk:** the phone app and participants at home can't reach the VM if its ports stay closed. The
  usability rounds then run on the university's network or on a laptop.
- **Risk:** Healthchecks.io notices a VM that stopped, not one that runs and can't be reached from outside.
- **Risk:** the memory figures are limits and vendor advice, not a measurement of the whole stack.
- **Risk:** the university may delete the VM when its term ends. The last copy of the backups is then all
  that is left.

## Alternatives considered

- **AWS for the course too,** as [ADR-080] has it. It meets every row and is already designed. It stays
  the fallback. Rejected as the first choice only for its cost and its setup work.
- **The university's VM with backups in S3.** It would meet [NFR-28] and [NFR-266]. Rejected while the
  data is synthetic: it needs an AWS account, and a key to it on a VM that others administer.
- **A GitHub runner on the VM,** so that a merge deploys by itself. Rejected: the repository is public,
  and anyone's pull request could then run code inside the university's network.
- **A laptop for everything.** It is how the Alpha runs, and the first usability round can use it. It
  shows nothing about running on a server.

## Revisit when

- The university declines the VM, gives less than 16 GB, or lets it expire before the project ends.
- A company is confirmed. Its system goes to AWS ([ADR-078]).
- Real personal data is about to be stored on the VM. Close the gaps above first.
- Ports 80 and 443 stay closed and a study round needs participants from home.
- The stack with the antivirus passes 14 GB of memory in use.

[ADR-078]: ADR-078-hosting-on-one-aws-vm-in-tel-aviv-built-with-terraform.md
[ADR-079]: ADR-079-client-errors-and-crashes-go-to-self-hosted-glitchtip.md
[ADR-080]: ADR-080-team-accounts-stand-in-when-there-is-no-company.md
[ADR-185]: ADR-185-the-alphas-road-network-comes-from-a-pinned-geofabrik-extract-clipped-by-our-own-osmium-image.md
[FR-344]: ../requirements/requirements.md#research-and-evaluation
[FR-410]: ../requirements/requirements.md#research-and-evaluation
[NFR-26]: ../requirements/requirements.md#nfr-26
[NFR-28]: ../requirements/requirements.md#nfr-28
[NFR-52]: ../requirements/requirements.md#nfr-52
[NFR-74]: ../requirements/requirements.md#nfr-74
[NFR-128]: ../requirements/requirements.md#nfr-128
[NFR-206]: ../requirements/requirements.md#nfr-206
[NFR-209]: ../requirements/requirements.md#nfr-209
[NFR-229]: ../requirements/requirements.md#nfr-229
[NFR-251]: ../requirements/requirements.md#nfr-251
[NFR-266]: ../requirements/requirements.md#nfr-266
[NFR-268]: ../requirements/requirements.md#nfr-268
[NFR-273]: ../requirements/requirements.md#nfr-273
[NFR-278]: ../requirements/requirements.md#nfr-278
