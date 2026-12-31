# Application Design Document (ADD)

The course's design document, in two full versions. They differ only in where
DispatchFlow is hosted, because the university hasn't yet answered whether it gives the project a virtual
machine.

| Version | Submit it when | The decision behind it |
|---|---|---|
| [DispatchFlow_ADD_AWS.pdf](DispatchFlow_ADD_AWS.pdf) | The university declines, or hasn't answered by the deadline | [ADR-078](../../ADRs/ADR-078-hosting-on-one-aws-vm-in-tel-aviv-built-with-terraform.md) and [ADR-080](../../ADRs/ADR-080-team-accounts-stand-in-when-there-is-no-company.md), accepted |
| [DispatchFlow_ADD_University_VM.pdf](DispatchFlow_ADD_University_VM.pdf) | The university approves the machine, and ADR-240 is accepted | [ADR-240](../../ADRs/ADR-240-the-course-version-runs-on-a-university-vm-and-aws-stays-the-design-for-a-company.md), proposed |

## What is where

| Path | Holds |
|---|---|
| `chapters/` | The text of both versions, one file a chapter |
| `hosting-aws/`, `hosting-university-vm/` | The parts that differ: what changed since the ARD, section 2.4, losing the server, and the tests of the five requirements that depend on it |
| `images/` | The screenshots and mockups of chapter 6 |

- A line `[Hosting part: …]` in a chapter is where the build puts that version's part.
- A figure's line, `[Figure …]` with a comment under it, names the document that owns the diagram. The
  build reads the diagram from there, so change it there and never copy it here.
- Edit the Markdown, never a PDF. The build script isn't in the repository, so ask for a new build after an
  edit, and commit both PDFs with it.

## Once the hosting is decided

Delete the other version's PDF and its `hosting-…` folder. If the university's machine is chosen, accept
ADR-240 in the same change, with the statuses it names, and reword the sentences in
`hosting-university-vm/deployment.md` that say the machine isn't approved yet and what isn't known. If AWS is
chosen, ADR-240 isn't taken.

Before submitting, rename the PDF so that its name doesn't mention a version.

The document describes `dev` on the day it was built, and isn't kept current after it is submitted.
