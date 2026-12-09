package com.dispatchflow.archfixture.mappedcolumns;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** Allowed: every column it maps belongs to an attribute. */
@Entity
@Table(schema = "mapped_columns")
public class PlainRecord {

    @Id
    private UUID id = new UUID(0, 1);

    private String label = "plain";
}
