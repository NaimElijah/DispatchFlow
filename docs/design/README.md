# The web app's design

These six pictures are how the web app looks ([ADR-216]). They come from the 1 December exam deck.
Their names and figures are sample data.

| Picture | Screen | Its tickets |
|---|---|---|
| [`planning.png`](planning.png) | Planning | #188, #233, #234, #235, #236, #459 |
| [`import.png`](import.png) | Importing the day's orders | #224, #231 |
| [`address-fix.png`](address-fix.png) | Fixing a doubtful address | #220, #227 |
| [`fleet-roster.png`](fleet-roster.png) | The fleet for a date | #226 |
| [`driver-route.png`](driver-route.png) | The driver's two screens | #240, #241 |
| [`reports.png`](reports.png) | The daily summary | #237 |

## Build a screen

1. Open the screen's picture, and the Design section of its ticket. Where the two differ, the ticket
   wins.
2. Start with `PageHeader`, then put the content in `Card`s. Use the pieces below before you write
   one of your own.
3. If the screen needs a menu entry, add its page to `src/routes/areas.ts` and its name to the
   `navigation` strings of both languages. The row under the top bar shows an area's pages once it has
   two.
4. Take every colour from the theme. Position with logical properties (`inline-start`, never `left`),
   so Hebrew mirrors by itself.
5. Compare the screen with its picture at 1366×768, in English and mirrored in Hebrew. A driver
   screen is compared at a phone's size.

A screen without a picture, such as a depot's form, follows the same steps and takes its look from
the shared fields.

## The shared pieces

They are in `src/frontend/web/src/components/`.

| Piece | Use it for |
|---|---|
| `PageHeader` | The top of every page: its path, its heading, a badge beside it, and its buttons |
| `Card` | Every box of content. Its `tone` tints it: `good`, `warning` or `refused`. `outlineColour` outlines the chosen one, such as a route's card in its route's colour |
| `StatusBadge` | A state in a small pill, always in words, or how many cards a heading has |
| `NumberTiles`, `NumberTile` | The figures that sum a screen up, each with its name and an optional second line |
| `DataTable` | Every list of rows. `markOf` marks a row as `selected` or `refused`; `onRowClick` lets a row be chosen, with a button in one of its cells for the keyboard; `aroundRow` puts something around a row, such as a form's state and its refusal under it. It scrolls in a box of its own when it is too wide, so put no scrolling box around it |
| Mantine's `Button` | The page's one main action is filled. The others are `variant="default"` |
| Mantine's `Alert` | A message about what just happened: `color="green"`, `"yellow"` or `"red"` |

## The colours

They are the variables of `src/frontend/web/src/styles/theme.css`, which holds their values.

| Variable | Use it for |
|---|---|
| `--app-color-brand`, `-brand-tint` | The main action, the open menu item, the selected row |
| `--app-color-text`, `-text-secondary` | Text, and labels, paths and hints |
| `--app-color-page`, `-card`, `-table-head` | The page, what lies on it, and a table's heading |
| `--app-color-line`, `-field-line` | A card's or a table's line; the edge of what can be clicked or typed in |
| `--app-color-accent` | A step in progress, with `--app-color-text` on it, never white |
| `--app-color-good`, `-warning`, `-refused` | Text that says so. Each has a `-tint` for a card, a `-badge` for a pill and a `-line` for an edge |

- **A route's colour** is `routeColour(index)`, from `@dispatchflow/map-style`, on the map and
  everywhere else. Its label, the index itself, always goes with it (FR-240).
- **A layer on the map** can't read a CSS variable, so it takes a colour through
  `themeColour('--app-color-…')`, from `components/map/`.
- **A new text colour or background** joins the list in `themeContrast.test.ts`, which holds text to
  4.5:1 (NFR-46).
- **A driver's screen** needs 7:1 (NFR-138). On white, `--app-color-text` and `--app-color-brand` reach
  it, and `-text-secondary`, `-good`, `-warning` and `-refused` don't. #240 gives those darker values
  on the driver's pages, in `theme.css`.

## What differs from the pictures in every screen

- The grey text and all five route colours are darker, the amber most of all, and a field has a
  visible edge.
- The font is Heebo, which has Hebrew.
- A date is written DD/MM/YYYY (NFR-68).
- The bar has no name or role until sign-in (#206), and no *Reports* until #237.
- An area with several pages lists them in a row under the bar.
- No English text says *solve*, as `planning.png` does: the button is *Plan routes*, then *Plan routes
  again* ([DL §17][DL-17]).

[DL-17]: ../architecture/domain_layer/domain_layer_design.md#17-ubiquitous-language
[ADR-216]: ../ADRs/ADR-216-the-web-app-takes-the-exam-mockups-design-through-one-theme-a-top-bar-and-shared-pieces.md
