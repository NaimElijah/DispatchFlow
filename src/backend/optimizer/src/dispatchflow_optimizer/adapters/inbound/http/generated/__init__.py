"""The optimization API's Pydantic models, generated from the contract and never committed.

`just optimizer-gen` writes `models.py` here from `contracts/optimization-api/v1/openapi.yaml`. The
optimizer's check and run call it first, and the image build runs the same generator itself
(ADR-195). Of the service's own modules, only the HTTP adapter imports `models.py`.
"""
