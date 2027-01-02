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

An apartment's number stayed behind in the same way: `כניסה דירה 4` left the `4`. So it did where the
marker table had gaps: it held `apt no` but not `flat no`, and `דירה מספר` but not `דירה מס`.

A security review found all of it on 2027-01-02, and [ADR-205] says to revisit its rule when such an
address is found. No real customer's address has been sent: only public and invented ones are used
before [Q-42].

## Decision

Decided on 2027-01-02. This amends [ADR-205] decisions 1 to 3, whose other parts stand.

1. **The one word after a marker is never another marker.** When another marker starts right after one,
   alone, after a prefix letter or stuck to its number, the first is cut alone and the second with its
   own detail. So `כניסה קוד 1234` goes whole.
2. **It holds for every kind of marker.** A code marker still takes its digits within 3 words first.
   Only with no such digits does it take one word, and then not another marker.
3. **More two-word markers:** `flat no`, `entrance no`, each of the five Latin markers followed by
   `number`, and `דירה מס`, `קומה מס` and `כניסה מס`, which are written with no geresh.

`AddressDetailsTest` has a row for each address above, for two markers in a row of other kinds, and
for each marker of decision 3.

## Consequences

- **Easy:** no order of markers leaves a code or an apartment's number behind. On 2027-01-02 the class
  was run on 119,072 addresses, with up to two other markers before each form of a code, and none
  sent any part of it.
- **Hard:** nothing; the rule is one check where the word after a marker is cut.
- **Cost:** in a list of empty details, the second marker now takes what follows: the town in
  `דירה, כניסה, אופקים`, and the street with its number in `כניסה, קוד, הרצל 30, אופקים`. One empty
  marker already did that. The match quality usually flags the answer, but not when the street and
  number alone match one house well, in whatever town.
- **Risk:** some forms still reach the geocoder: a code with no code marker, as [ADR-205] says, a
  second code after a joining word (`קוד 1234 או 5678`), a code more than 3 words after its marker,
  and `דירה ה-4`. Cutting them would take the street's number from other addresses, so each needs a
  decision before the first real address is geocoded (#595).

## Alternatives considered

- **Only a code marker is never taken.** Rejected: it would leave the apartment's number in
  `כניסה דירה 4`, which [NFR-288] also keeps from the geocoder.
- **A two-word marker for each pair, such as `כניסה קוד`.** Rejected: it takes one for every pair, in
  every form.

## Revisit when

- An address whose door details still reach a provider is found.

[ADR-205]: ADR-205-a-door-codes-cut-reaches-its-digits-and-a-marker-stuck-to-its-number-is-cut.md
[NFR-288]: ../requirements/requirements.md#nfr-288
[Q-42]: ../requirements/requirements.md#open-questions
