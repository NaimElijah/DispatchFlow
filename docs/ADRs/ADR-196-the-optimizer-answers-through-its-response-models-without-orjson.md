# ADR-196: The optimizer answers through its response models, without orjson

- **Status:** Accepted
- **Date:** 2026-12-15

## Context

[TS §7]'s *HTTP adapter* row decides **orjson** for the optimizer's responses. That was written
when FastAPI encoded an answer with `jsonable_encoder` and the standard library's `json`, and
`ORJSONResponse` was the faster path.

The optimizer locks FastAPI 0.168.1. Its `fastapi/responses.py` marks `ORJSONResponse` and
`UJSONResponse` deprecated, with this reason: FastAPI "now serializes data directly to JSON bytes
via Pydantic when a return type or response model is set". Pydantic's serializer is written in
Rust. #177's `POST /v1/solve` answers with a model generated from the contract ([ADR-195]), so it
takes that path.

## Decision

1. **orjson is not adopted.** Every operation declares its answer's model, as a return type or a
   `response_model`, and sets no `response_class`, so FastAPI serializes it with Pydantic.
2. **[TS §7]'s *HTTP adapter* row drops orjson** and says so.

Decided on 2026-12-07, in #177. This changes no accepted ADR: orjson was decided only in [TS §7].

## Consequences

- **Easy:** one dependency fewer, and no deprecated class in the code.
- **Easy:** the answer is serialized by the same Pydantic model that validates its shape.
- **Hard:** an answer that isn't a model, such as a `dict` returned with no return type, falls back
  to the slower `jsonable_encoder` path. #177's handlers return models.

## Alternatives considered

- **orjson through `ORJSONResponse`, as [TS §7] said.** Rejected: FastAPI deprecates it, and it
  skips the model's own serialization.
- **orjson as Pydantic's backend.** Rejected: Pydantic v2 has no such option; its JSON is its own.

## Revisit when

- A profile of `POST /v1/solve` shows serializing the answer takes a share of the time limit that
  matters (NFR-06).
- FastAPI removes the direct Pydantic path, or restores a faster custom response.

[ADR-195]: ADR-195-the-optimizers-models-are-generated-before-every-check-and-in-its-image-never-committed.md
[TS §7]: ../architecture/tech_stack.md#7-optimization-service-python
