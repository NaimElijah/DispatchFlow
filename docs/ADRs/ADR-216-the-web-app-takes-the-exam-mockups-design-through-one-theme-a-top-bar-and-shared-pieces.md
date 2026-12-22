# ADR-216: The web app takes the exam mockups' design, through one theme, a top bar and shared pieces

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

The 1 December exam deck showed six mockups of the web app: planning, import, address fix, roster,
driver and reports. The app itself kept Mantine's default look, and only two of its screens were
built. Thirteen tickets of four people are about to build the rest, so a look not settled first
would be settled thirteen times.

These forces met ([#451][ISSUE-451]):

- **The pictures are design, not specification.** They predate decisions such as [ADR-172]'s partial
  import, they exist in English only, and some of their colours miss WCAG 2.2 AA ([NFR-46]): their
  grey text reaches 4.2:1 on the page's grey, and their amber route 1.6:1 on our map's parks.
- **The pictures have a top bar where [ADR-143] built a side menu.** It holds four areas and a switch
  of language. [ADR-143] decision 5 keeps the language on a Settings page and turned a switch in the
  header down.
- **`createTheme` reaches no CSS** ([ADR-143] decision 9), because Mantine writes its colours into a
  `<style>` element that [ADR-069]'s policy refuses.
- **The menu must lead to more pages than the pictures show.** Seven tickets ask for a menu entry of
  their own, and the usability study checks that a first-time dispatcher finds each.

## Decision

Decided on 22 December 2026.

1. **The pictures in `docs/design/` are the web app's design.** A screen takes its look from its
   picture. Where a requirement, an ADR or the screen's ticket differs from the picture, the picture
   gives way. `docs/design/README.md` says what each colour and each piece is for.
2. **The colours live in `src/styles/theme.css` alone,** as `--app-color-*` variables.
   - The same file points Mantine's own variables at them, so a component's plain `color="red"`,
     `"yellow"` or `"green"` takes the design's.
   - `createTheme` only names the primary colour, `brand`. Its value there fills a slot that Mantine
     checks and reaches no screen.
   - A screen writes no colour of its own.
3. **A colour that misses WCAG 2.2 AA gives way.** Text reaches 4.5:1 on every background it is
   written on, and a field's edge 3:1. `themeContrast.test.ts` reads `theme.css` and checks both, the
   variables Mantine's components read included, and that Mantine still has each of those.
   - **A driver's screen needs 7:1** ([NFR-138]), which the text and brand colours reach on white and
     the secondary text, `good`, `warning` and `refused` don't. [#240][ISSUE-240] gives those `--app-color-*`
     darker values for the driver's pages, in `theme.css`, so the shared pieces serve both.
4. **`routeColour(index)`, in `@dispatchflow/map-style`, is the one source of a route's colour**
   ([FR-148]).
   - It holds 30 colours, one for each index ([ADR-101]). The first five are the pictures', darkened.
   - Each reaches 3:1 on every land, park, water, building and road colour of our basemap, which a
     test reads from the basemap's own package.
   - Thirty colours can't all be told apart by eye, so a label always goes with one ([FR-240]).
5. **A top bar takes the side menu's place.** It holds the logo, the areas *Plan*, *Orders*,
   *Customers* and *Fleet*, the delivery date and the language switch.
   - `src/routes/areas.ts` lists the areas and their pages. An area with more than one page shows them
     in a row under the bar. A screen that needs a menu entry adds its page there, and its name to the
     strings of both languages.
   - *Orders* and *Fleet* open on a page that isn't built. The first screen built in each takes that
     page's place, and deletes it.
   - The delivery date shows on a page whose address holds a `$date`, and opens the same page at
     another date. It knows no feature, so a new page with a `$date` gets it with no work.
   - The name and role of the pictures wait for sign-in, and *Reports* for its screen.
   - The driver's picture has no bar. Whether a driver's page shows it is [#240][ISSUE-240]'s to settle.
6. **The language is chosen in the bar, `EN | עב`, and the Settings page goes.** This amends [ADR-143]
   decision 5, and the rest of that decision stands: the app opens in English, and the choice is kept
   under `dispatchflow.language` until [FR-124] keeps it on the account.
   - The page held nothing but the language, so it cost a menu item and a page change for one click.
   - Whoever can't read the open language finds a switch in the bar sooner than a menu item named in
     that language. Sign-in stands outside the shell ([ADR-144]), so [#206][ISSUE-206] shows the switch
     there too.
   - The language can now change with a form or a map open. So a form keeps a refusal's code and values,
     and the field words them as it renders, which amends [ADR-153] decision 2's error map. The map
     draws itself again where the user left it.
7. **Five shared pieces carry the look:** `PageHeader`, `Card`, `StatusBadge`, `NumberTiles` and
   `DataTable`, all in `src/components/`. A card's and a badge's colour is a `tone` (`plain`, `good`,
   `warning`, `refused`), and its words always say the same thing. A card can be outlined as the chosen
   one, and a table's row marked as selected or refused.
8. **A date that two layers need moves to `src/lib/`,** as [ADR-144] asks. The bar's date control and
   the planning screen share it, so `features/planning/planDate.ts` is now `lib/deliveryDate.ts`, and
   its `PlanDate` is `DeliveryDate`, the domain's own word. [ADR-153] decision 1 names the old file.

The font stays Heebo: the pictures' font has no Hebrew.

## Consequences

- **Easy:**
  - A screen's ticket lays out content and takes its look from the pieces.
  - A change of colour is one line, and a test says whether it can still be read.
  - The map and the lists can't give one route two colours.
- **Hard:**
  - `theme.css` sets Mantine's variables by name. A test fails when an upgrade renames one, but not
    when a component starts to read another, so compare the screens with the pictures after an upgrade.
  - The amber route is closer to brown on screen than in the picture: our basemap's parks are darker
    than the picture's.
- **Cost:** none in money, and no new dependency. The logo adds 22 KB.
- **Risk:** the pictures exist in English only, so the Hebrew layout is their mirror image and nobody
  has drawn it. The study's Hebrew sessions are its first real check.

## Alternatives considered

- **Each screen's ticket takes the look from its picture on its own.** Rejected: four people would
  build four sets of cards and badges, and the first screen merged would set the look by accident.
- **Keep the side menu and take only the colours.** It costs nothing now. Rejected: the bar gives the
  planning map 240 px more width, and the map is the screen's reason to exist.
- **Keep the Settings page beside the switch.** Rejected: two places for one choice. The page returns
  when there is something else to set.
- **Mantine's own `Paper` and `Badge`,** in place of `Card` and `StatusBadge`. Rejected: both take any
  colour, padding and radius, so each screen would choose its own, and a `Badge` writes in capitals.
- **A drop-down under each area,** in place of the row. Rejected: it hides what the study checks people
  can find, and needs a menu's keyboard handling.
- **Write the palette in `createTheme` and generate the CSS from it.** Rejected: a build step for some
  thirty values.
- **Let routes keep the pictures' colours, over a white casing.** The casing would give them 3:1.
  Rejected: a colour in a list or on a chart has no casing, and [FR-148] wants one colour everywhere.

## Revisit when

- Something else needs setting, such as the company's page ([FR-125]): bring a Settings page back.
- [FR-124] is built: the switch then writes to the account.
- The bar runs out of room at 1366 pixels ([NFR-67]), in either language.
- The usability study shows that people look for a page in another area than the one it is in.
- The company asks for dark mode, which needs a second set of values.

[ADR-069]: ADR-069-sign-in-and-transport-security.md
[ADR-101]: ADR-101-completed-plans-take-late-outcomes-as-revisions-and-routes-keep-an-index.md
[ADR-143]: ADR-143-the-web-app-shell-declares-routes-per-area-opens-in-english-and-renders-no-style-element.md
[ADR-144]: ADR-144-the-web-apps-features-stay-apart-and-its-lower-folders-never-import-upward.md
[ADR-153]: ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-172]: ADR-172-an-order-import-writes-its-valid-rows-and-keeps-its-rejected-rows-numbers-and-reasons.md
[FR-124]: ../requirements/requirements.md#company-users-and-roles
[FR-125]: ../requirements/requirements.md#company-users-and-roles
[FR-148]: ../requirements/requirements.md#dispatcher-views
[FR-240]: ../requirements/requirements.md#dispatcher-views
[ISSUE-206]: https://github.com/NaimElijah/DispatchFlow/issues/206
[ISSUE-240]: https://github.com/NaimElijah/DispatchFlow/issues/240
[ISSUE-451]: https://github.com/NaimElijah/DispatchFlow/issues/451
[NFR-46]: ../requirements/requirements.md#nfr-46
[NFR-67]: ../requirements/requirements.md#nfr-67
[NFR-138]: ../requirements/requirements.md#nfr-138
