# web

- `ContractErrorHandler` and `ErrorEndpoint` put a Spring MVC exception on a log line only as
  `ValueFreeException.of(e)`, never `e`: Spring's messages, and those of the converters and editors
  beneath them, quote the values they failed on (NFR-19, [ADR-170]). `KernelErrorHandler` and
  `UnexpectedErrorHandler` log what reaches them whole, so a Spring exception that can quote a value
  gets a mapping in `ContractErrorHandler` rather than falling through to them.
- Such a line's `error.type` is `ValueFreeException`, so it also puts the original exception's
  simple name in an `exception` key, as the lines beside it do; search the logs by that key
  ([ADR-170] decisions 2, 4 and 6).
- A type new to the contract's requests fails `RequestBodyTypesTest` or `ServedParametersTest` until
  they list its form ([ADR-212]). Where Jackson or Spring reads it leniently, the form goes in
  `ContractForms`, which `ServedJson` and `ServedParameters` read through. For a parameter, register an
  editor, never a converter: when a converter refuses a value, Spring asks its own lenient editor next.

[ADR-170]: ../../../../../../../../../docs/ADRs/ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md
[ADR-212]: ../../../../../../../../../docs/ADRs/ADR-212-a-requests-value-is-read-only-in-the-form-the-contract-gives-it.md
