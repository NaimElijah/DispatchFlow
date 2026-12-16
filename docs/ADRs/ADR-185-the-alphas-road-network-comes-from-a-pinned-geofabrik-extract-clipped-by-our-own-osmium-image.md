# ADR-185: The Alpha's road network comes from a pinned Geofabrik extract, checked by hash and clipped by our own osmium image

- **Status:** Accepted
- **Date:** 2026-12-09

## Context

[TS §9][TS-9]'s *Road data* row takes Geofabrik's Israel and Palestine extract, "refreshed
monthly", and its *Data tools* row clips it with osmium-tool. #168 prepares the development stack's
copy for OSRM with `just data`, which [ADR-042] gives the stack's data to, and serves it with the
`osrm` service under the `data` profile, which [ADR-152] keeps out of `just infra-check`. No monthly refresh exists yet, for the road data or the tiles
([ADR-158]).

What #168 found on Geofabrik's download server on 2026-12-09:

- **`latest` changes daily.** `israel-and-palestine-latest.osm.pbf` (117 MB) has an `.md5` beside
  it, but a pinned hash of it fails the next day.
- **Dated extracts are kept for a while.** Daily ones for about a week (`261202` to `261208`),
  first-of-month ones for about three months (`260901` to `261201`), and first-of-January ones
  back to `140101`. Geofabrik's technical page says only that old files are deleted "after a
  while".
- **osmium-tool has no official image.** OSRM's own image, on Debian trixie, doesn't include it,
  and Debian trixie packages version 1.18.0-1, which reads a GeoJSON boundary with
  `osmium extract --polygon`.

The forces:

- Every laptop and the Alpha's demos should route on the same roads, and a clean clone must be
  able to build them ([NFR-208]).
- [NFR-129] wants the team told when the road data is more than 60 days old. Nothing warns yet: no
  code or ticket builds that alert in the Alpha.
- Each `just data` step runs in a container, as nobody, with no capability ([ADR-019]).

## Decision

Decided on 2026-12-09, on #168.

1. **The pin.** `just data` downloads `israel-and-palestine-261201.osm.pbf`, the extract of
   1 December 2026, named in the root `justfile` as `geofabrik_extract`, and checks the download
   against its SHA-256, `israel_extract_sha256`, beside the tiles' pins. A daily extract and
   `latest` are never pinned. Each pin has a shape check in `_data-pins`.
2. **A failed download or a wrong hash stops `just data`** with a message that names the pin to
   move, and leaves `data/osrm/` as it was. A download that passed is kept in `data/osm/` and isn't
   fetched again while its hash holds, and so is the clip, as `data/osm/beer-sheva.osm.pbf`, which
   the demo's addresses are checked against (#179, #159). `data/osrm/BUILD`, written last, records the extract's
   date and hash, and the pull request that moves the pin states the date.
3. **The pin stays at 261201 through the Alpha:** the hackathon on 29 December and the demos on
   5 and 12 January. It is 42 days old on 12 January. Moving it mid-Alpha would change travel times
   and the demo day's addresses (#179).
4. **The pin moves once, to `israel-and-palestine-270101.osm.pbf`,** after 12 January and before
   30 January, when 261201 turns 60 days old ([NFR-129]), with its hash retaken in the same change.
   Geofabrik has kept every first-of-January extract since 2014, so that pin waits safely for the
   monthly refresh. Nothing warns at 60 days, so this ADR is what records the move.
5. **osmium-tool runs from our own image.** `infra/osrm/Dockerfile` installs Debian's
   `osmium-tool` at an exact version, `osmium_tool` in the `justfile` (1.18.0-1), on
   `debian:trixie-20261123-slim`, a dated tag rather than the moving `trixie-slim` until digest
   pins arrive in January ([ADR-047]). Debian keeps a stable release's version fixed, so a replaced
   package fails the build loudly and the pin moves. `just data` builds the image, tagged with that
   version so that a bump builds a new one, and runs it through `data_container`. osmium-tool is
   GPL-3.0-or-later, which [ADR-074] allows as an unmodified, separate container: this is Debian's
   unmodified package, in a container of its own, run only on a laptop and shipped nowhere.
