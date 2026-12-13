# ADR-189: MapLibre draws Hebrew itself, and the web map loads no right-to-left plugin

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

[ADR-084] decided that the web app draws Hebrew labels with "MapLibre's right-to-left text plugin,
served from the VM", [ADR-089] repeats it for the maps' Hebrew labels, and [TS §9]'s *Hebrew
labels on the web* row names the package, `@mapbox/mapbox-gl-rtl-text`. #174 builds the web map,
and asks to load the plugin's script from the app's own origin through `setRTLTextPlugin`.

What #174 found, in the versions it pins:

- **MapLibre GL JS 6.22.0 draws right-to-left text without a plugin.** Its worker carries its own
  bidirectional algorithm, which puts a Hebrew label's letters, and the numbers and Latin words
  mixed into it, in the order they are drawn, reordering whole grapheme clusters. It also carries
  Arabic shaping, which Hebrew doesn't need: Hebrew letters don't join, and its final forms are
  letters of their own.
  `setRTLTextPlugin` and `getRTLTextPluginStatus` are marked deprecated: "MapLibre shapes Arabic
  and reorders bidirectional text itself, so nothing has to be loaded for right-to-left languages
  to be drawn correctly. A plugin set here still replaces the built-in implementation, but this
  will be removed in a future release."
- **`@mapbox/mapbox-gl-rtl-text` 1.0.0 no longer ships the script `setRTLTextPlugin` loads.** Its
  latest release, of October 2026, is an ES module and a WebAssembly file, with no
  `dist/mapbox-gl-rtl-text.js`. The script exists only in the 0.x releases.
- **react-map-gl 8.1.3 loads a plugin only when its `RTLTextPlugin` property is given,** so leaving
  it out sends no request to another host.

The forces:

- Every screen is in Hebrew, right to left, and in English ([NFR-27]), and the map's labels follow
  the screen's language.
- Nothing about the map leaves our host ([NFR-209]).
- Each dependency must earn its place ([TS §1] rule 3), and a deprecated call is due to go.

## Decision

Decided on 2026-12-13.

- **The web map loads no right-to-left plugin.** MapLibre's built-in implementation draws Hebrew
  labels. `@mapbox/mapbox-gl-rtl-text` is not adopted, and `setRTLTextPlugin` is not called.
- **Nor does the phone app's web build** ([NFR-220]), which draws with the same `maplibre-gl`
  ([ADR-084]).
- **The map's labels follow the screen's language:** OpenStreetMap's `name:he` in Hebrew and
  `name:en` in English, as `@protomaps/basemaps` picks them for its `lang`.
- This amends [ADR-084]'s *Hebrew on the web* point and its *Tiles* point, [ADR-089]'s *Maps*
  point, and [TS §9]'s *Tiles* and *Hebrew labels on the web* rows, which said the labels are
  Hebrew (`name:he`) and drawn through the plugin. The rest of both stands: the self-hosted fonts,
  and [ADR-084]'s phone-app point on native label rendering.

## Consequences

- **Easy:** one dependency fewer, nothing to serve or keep in step with MapLibre, and no plugin
  that could load from another host.
- **Easy:** labels draw at once, with no wait for a plugin to load on the first Hebrew tile.
- **Hard:** whether Hebrew is drawn right depends on MapLibre's own code, and no test checks how
  Hebrew labels are drawn: jsdom draws nothing, and #187's browser test serves no fonts or sprite
  and checks the policy and the origin, not the labels. The check is by eye: after each MapLibre
  upgrade, open `/plans/<date>` in Hebrew and read the labels, a street name with a number in it
  among them.
- **Risk:** MapLibre's built-in implementation is young. A label it draws wrongly would need a
  MapLibre upgrade, or re-adding `@mapbox/mapbox-gl-rtl-text` at 0.4.0, the last version that
  ships the script, set through the deprecated call while it lasts.

## Alternatives considered

- **The 0.x plugin script, through `setRTLTextPlugin`.** Rejected: a frozen release line, loaded
  through a call MapLibre marks for removal, to do what MapLibre already does.
- **The plugin's 1.0.0 module, fed to MapLibre by hand.** Rejected: MapLibre takes no module
  through any public call, so it would mean depending on its internals.

## Revisit when

- Hebrew labels draw wrongly in the web map, in their letter order, the numbers or Latin words
  mixed into them, or mirrored brackets, and a MapLibre upgrade doesn't fix it.
- The phone app's web build ([NFR-220]) uses a MapLibre that lacks the built-in implementation.

[ADR-084]: ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md
[ADR-089]: ADR-089-interface-languages.md
[NFR-27]: ../requirements/requirements.md#nfr-27
[NFR-209]: ../requirements/requirements.md#nfr-209
[NFR-220]: ../requirements/requirements.md#nfr-220
[TS §1]: ../architecture/tech_stack.md#1-what-decides-close-calls
[TS §9]: ../architecture/tech_stack.md#9-routing-and-geodata
