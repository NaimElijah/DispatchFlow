# Docs

What the system must do, how it is built, and why.

| Path | States | Rule |
|---|---|---|
| `requirements/requirements.md` | What the system must do | Intent, not observation |
| `requirements/use-cases.md` | Each use case step by step: actors, flows, failures, diagrams | Expands the `UC-` rows; cites rows by ID and copies none of their text; changes in the same pull request as the row it expands |
| `requirements/use-cases.html` | The same use cases as a visual page | Built from `use-cases.md` by a script not in the repository; kept in step with it, by hand until the script is committed, and its Content-Security-Policy meta stays |
| `architecture/` | How it is built, as it is today | Descriptive, never aspirational; the two decided designs below are the exception |
| `architecture/tech_stack.md` | The decided tools and versions, and when each is adopted | Tools and versions only |
| `architecture/domain_layer/` | The decided domain model: contexts, aggregates, events, language | The one home of the model |
| `architecture/layers_visual.html` | The core's Java types by layer and bounded context, as a visual page | Generated from the source at the commit it names, by a script not in the repository; a hand edit is noted in its footer until the script is committed; adapters not built yet are drawn as `tech_stack.md` plans them and marked so; decides nothing |
| `architecture/ADD/` | The course's Application Design Document (ADD), in two versions that differ in the hosting | A dated snapshot. Its `README.md` says which version to submit and how the parts fit. A diagram another document owns is read from there at the build and never copied; its own and reduced ones are written in its chapters. The PDFs are built from its Markdown by a script not in the repository, so an edit to the Markdown goes with new PDFs |
| `roadmap.md` | When each part is built: the course calendar, the milestones, the Alpha and its demo script, and who the team waits on | Dates and schedule only; it names the rows and ADRs it schedules and copies none of them |
| `ADRs/` | Why each decision was taken | Append-only |
| `guides/{he,en}/`, `architecture/generated/` | Placeholders ([ADR-130]): the user guides and the generated module diagrams ([TS §19][TS-19]) | Each is filled by the work that produces its files |
| `research/usability/` | The usability study (FR-48): its plan, task scripts, questionnaire and consent text, the dry run's findings and each round's results | `.gitignore` tracks only those files by name. Recordings, form responses, consent forms, filled observer sheets and per-participant scores stay on the study laptop, never here (Q-60, NFR-50; study plan §10). A round's results are group figures and paraphrases only, never a row, code or verbatim quote of one participant. The questionnaire's Markdown is the source of its Google Forms, so a question changes there first ([ADR-186]) |
| `operations/` | What running the system needs: the data inventory, the runbook and the ASVS self-check (`tech_stack.md`) | `data-inventory.md` is NFR-72's and NFR-217's inventory; the other files are written by the work that needs them |
| `requirements/ARD/` | The Application Requirements Document (ARD), as a PDF | Built outside the repository; the PDF is the only file here |
| `presentations/` | The proposal (`proposal/`), the 10 November ARD presentation (`10Nov/`), the 1 December exam deck with its study guide (`meeting_1Dec/`) and the 29 December Hackathon goals (`Hackathon/`) | Dated snapshots, never kept current |
| `design/` | The web app's design: pictures of six screens from the 1 December exam deck, and a `README.md` on building a screen from its colours and shared pieces | A web screen takes its look from its picture; where the screen's ticket differs from the picture, the ticket wins ([ADR-216](ADRs/ADR-216-the-web-app-takes-the-exam-mockups-design-through-one-theme-a-top-bar-and-shared-pieces.md)). The colours' values are `theme.css`'s, never copied here |
| `brand/` | The DispatchFlow logo, its variants and its colour and type sheet | The sheet's fonts are the logo's only; the apps use Heebo ([ADR-143](ADRs/ADR-143-the-web-app-shell-declares-routes-per-area-opens-in-english-and-renders-no-style-element.md)) |

`architecture.md` is the overview. `bounded-contexts.md` and `optimization-engine.md` describe the
domain layers that are built and point to the design sections that define their topics.
`data-model.md` describes the tables the migrations build, and `code-structure.md` the layout.
`architecture/domain_layer/domain_layer_visual_guide.md` is the one file in its folder that decides
nothing: a visual map of the domain layer as built, for reading the code. The domain document wins
wherever the two differ.

## ADRs

- File name: `ADR-NNN-short-kebab-title.md`, with the next free number, zero-padded.
- Sections, in this order:
  - the title, `# ADR-NNN: <the decision as a sentence>`;
  - **Status** and **Date**. Status is one of:
    - `Proposed`, or `Proposed; would extend ADR-NNN`, `Proposed; would amend ADR-NNN` or
      `Proposed; would supersede ADR-NNN`;
    - `Accepted`, or `Accepted; extended by ADR-NNN` or `Accepted; amended by ADR-NNN`;
    - `Superseded by ADR-NNN`.

    *Extended* means the later ADR adds to this one without changing course. *Amended* means it
    replaces part of this one and the rest stands. *Superseded* means it replaces this one whole.
    A Proposed ADR that would change an accepted one takes the matching `would …` form. One
    Status may combine relations, for example
    `Proposed; would supersede ADR-008 and amend ADR-006`. The accepted ADR keeps its status until
    the new one is accepted. Then one commit changes both statuses (the old one takes the matching
    status above), the `ADR pending` markers the new ADR settles, and the `ADRs/README.md` rows;
  - Context, Decision, Consequences (**Easy:**, **Hard:**, **Cost:**, **Risk:**), Alternatives
    considered, and Revisit when.
- Never rewrite an accepted ADR. A wrong fact or a renamed type in one is corrected by a later ADR
  that says so or maps the names, as ADR-168, ADR-171 and ADR-174 do; only its Status line and the
  root's pointer and wording fixes change it in place. To change course, write a new one and mark
  the old one `Superseded by ADR-NNN`, or `Accepted; amended by ADR-NNN` when only part changes.
- Add a row to `ADRs/README.md` in the same change.
- Links to other ADRs and to requirements go at the bottom, reference-style. Requirement links
  copy the row's definition at the bottom of `requirements.md`. An NFR has its own anchor
  (`../requirements/requirements.md#nfr-21`). An FR, BR, Q or UC row links to the section that
  holds it (`../requirements/requirements.md#plan-lifecycle-and-publishing`).

## Writing

- Plain English and short sentences. Back every claim with a number, a file or a link; avoid
  words like "robust", "seamless" and "powerful".
- One topic, one document for the decided design. The decided domain model lives only in
  `architecture/domain_layer/` and the decided tools and versions only in
  `architecture/tech_stack.md` ([TS §19][TS-19]), and the milestones and dates only in
  `roadmap.md`. The others link; they never copy. Beyond what the domain document and the ADRs
  decide, a table layout or a step-by-step flow is written down by the migration or the code that
  builds it, not ahead of it. A description of today's tree names today's versions.
- Mermaid diagrams use no colours, so they read in light and dark themes.
- Before naming a version, a flag or a file, check it in the repository.

[TS-19]: architecture/tech_stack.md#19-documentation-and-diagrams
[ADR-130]: ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md
[ADR-186]: ADRs/ADR-186-the-usability-questionnaire-runs-in-google-forms-and-collects-only-a-participant-code.md
