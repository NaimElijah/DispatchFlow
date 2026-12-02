-- Spring Modulith's JDBC event publication registry (ADR-064, ADR-126 decision 13, ADR-166). Each
-- event a change publishes is stored here, in the change's own transaction, once per listener bound
-- to the commit, and stays incomplete until that listener returns.
--
-- The registry belongs to no module, so its table gets a schema of its own, which the core names in
-- spring.modulith.events.jdbc.schema; Modulith fixes the table's name. Its columns and indexes are
-- copied from Modulith 2.1.3's V2 PostgreSQL schema,
-- spring-modulith-events-jdbc/src/main/resources/org/springframework/modulith/events/jdbc/schemas/v2/schema-postgresql.sql,
-- as they are, without its IF NOT EXISTS: a table that drifted must fail this migration, never be
-- skipped. So it follows Modulith's conventions rather than ours: status and completion_attempts may
-- be null, and nothing checks status's values. The core starts with Modulith's own schema
-- initialization off, so this migration is the table's only source.
--
-- One constraint is ours, beyond Modulith's schema: the registry turns event_type back into the class
-- it deserializes a stored event into, so a row may name only one of the core's own classes. A row
-- written past the core, through app's credential, can then make Jackson build nothing else.

CREATE SCHEMA events;

CREATE TABLE events.event_publication
(
  id                     UUID NOT NULL,
  listener_id            TEXT NOT NULL,
  event_type             TEXT NOT NULL,
  serialized_event       TEXT NOT NULL,
  publication_date       TIMESTAMP WITH TIME ZONE NOT NULL,
  completion_date        TIMESTAMP WITH TIME ZONE,
  status                 TEXT,
  completion_attempts    INT,
  last_resubmission_date TIMESTAMP WITH TIME ZONE,
  PRIMARY KEY (id),
  CONSTRAINT event_publication_event_type_ours CHECK (event_type LIKE 'com.dispatchflow.%')
);
CREATE INDEX event_publication_serialized_event_hash_idx ON events.event_publication USING hash(serialized_event);
CREATE INDEX event_publication_by_completion_date_idx ON events.event_publication (completion_date);

-- What app runs here: the registry inserts each publication, updates its state as it is processed,
-- completed, failed or resubmitted, and reads the incomplete and failed ones; the kernel's job
-- deletes the completed ones past their retention. Modulith supplies each ID, so no sequence.
GRANT USAGE ON SCHEMA events TO app;
GRANT SELECT, INSERT, UPDATE, DELETE ON events.event_publication TO app;
