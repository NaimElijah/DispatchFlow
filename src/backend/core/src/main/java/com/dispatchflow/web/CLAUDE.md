# web

- `ContractErrorHandler` and `ErrorEndpoint` put a Spring MVC exception on a log line only as
  `ValueFreeException.of(e)`, never `e`: Spring's messages, and those of the converters and editors
  beneath them, quote the values they failed on (NFR-19, [ADR-170]). `KernelErrorHandler` and
  `UnexpectedErrorHandler` log what reaches them whole, so a Spring exception that can quote a value
  gets a mapping in `ContractErrorHandler` rather than falling through to them.

[ADR-170]: ../../../../../../../../../docs/ADRs/ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md
