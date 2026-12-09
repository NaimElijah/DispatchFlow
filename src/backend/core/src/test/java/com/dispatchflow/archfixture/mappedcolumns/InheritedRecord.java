package com.dispatchflow.archfixture.mappedcolumns;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Table;
import java.util.UUID;

/** Refused, with {@link InheritedRecordChild}: one table, whose discriminator no attribute holds. */
@Entity
@Table(schema = "mapped_columns")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
public class InheritedRecord {

    @Id
    private UUID id = new UUID(0, 1);
}
