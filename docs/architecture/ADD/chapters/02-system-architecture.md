# 2. System Architecture

## 2.1 Components

DispatchFlow has five components of our own, and four services we run but didn't write. Table 2.1 gives each
one's job.

**Table 2.1.** The components and what each one is responsible for.

| Component | Built with | Responsible for | Label |
|---|---|---|---|
| **Core** | Java 25, Spring Boot | The system of record. It holds all the data and every business rule but those of a route, and it is the only part the apps talk to | `Built in the Alpha` for the fleet, customers, orders and planning |
| **Optimizer** | Python 3.14, FastAPI, Google OR-Tools | Turns one day's problem into routes. Its validator checks every result against the rules of a route before it is returned. It stores nothing | `Built in the Alpha` for the daily plan |
| **Web app** | React, TypeScript, MapLibre | Every role's screens, in a browser | `Built in the Alpha` for the dispatcher, up to viewing the plan |
| **Phone app** | React Native, Expo | The same roles on a phone, and for the driver offline work, photos and location | `Designed, not built yet` |
| **Research tools** | Python | Synthetic orders for development and the demo, and later the comparison of solvers. Never deployed | `Built in the Alpha` for the orders |
| PostgreSQL | Version 18 | The database | `Built in the Alpha` |
| OSRM | Version 26 | Travel times between places, and the shape of a route along the roads | `Built in the Alpha` |
| Map files | Protomaps tiles, sent by a small file server | The map's background, fonts and symbols | `Built in the Alpha` |
| Caddy | Version 2 | The one door from outside: HTTPS, the web app's files, and the way to the core | `Designed, not built yet` |

**Why two back ends.** The business rules suit Java and its database tools, and OR-Tools is best supported in
Python. A search uses a whole processor for a minute. Kept in a process of its own, it can't slow down the
dispatcher's screens, and if it crashes the core records a failed solve and carries on.

**Why the core is one program.** It has eight modules with strict borders (Section 5.3), but it is deployed
as one unit. Four developers and one company don't need separate services, and one database transaction can
then keep a change and its audit record together.

## 2.2 How the components talk

Table 2.2 lists the main connections. HTTPS starts with the server; on the laptop it is plain HTTP. Two of them follow a written contract, a file that both sides' code is generated from.

**Table 2.2.** The main connections between the components.

| From | To | How | What passes |
|---|---|---|---|
| Web app, phone app | Core | HTTPS, JSON, under `/api/v1` | Everything a person reads or does, by the first contract (OpenAPI) |
| Core | Optimizer | HTTP, JSON, by the second contract | One day's orders, vehicles, shifts and travel times; back come routes, dropped orders with reasons, and the validator's verdict |
| Core | PostgreSQL | JDBC | All stored data. The core signs in as a role that owns no table |
| Core | OSRM | HTTP, always by POST | Coordinates in the request's body, so that none is left in an address or a log |
| Core | Esri, outside | HTTPS | A customer's address text, and nothing else about them. Esri works outside Israel, an exception we accepted |
| Core | Email, SMS and push services | HTTPS or SMTP | Sign-in links, delivery messages and alerts. Section 2.4 says which run where. `Designed, not built yet` |
| Browser | Map files | HTTPS, on the web app's own address | Pieces of the map. No map company sees who looks at what |

**Who checks the routes.** The validator is separate code from the solver, and it also has to accept published solutions
and reject broken ones (Section 7.2). The core trusts its verdict on times and loads. It checks for itself that no
order, vehicle or driver appears twice, and before publishing it will ask the validator again.

The optimizer never calls the core or the database. It gets the whole problem in one request, so any solve can
be repeated from its input, and a test needs no other service.

## 2.3 Deployment today: one laptop

`Built in the Alpha` The whole system starts with one command, `just dev`, as containers on a developer's
laptop. Docker Compose, a tool that starts several containers from one file, runs them (Figure 2.1). The Alpha's demo and
the first usability round use this setup.

<!-- figure height=62 -->
```mermaid
flowchart LR
    browser["Browser"] --> web
    subgraph laptop["One laptop, Docker Compose"]
        web["web<br/>(sends the web app)"] --> core["core<br/>(Java)"]
        web --> tiles["tiles<br/>(map files)"]
        core --> optimizer["optimizer<br/>(Python)"]
        core --> db[("postgres<br/>(database)")]
        core --> osrm["osrm<br/>(road network)"]
        core --> fake["wiremock<br/>(imitates Esri)"]
    end
    core -.-> esri["Esri, only when<br/>switched on"]
```
*Figure 2.1: Deployment today. Every container runs on one laptop.*

No port of this setup can be reached from another computer. There is no sign-in yet: a stand-in signs every
request in as one dispatcher, and the core refuses to start with it anywhere but on a developer's machine.

## 2.4 Deployment on the server

[Hosting part: deployment on the server](../hosting-aws/deployment.md)

## 2.5 Where every file lives

Table 2.4 answers, for each file, on which machine it is, today and once the system is deployed.

**Table 2.4.** The target machine of each file and kind of data.

| File or data | Today | Once deployed |
|---|---|---|
| Web app (HTML, JavaScript, styles) | Built on the laptop, runs in the browser | Stored on the server, sent by Caddy, runs in the browser |
| Phone app | Not built | On each phone |
| A driver's route, and reports not sent yet | Not built | On the driver's phone, encrypted, until they are sent |
| The day's orders file (CSV) | Stays on the dispatcher's computer. The core keeps a fingerprint (hash) of it and its rows, never the file, and deletes the preview's rows once it is confirmed, discarded or an hour old | The same |
| Database | The laptop, in a Docker volume | The server's disk |
| Road network (`beer-sheva.osrm.*`), map (`israel.pmtiles`), fonts and symbols | The laptop's `data/` folder, built by one command | The server's disk, read only |
| Service area's border (`beer-sheva.geojson`) | In the repository, read by the core as it starts | On the server, for all of Israel |
| Database changes (`V1` to `V24`, SQL) | Inside the core's program, applied before it starts | The same |
| Signatures and delivery photos | Not built | The server's disk. The core sends one only to a person allowed to see it |
| Settings and passwords | `infra/deploy/.env` on the laptop, never in the repository | On the server, see Section 2.4 |
| Logs | The laptop's containers | The server, for 7 days |
| Backups | None, since the data is synthetic | See Section 2.4 |
| Source code, contracts, tests | GitHub, and each developer's laptop | Never on the server, which receives only finished images |
