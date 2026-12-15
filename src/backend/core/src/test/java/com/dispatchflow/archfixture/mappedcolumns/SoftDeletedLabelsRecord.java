package com.dispatchflow.archfixture.mappedcolumns;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.SoftDelete;

/** Refused: its collection's soft-delete flag is a column no attribute holds. */
@Entity
@Table(schema = "mapped_columns")
public class SoftDeletedLabelsRecord {

    @Id
    private UUID id = new UUID(0, 1);

    @ElementCollection
    @CollectionTable(schema = "mapped_columns")
    @SoftDelete
    private List<String> labels = new ArrayList<>();
}
