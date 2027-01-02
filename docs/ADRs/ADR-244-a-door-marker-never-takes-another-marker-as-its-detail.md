# ADR-244: A door marker never takes another marker as its detail

- **Status:** Accepted
- **Date:** 2027-01-02

## Context

`AddressDetails` cuts an address's door details before it is looked up, so that a door code never
leaves Israel ([NFR-288], a Must). By [ADR-205] decision 2, an apartment, floor or entrance marker is
cut with "the one word after it". When that word was a code marker, the cut took the marker and left
the code:

| Typed | Sent to the geocoder |
|---|---|
| `הרצל 30, כניסה: קוד 1234, אופקים` | `הרצל 30 1234 אופקים` |
| `הרצל 30, כניסה הקוד 1234, אופקים` | `הרצל 30 1234 אופקים` |
| `הרצל 30, כניסה קוד12-34, אופקים` | `הרצל 30 34 אופקים` |
| `Herzl 30, apt code 1234, Ofakim` | `herzl 30 1234 ofakim` |

An apartment's number stayed behind in the same way: `כניסה דירה 4` left the `4`. A security review
found it on 2027-01-02, and [ADR-205] says to revisit its rule when such an address is found. No real
customer's address has been sent: only public and invented ones are used before [Q-42].

## Decision

Decided on 2027-01-02. This amends [ADR-205] decisions 1 and 2, whose other parts stand.

1. **The one word after a marker is never another marker.** When another marker starts right after one,
   alone, after a prefix letter or stuck to its number, the first is cut alone and the second with its
   own detail. So `כניסה קוד 1234` goes whole.
2. **It holds for every kind of marker.** A code marker still takes its digits within 3 words first.
   Only with no such digits does it take one word, and then not another marker.

`AddressDetailsTest` has a row for each address above, and for two markers in a row of other kinds.

## Consequences

- **Easy:** no order of markers leaves a code or an apartment's number behind. On 2027-01-02 the class
  was run on 53,792 addresses, with up to two other markers before each form of a code, and none sent
  any part of it.
- **Hard:** nothing; the rule is one check where the word after a marker is cut.
- **Cost:** in a list of empty details, such as `דירה, כניסה, אופקים`, the second marker now takes the
  town. One empty marker before the town already did. The match quality flags such an answer.
- **Risk:** a code with no code marker before it can still be sent, as [ADR-205] says.

## Alternatives considered

- **Only a code marker is never taken.** Rejected: it would leave the apartment's number in
  `כניסה דירה 4`, which [NFR-288] also keeps from the geocoder.
- **More two-word markers, such as `כניסה קוד`.** Rejected: it takes one for each pair, in each form.

## Revisit when

- An address whose door details still reach a provider is found.

[ADR-205]: ADR-205-a-door-codes-cut-reaches-its-digits-and-a-marker-stuck-to-its-number-is-cut.md
[NFR-288]: ../requirements/requirements.md#nfr-288
[Q-42]: ../requirements/requirements.md#open-questions
