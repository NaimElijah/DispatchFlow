package com.dispatchflow.archfixture.mappedcolumns;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.SoftDelete;

/** Refused: its soft-delete flag is a column no attribute holds. */
@Entity
@Table(schema = "mapped_columns")
@SoftDelete
public class SoftDeletedRecord {

    @Id
    private UUID id = new UUID(0, 1);
}
