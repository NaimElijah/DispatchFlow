# About this document

DispatchFlow plans the daily delivery routes of one delivery company, and will re-plan them when the day
goes wrong. This Application Design Document (ADD) describes how it is built. What it must do is in our
Application Requirements Document (ARD) of 12 November 2026.

**It describes the whole system, and says what runs today.** Every part carries one of two labels:

- `Built in the Alpha`: it runs today, on a laptop, with synthetic data.
- `Designed, not built yet`: it is decided, and nothing a user does reaches it yet. Where its classes and tables
  already exist, the text adds *written, not connected yet*.

**Words and numbers.** To *solve* a date is to compute its routes. The *validator* is the code that checks a result
against every rule. A *leave-at-door order* may be left without anyone signing for it. A number such as BR-07 (a
business rule) or FR-419 (a requirement) points to `docs/requirements/requirements.md` in our repository, of which
the ARD prints a part.

**No section of the faculty's template is left out.** Its three conditional ones apply to us: we use a
relational database (3.3), and both events (4.2) and states (4.3) drive the system. To stay within 30 pages
we print the sequence diagrams of five of the fourteen use cases, and the class diagrams of the two central
modules. The rest are in the project's repository, github.com/NaimElijah/DispatchFlow (public), under `docs/`.

## What changed since the ARD

Table 0.1 lists the decisions that changed, and the paragraph under it covers the hosting.

**Table 0.1.** Decisions that differ from the ARD, and why.

| The ARD said | Now | Why |
|---|---|---|
| One bad row rejects the whole orders file | The valid rows are imported, and each rejected row is listed with its reason | One typing mistake shouldn't hold up a whole day's orders |
| GovMap finds an address's coordinates | Esri's geocoding service does, in the mode that allows storing its results | GovMap's search runs only in a browser, and its terms bar storing the results without written permission. Esri works outside Israel, so this adds an exception to keeping data in the country |
| A solve takes up to 45 seconds | 60 seconds by default, and the screen no longer asks | One limit has to serve every day, so we took the longest we allow. On three full-size test days it gave the same result as 45 seconds (Section 7.2) |
| jOOQ and Java 21 | JPA with Hibernate, and Java 25 | The domain classes map straight to tables, with less code to write by hand |
| A leave-at-door order may be served outside its time window, at a cost | For now its window is as strict as any other | The first solver keeps to one kind of window. The validator already knows the looser rule |
| npm builds the web app | pnpm does, for the web app and its shared packages. The phone app still uses npm | pnpm refuses an import that no package declares |

[Hosting part: what changed since the ARD](../hosting-aws/since-the-ard.md)
