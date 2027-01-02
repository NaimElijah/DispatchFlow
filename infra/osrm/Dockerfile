# osmium-tool for `just data`, which clips Geofabrik's extract to beer-sheva.geojson before OSRM
# prepares it (ADR-185). osmium-tool has no official image, so this one installs Debian's
# package. The base is a dated tag, not the moving trixie-slim, until digest pins arrive in January
# (ADR-047). Debian keeps a stable release's version fixed, so OSMIUM_TOOL pins it exactly: if the
# package is ever replaced, the build fails, and the justfile's osmium_tool moves. The justfile
# passes it and tags the image with it, so a bump builds a new image.
FROM debian:trixie-20261123-slim

ARG OSMIUM_TOOL

RUN apt-get update \
    && apt-get install -y --no-install-recommends "osmium-tool=${OSMIUM_TOOL}" \
    && rm -rf /var/lib/apt/lists/*

# nobody, as every container `just data` runs is (ADR-019); `just data` also passes it with --user.
USER 65534:65534

ENTRYPOINT ["osmium"]