6. **OSRM prepares the clip** with its official image, `osrm_image` in the `justfile`, on its tag
   until January ([ADR-047]): `osrm-extract` with the car profile, then `osrm-contract`. The
   `osrm` service in `compose.dev.yaml` runs the same image, and `just infra-check` fails until the
   two copies match.

No accepted ADR covers the road data's download, so this ADR changes none.

## Consequences

- **Easy:** every laptop, and the Alpha's demos, routes on the same roads, and a clean clone can
  always build them while Geofabrik keeps the pinned extract. The hash guards the download only:
  the OSRM image that prepares and serves the files, the osmium image's Debian base and the Caddy
  image that checks the hash are on their tags until January ([ADR-047]), so the steps trust those
  tags.
- **Easy:** a second `just data` reuses the checked download instead of fetching 117 MB again.
- **Hard:** the roads are those of 1 December 2026 until the pin moves, and the move in January is
  a hand-made change that only this ADR and the `justfile`'s comment remind anyone of.
- **Cost:** one small image to build, and a clean `just data` run with a new hash and a commit for
  each pin move.
- **Risk:** Geofabrik deletes `261201` earlier than its usual three months. Every clean
  `just data` then fails, naming the pin, until it moves to a kept extract.
- **Risk:** the arm64 image Docker Desktop pulls on Apple Silicon is untested: nobody has run
  `just data` on a Mac yet ([NFR-208]).

Measured on 2026-12-11 on a Windows laptop, against [ADR-078]'s 2.5 GB budget for OSRM:

| | Be'er Sheva clip | Whole Israel and Palestine extract |
|---|---|---|
| `osrm-extract`, peak | 57 MB | 1.5 GB, 79 s |
| `osrm-contract`, peak | — | 449 MB, 75 s |
| Prepared files | 13 MB | 503 MB |
| `osrm-routed`, loaded | 13 MiB | 250 MiB |
| A 216-point `table` | `Ok` | `Ok`, 0.13 s |

## Alternatives considered

- **`latest`, checked against its `.md5`, with the date recorded in `BUILD`.** Rejected: it never
  breaks, but two laptops can route on different days' roads, and the `.md5` only proves the file
  arrived whole.
- **Pin a daily extract.** Rejected: Geofabrik deletes it about a week later, and every clean
  clone's `just data` then fails.
- **Commit the clipped extract.** Rejected: a binary of several megabytes in git, retaken on every
  move.
- **Install osmium-tool on each laptop.** Rejected: Windows and macOS would each need their own
  install and version, where one image runs the same on both ([NFR-208]).

## Revisit when

- The monthly refresh job arrives before the pilot ([ADR-158] describes it): the pin then gives way
  to that job's own copy.
- 270101 turns 60 days old, on 2 March 2027, and no monthly refresh or warning exists yet
  ([NFR-129]). Decide whether the pin moves again or the warning is built first.
- Geofabrik stops keeping first-of-January extracts.
- osmium-tool gets an official image.

[ADR-019]: ADR-019-container-images-run-as-non-root.md
[ADR-042]: ADR-042-compose-dev-for-local-runs-testcontainers-for-tests.md
[ADR-047]: ADR-047-images-pinned-by-digest-and-core-on-temurin-25-jre.md
[ADR-074]: ADR-074-dependency-licences-checked-against-an-allow-list.md
[ADR-078]: ADR-078-hosting-on-one-aws-vm-in-tel-aviv-built-with-terraform.md
[ADR-152]: ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md
[ADR-158]: ADR-158-the-alphas-tiles-come-from-a-pinned-protomaps-build-checked-by-hash.md
[NFR-129]: ../requirements/requirements.md#nfr-129
[NFR-208]: ../requirements/requirements.md#nfr-208
[TS-9]: ../architecture/tech_stack.md#9-routing-and-geodata
