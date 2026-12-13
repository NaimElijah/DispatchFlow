# ADR-186: The usability study's questionnaire runs in Google Forms and collects only a participant's code

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

The usability study ([FR-48]) asks each participant a few background questions, two questions after
each task, and the System Usability Scale (SUS) at the end, and reports the SUS with no pass mark
([FR-343]). Until the company's dispatcher is available, its participants are classmates and a
stand-in dispatcher, on synthetic data ([FR-344]). [TS §19] puts "the SUS questionnaire in a form"
and keeps the recordings and raw answers out of the repository ([Q-60], [NFR-50]), but names no form
tool. #151 left the choice open: [NFR-209] (hosting in Israel) covers the product's server and data,
not a study form, yet the answers come from people, so the choice needs the same care.

What the form must hold, and what a service would do with it:

- **The answers are ratings and short comments.**
  - The SUS has ten items scored 1 to 5, and its score needs nothing else (Brooke 1996).
  - After each task, the Single Ease Question asks for a rating from 1 to 7 (Sauro and Dumas 2009),
    with one open question.
  - Three open questions end the session, and four background questions open it.
  - None of these needs a name. A form also records the time each response is sent.
- **The answers are pseudonymous personal data.** Each carries a participant's code. A code links to
  a name only on the paper consent forms, until they are shredded. A comment may also name someone,
  by mistake.
- **The first round is small.** #151's plan has five participants: four classmates and one stand-in
  dispatcher, none on the team. A later round adds the company's dispatcher ([FR-344]).
- **Google keeps a personal account's data wherever it chooses.** Its privacy policy says: "We
  maintain servers around the world and your information may be processed on servers located
  outside of the country where you live." A personal account offers no choice of region.
- **Google Forms needs no account from a respondent** unless *Limit to 1 response* is on or the form
  collects verified email addresses. With email collection set to *Do not collect* and the limit
  off, anyone answers without signing in. Anyone who has the form's link can then send answers.
- **The data inventory** ([NFR-72], [NFR-217]) lists the personal data DispatchFlow keeps and the
  company data it sends out. A study form holds neither. [TS §13] also lists the services the team
  itself uses, such as GitHub, with what each receives.
- **The root `CLAUDE.md` says "Company and personal data stay in Israel".** It cites [NFR-209] and
  governs what the product's code sends. The study's answers are personal data that the product
  never holds.

## Decision

Decided on 2026-12-10.

1. **The questionnaire runs in Google Forms,** in two forms, one Hebrew and one English. Each is
   built from its Markdown text in `docs/research/usability/` (`he/questionnaire.md`,
   `en/questionnaire.md`). A question changes in the Markdown first, and the form follows it.
2. **The forms collect no name, no email and no other identity, and only the facilitator reads
   them.**
   - They live on the facilitator's own Google account, with 2-step verification on and no
     collaborators.
   - *Collect email addresses* is set to *Do not collect*, and *Limit to 1 response* is off.
   - No question takes a file, and a response can't be edited after it is sent.
   - The first question holds the participant's code, P1 to P8. The facilitator fills it in by
     opening that code's pre-filled link, so a participant never picks a code.
   - The form's description and each open question tell the participant not to write a name.
   - *Accepting responses* is on only while a session runs.
   - The forms' links never go into the repository or a chat.
3. **The consent forms, the only place a name meets a code, stay on paper** with the facilitator.
   They never go into a form or into the repository.
4. **The responses are deleted permanently once the round's results are published,** and at the
   latest 30 days after the round's last session.
   - Any sheet or download of them goes too, and Google Drive's trash is emptied.
   - The published results hold group figures and paraphrases only: no row, code or verbatim quote
     of one participant, and no figure that could give away one person's answer (the study plan's
     section 9).
5. **This is a bounded exception to keeping personal data in Israel, for the study only.**
   - Google Forms is not a service of the product: it receives no company data and no data of the
     product's users. So it is not an exception to [NFR-209] under [NFR-262], whose list of the
     product's services stays at five, and the data inventory doesn't list it.
   - The root `CLAUDE.md`'s line on personal data still applies in spirit. This decision accepts
     pseudonymous answers on Google's servers on three conditions: each participant's written
     consent, which names Google and the place; no name, email or code key in the form; and
     deletion within 30 days.
   - [TS §13] lists Google Forms beside the other services the team uses.

## Consequences

- **Easy:**
  - The forms score themselves into one table per language.
  - A participant answers on the study laptop between tasks, with no account.
  - Only pseudonymous answers leave the laptop: a code, the background answers, the ratings, short
    comments, and the time each form was sent.
- **Hard:**
  - The two forms have to be kept the same as their Markdown text by hand.
  - A participant who writes a name in a comment puts it on Google's servers until the responses are
    deleted. The facilitator leaves it out of any paraphrase, and the 30-day rule bounds how long it
    stays.
- **Cost:** none. A free Google account holds both forms.
- **Risk:**
  - The company's dispatcher is one known person, so a code alone identifies them, and their answers
    would be a real person's data held outside Israel. That is the first trigger below.
  - Anyone who learns a form's link can send forged answers. Accepting responses only during
    sessions, and checking that each response's time falls inside its session, limit it.

## Alternatives considered

- **Paper sheets, typed into the results by hand.** Nothing leaves the room, at about ₪10–25 of
  printing a round (an estimate, not a checked price). Not chosen: every SUS is scored by hand, ten
  items per person, and a typing slip changes a score unseen. Paper stays the fallback named in
  *Revisit when*.
- **A spreadsheet on the study laptop,** with a list for each answer and the SUS formula built in,
  kept outside the repository. Nothing leaves the laptop, and the scoring is automatic. Not chosen:
  the participant would answer in spreadsheet cells, with no question shown one at a time, nothing
  that stops a skipped rating, and no Hebrew right-to-left form. It is the natural choice for the
  company's round, below.
- **Microsoft Forms through the university's account.** Where it stores answers depends on the
  university's tenant, which the team can't see. Not chosen: it is no better known than Google, and
  it ties the forms to one member's student account.
- **A form served by DispatchFlow itself.** Rejected: it builds a survey feature that no requirement
  asks for, inside the product, for five people.

## Revisit when

- **The company's dispatcher takes part.** Their answers are a known person's. Before that round
  starts:
  - move it to paper, to a spreadsheet on the study laptop, or to a service that keeps data in
    Israel;
  - wait for [Q-42]'s legal advice on personal data;
  - publish no figure that rests on that person alone.
- **A form must hold anything that identifies a person,** such as a name, an email or a role that
  only one person has.
- **A round grows past about 20 participants,** or the team runs rounds often enough that a survey
  tool of its own pays for itself.

[FR-48]: ../requirements/requirements.md#research-and-evaluation
[FR-343]: ../requirements/requirements.md#research-and-evaluation
[FR-344]: ../requirements/requirements.md#research-and-evaluation
[NFR-50]: ../requirements/requirements.md#nfr-50
[NFR-72]: ../requirements/requirements.md#nfr-72
[NFR-209]: ../requirements/requirements.md#nfr-209
[NFR-217]: ../requirements/requirements.md#nfr-217
[NFR-262]: ../requirements/requirements.md#nfr-262
[Q-42]: ../requirements/requirements.md#open-questions
[Q-60]: ../requirements/requirements.md#open-questions
[TS §13]: ../architecture/tech_stack.md#13-outside-services-and-where-data-goes
[TS §19]: ../architecture/tech_stack.md#19-documentation-and-diagrams
