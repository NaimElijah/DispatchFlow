package com.dispatchflow.archfixture.mappedcolumns;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.Temporal;

/** Refused: a temporal table's row start and end are columns no attribute holds. */
@Entity
@Table(schema = "mapped_columns")
@Temporal
public class TemporalRecord {

    @Id
    private UUID id = new UUID(0, 1);
}
