# ADR-239: A user who never set a password can recover one, and new set-password links are limited to 5 an hour

- **Status:** Accepted
- **Date:** 2026-12-29

## Context

A new user gets a set-password link that works for 72 hours ([FR-294]). When it expires first, an
Admin sends a new one ([FR-424]). Two things about that were left open:

- **Whether "forgot password" works for someone who never set one.** [FR-386] speaks of a user who
  forgets a password. The domain already allows it: `UserAccount.issueLink` refuses a recovery link
  only to an account that is not active or holds no role. Without it, a company whose only Admin let
  the link expire needs the server step of [FR-292], at a second address, because the first still
  belongs to the account ([BR-45]).
- **How many new links an Admin can send.** Only the general limit of 120 calls a minute applies
  ([NFR-53]). [ADR-121] decision 10 limits email-change links because enough bounced links would get
  the company's sending suspended, and recovery emails would stop for everyone. The same holds here.

## Decision

Decided on 29 December 2026. This extends [ADR-036] and [ADR-071].

1. **A user who never set a password can ask for a recovery link** ([FR-426]). It is the same link
   under the same rules: it goes only to the address on the account ([BR-125]), works once and for an
   hour ([FR-345]), and counts toward the limits on recovery ([FR-172], [NFR-215]). The answer still
   says nothing about the account ([NFR-145]).
2. **An Admin's new set-password links are limited to 5 an hour per account they go to** ([FR-425]).
   The web adapter counts them with Bucket4j ([ADR-071]) and answers a request over the limit 429
   before it reaches the use case, as [ADR-121] has it for email-change links. The first link, sent
   when the account is opened, is not counted.

## Consequences

- **Easy:** a user whose link expired gets in without waiting for an Admin. The server step is left
  for a wrong or unreachable mailbox.
- **Easy:** the domain does not change.
- **Hard:** the 72 hours no longer bound how long a mistyped address is of use. Whoever holds it can
  ask for a recovery link until an Admin corrects the address or deactivates the account. For a
  mistyped Admin while the company has two active Admins or fewer, only the written request does it
  ([FR-346], [FR-387], [BR-19]).
- **Hard:** a restore blanks the passwords changed since the backup ([NFR-274]), and Admins confirm
  each account before a set-password link goes to it ([NFR-283]). A recovery link does not wait for
  that, for a forgotten password as for a blanked one, so it could reach an old mailbox first. The
  restore's own design has to settle this before the pilot.
- **Cost:** one more bucket in the web adapter.
- **Risk:** opening accounts sends links too, with only the general limit. An Admin's session taken
  over by someone else can still send many emails that way.

## Alternatives considered

- **Refuse recovery until a password is set.** Rejected: it would lock out a company's only Admin over
  a missed email, and need a new refusal in the domain.
- **A set-password link that works for longer.** Rejected: it leaves a working link in every new
  user's mailbox for longer, to help the few who miss it.
- **Count the links per Admin who sends them.** Rejected: an Admin renewing the links of a whole team
  would reach the limit, while several Admins could still send to one dead address.

## Revisit when

- The restore is built. Decide whether recovery waits for the Admins' confirmation.
- The email provider warns about bounced emails. Limit the links sent when accounts are opened too.
- Someone other than the intended user sets a password through a recovery link sent to a mistyped
  address.

[ADR-036]: ADR-036-one-account-per-person-signed-in-by-email.md
[ADR-071]: ADR-071-api-rate-limits-in-process-with-bucket4j.md
[ADR-121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[BR-19]: ../requirements/requirements.md#access
[BR-45]: ../requirements/requirements.md#access
[BR-125]: ../requirements/requirements.md#access
[FR-172]: ../requirements/requirements.md#company-users-and-roles
[FR-292]: ../requirements/requirements.md#company-users-and-roles
[FR-294]: ../requirements/requirements.md#company-users-and-roles
[FR-345]: ../requirements/requirements.md#company-users-and-roles
[FR-346]: ../requirements/requirements.md#company-users-and-roles
[FR-386]: ../requirements/requirements.md#company-users-and-roles
[FR-387]: ../requirements/requirements.md#company-users-and-roles
[FR-424]: ../requirements/requirements.md#company-users-and-roles
[FR-425]: ../requirements/requirements.md#company-users-and-roles
[FR-426]: ../requirements/requirements.md#company-users-and-roles
[NFR-53]: ../requirements/requirements.md#nfr-53
[NFR-145]: ../requirements/requirements.md#nfr-145
[NFR-215]: ../requirements/requirements.md#nfr-215
[NFR-274]: ../requirements/requirements.md#nfr-274
[NFR-283]: ../requirements/requirements.md#nfr-283
