# ADR-186: The usability study's questionnaire runs in Google Forms and collects only a participant's code

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

The usability study ([FR-48]) asks each participant two questions after each task and the System
Usability Scale (SUS) at the end, and reports the SUS with no pass mark ([FR-343]). Until the
company's dispatcher is available, its participants are classmates and a stand-in dispatcher, on
synthetic data ([FR-344]). [TS §19] puts "the SUS questionnaire in a form" and keeps the recordings
and raw answers out of the repository ([Q-60], [NFR-50]), but names no form tool. #151 left the
choice open: [NFR-209] (hosting in Israel) covers the product's server and data, not a study form,
yet the answers come from people, so the choice needs the same care.

What the form must hold, and what a service would do with it:

- **The answers are ratings and short comments.** The SUS has ten items scored 1 to 5, and its score
  needs nothing else (Brooke 1996). After each task, the Single Ease Question asks for a rating from
  1 to 7 (Sauro and Dumas 2009), with one open question. Nothing in them needs a name.
- **The first round is small.** #151's plan has five participants: four classmates and one stand-in
  dispatcher, none on the team. A later round adds the company's dispatcher ([FR-344]).
- **Google keeps a personal account's data wherever it chooses.** Its privacy policy says: "We
  maintain servers around the world and your information may be processed on servers located
  outside of the country where you live." A personal account offers no choice of region.
- **Google Forms needs no account from a respondent** unless *Limit to 1 response* is on or the form
  collects verified email addresses. With email collection set to *Do not collect* and the limit
  off, anyone answers without signing in.
- **The data inventory** ([NFR-72], [NFR-217]) lists the personal data DispatchFlow keeps and the
  company data it sends out. A study form holds neither. [TS §13] also lists the services the team
  itself uses, such as GitHub, with what each receives.

## Decision

Decided on 2026-12-10.

1. **The questionnaire runs in Google Forms,** in two forms, one Hebrew and one English. Each is
   built from its Markdown text in `docs/research/usability/` (`he/questionnaire.md`,
   `en/questionnaire.md`). A question changes in the Markdown first, and the form follows it.
2. **The forms collect no name, no email and no other identity.**
   - *Collect email addresses* is set to *Do not collect*, and *Limit to 1 response* is off.
   - No question takes a file, and a response can't be edited after it is sent.
   - The first question asks for the participant's code, P1 to P5, which the participant reads off
     their card.
   - Each open question tells the participant not to write a name.
3. **The consent forms and the list that links each code to a name stay on paper,** with the
   facilitator. Neither goes into a form or into the repository.
4. **The responses are deleted once the round's results merge,** and at the latest 30 days after the
   round's last session. Any sheet linked to the form goes too. The results file keeps each code with
   its scores and ratings, and quotes a comment only with any name taken out.
5. **Google Forms is not a service of the product.** It receives no company data and no data of the
   product's users, so it is not an exception to [NFR-209] under [NFR-262], and the data inventory
   doesn't list it. [TS §13] lists it beside the other services the team uses.

## Consequences

- **Easy:** the forms score themselves into one table per language, and a participant answers on the
  study laptop between tasks with no account. Only a code and ratings leave the laptop.
- **Hard:** the two forms have to be kept the same as their Markdown text by hand. A participant who
  writes their name in a comment puts it on Google's servers until the responses are deleted. The
  facilitator takes the name out of any quote, and the 30-day rule bounds how long it stays.
- **Cost:** none. A free Google account holds both forms.
- **Risk:** the company's dispatcher is one known person, so their code alone identifies them. Their
  answers would be a real person's data, held outside Israel. That is the first trigger below.

## Alternatives considered

- **Paper sheets, typed into the results by hand.** Nothing leaves the room, at about ₪10–25 of
  printing a round (an estimate, not a checked price). Rejected for the stand-in rounds: every SUS
  is scored by hand, ten items per person, and a typing slip changes a score unseen. Paper stays the
  fallback named in *Revisit when*.
- **Microsoft Forms through the university's account.** Where it stores answers depends on the
  university's tenant, which the team can't see. Rejected: no better known than Google, and it ties
  the forms to one member's student account.
- **A form served by DispatchFlow itself.** Rejected: it builds a survey feature that no requirement
  asks for, inside the product, for five people.

## Revisit when

- The company's dispatcher takes part. Their answers are a known person's, so move that round to
  paper, or to a service that keeps data in Israel, before it starts.
- A form must hold anything that identifies a person, such as a name, an email or a role that only
  one person has.
- A round grows past about 20 participants, or the team runs rounds often enough that a survey tool
  of its own pays for itself.

[FR-48]: ../requirements/requirements.md#research-and-evaluation
[FR-343]: ../requirements/requirements.md#research-and-evaluation
[FR-344]: ../requirements/requirements.md#research-and-evaluation
[NFR-50]: ../requirements/requirements.md#nfr-50
[NFR-72]: ../requirements/requirements.md#nfr-72
[NFR-209]: ../requirements/requirements.md#nfr-209
[NFR-217]: ../requirements/requirements.md#nfr-217
[NFR-262]: ../requirements/requirements.md#nfr-262
[Q-60]: ../requirements/requirements.md#open-questions
[TS §13]: ../architecture/tech_stack.md#13-outside-services-and-where-data-goes
[TS §19]: ../architecture/tech_stack.md#19-documentation-and-diagrams
