package com.dispatchflow.archfixture.mappedcolumns;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.CollectionId;
import org.hibernate.annotations.CollectionIdJdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Refused: its collection's own identifier is a column no attribute holds. */
@Entity
@Table(schema = "mapped_columns")
public class IdentifiedLabelsRecord {

    @Id
    private UUID id = new UUID(0, 1);

    @ElementCollection
    @CollectionTable(schema = "mapped_columns")
    @CollectionId(column = @Column(name = "row_id"), generator = "increment")
    @CollectionIdJdbcTypeCode(SqlTypes.BIGINT)
    private List<String> labels = new ArrayList<>();
}
