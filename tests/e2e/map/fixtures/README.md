# The map's fixture

`beer-sheva.pmtiles` is one map tile of central Be'er Sheva, at zoom 12, where the web app's map
opens. The tests in this folder answer the map's reads of `/map/israel.pmtiles` from it, so they need
neither `just data` nor the network.

|           |                                                                         |
| --------- | ----------------------------------------------------------------------- |
| Size      | 53,491 bytes                                                            |
| SHA-256   | `89e262dadf64e621f03894fa06adc4a60ae8c5cf5de28260efc88ed38139195b`      |
| Source    | Protomaps' build of 11 August 2026, `20260811`, which it keeps for good |
| Made with | `pmtiles` 1.31.2, the `justfile`'s `pmtiles_image`                      |

The map data is © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, under the
Open Database License (ODbL) 1.0, in Protomaps' basemap schema.

## Making it again

From the repository's root, with Docker running, in Git Bash on Windows after
`export MSYS_NO_PATHCONV=1`:

```sh
docker run --rm -v "$PWD/tests/e2e/map/fixtures:/fixtures" protomaps/go-pmtiles:v1.31.2 \
  extract https://build.protomaps.com/20260811.pmtiles /fixtures/beer-sheva.pmtiles \
  --bbox=34.78,31.24,34.80,31.26 --minzoom=12 --maxzoom=12
```

Without `--minzoom` the file is 835 kB: the tiles of the low zooms are large, and the map asks for
none of them.
