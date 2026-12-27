-- The text of an unreadable row's cells, as the file has it, so the preview shows whose row it is and
-- what stands in the cell at fault (FR-420, ADR-228): one JSON object, from a column's name to its
-- cell's text. It is personal data, and goes with the preview's rows (FR-399). A parsed row holds its
-- values in the other columns, so it has none. Neither does an unreadable row stored before this
-- column, or one whose cells don't line up with the header (ADR-172 decision 11). V11's grants on the
-- table cover the new column.
ALTER TABLE orders.import_row
    ADD COLUMN cell_texts text,
    ADD CONSTRAINT import_row_parsed_has_no_cell_texts CHECK (kind = 'UNREADABLE' OR cell_texts IS NULL);
