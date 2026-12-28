# ADR-212: A request's value is read only in the form the contract gives it

- **Status:** Accepted; amended by ADR-223
- **Date:** 2026-12-22

## Context

[ADR-073] refuses a request that breaks its contract, through validation generated from the contract.
That validation sees a value only after a library has read it, and the two libraries that read a
request are lenient. Measured on Jackson 3.1.9 and Spring Framework 7.0.12 with the core's own
settings ([#438][ISSUE-438]):

| Value | Read from a request, though the contract forbids it |
|---|---|
| Date in a body | `"2035-05-07T23:30:00Z"`, `[2035, 5, 7]`, `" 2035-05-07 "`, `"+02035-05-07"`; `[]` as no date |
| Text in a body | `123` and `true`, as `"123"` and `"true"` |
| ID in a body | its Base64 form; `""` as no ID |
| Number in a body | `" "` as no number |
| Date in a path or query | `2035-05-07Z`, `2035-05-07+03:00`, `+02035-05-07` |
| ID in a path or query | `1-1-1-1-1`, and spaces around it |
| Whole number in a path or query | `0x10` as 16, `#10`, `+10`, `010`, `1 0`; the first of two |

So a customer was stored whose name was sent as a number, `2035-05-07T23:30:00Z`, already 8 May in
Israel, named 7 May, and a solve's limit sent as `" "` was read as no limit. This is the gap that
[ADR-073]'s first trigger describes, a request the contract forbids and the validation accepts. It was
found by hand, before Schemathesis starts in January. No generator option closes it, because the value
is read before the generated validation sees it.

## Decision

Decided on 2026-12-22. This extends [ADR-073], and [ADR-140] decision 9, which made the served JSON
converter strict about properties.

1. **The core reads each value of a request only in the contract's form.** Any other form answers 400
   `INVALID_REQUEST` with a `WRONG_TYPE` item, at the field's pointer or naming the parameter, before
   the use case runs.
2. **The strictness belongs to a type, never to an operation.** So [ADR-073]'s "no second validator"
   stands: nothing repeats what the contract says of an operation.
   - `web.ContractForms` holds the form of a date, an ID and a parameter's whole number.
   - `web.ServedJson` reads a body's dates and IDs through it. By Jackson's own settings it refuses a
     number or a boolean for a text, and a blank text for a number. `application.properties` already
     refuses the other lenient forms of a number and a boolean, for every mapper of the core.
   - `web.ServedParameters` reads the values of a path, a query and a header through it.
3. **Three values keep being read,** because the contract allows them or another check answers better:
   - a date whose year is outside 1 to 9999, which a rule refuses with 422 `DATE_OUT_OF_RANGE`;
   - an ID in capital letters, the same ID ([RFC 9562][RFC-9562], section 4);
   - `"NaN"` or an infinity for a coordinate, which the contract's range refuses with a 400.
4. **Only what the core serves changes.** The shared mapper, and so the optimizer client, stays
   tolerant ([ADR-140] decision 9).
5. **The tests follow the contract.** One sends each field of every generated request body as every
   other JSON type but null, which the contract lets an optional field send. One sends each type but
   text that a generated parameter has in its lenient forms. A new operation is covered as soon as it
   is generated, and a type new to requests fails them until its form is added.

## Consequences

- **Easy:** a date, an ID, a number or a boolean that reaches a use case is the one the client wrote, so
  nothing after the web layer has to allow for another reading.
- **Easy:** a client learns of a wrong form from the first call, at the field, instead of from a wrong
  record later.
- **Hard:** a type new to requests costs a form and a line in a test before its operation can merge.
- **Cost:** some requests answer differently, and the web app sends none of them:
  - an empty parameter, such as `?date=`, still answers 400, now as `WRONG_TYPE` instead of
    `MISSING_PARAMETER`, and an empty ID in a body as `WRONG_TYPE` instead of `REQUIRED`;
  - a date, an ID or a whole number given twice in a query answers 400, where the first was taken;
  - a wrong type is reported alone, so a body's other failing fields show only on the next try.
- **Risk:** strict reading can refuse what the contract allows. One case is known and kept: a whole number
  written `7.0`, which JSON Schema counts as an integer, was refused before and still is.
- **Risk:** two forms are left as they were. A whole number too large for its field answers 400 as
  `UNREADABLE_BODY` for the whole body, not at the field. A text given twice in a query is read as both,
  joined by a comma. A strict reader of texts would also refuse a repeated `X-App`, which the contract
  never refuses.

## Alternatives considered

- **A library that checks each request against the contract file at run time.** [ADR-073] left this
  open. Rejected for now: it is a new dependency and parses every body twice, where three small readers
  and two settings close all but two of the gaps found, the two named under Risk.
- **A tighter contract,** [ADR-073]'s other suggestion. Rejected: the contract already says `format:
  date`, `format: uuid` and `type: integer`. A `pattern` beside them would be checked only after the
  value was read.
- **Jackson's own leniency settings for everything.** They do for texts and blank numbers. For a date they
  aren't enough: with all of them off, Jackson still reads the array and the spaces.
- **Spring converters for the parameters.** Rejected: when a converter refuses a value, Spring tries its
  own lenient editor of the type next, so `0x10` was still read as 16. An editor registered for the type
  is the only reader asked.
- **Checks in each controller.** Rejected: the next operation would forget one.
- **Refusing an ID in capital letters.** Rejected: [RFC 9562][RFC-9562] has them read in either case.

## Revisit when

- **Schemathesis, from January, finds a value the contract forbids and the core reads, or one it allows
  and the core refuses.** Add or correct the form. If the gap is a constraint and not a form, weigh the
  run-time validator again.
- **A request first carries a list.** In a body, sweep its elements too. In a query, Spring reads each
  element with its own lenient reader, whatever is registered for the type, so read the list strictly.
- **A request gets a `format: double` with no lower or no upper bound.** `"NaN"` or an infinity could
  then pass the range check, so give the type a strict reader.
- **The Spring Boot 4.2 move in January.** Run the tests of decision 5 against its Jackson and Spring, and
  delete a reader that a strict setting of theirs replaces.

[ADR-073]: ADR-073-runtime-contract-validation.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ISSUE-438]: https://github.com/NaimElijah/DispatchFlow/issues/438
[RFC-9562]: https://www.rfc-editor.org/rfc/rfc9562#section-4
