package com.dispatchflow.archfixture.mappedcolumns;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.Audited;

/** Refused: an audit's change-set and modification columns are columns no attribute holds. */
@Entity
@Table(schema = "mapped_columns")
@Audited
public class AuditedRecord {

    @Id
    private UUID id = new UUID(0, 1);
}
