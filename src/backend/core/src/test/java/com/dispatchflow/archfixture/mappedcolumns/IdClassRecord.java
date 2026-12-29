package com.dispatchflow.archfixture.mappedcolumns;

import com.dispatchflow.shared.PersonalColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * Allowed: a two-column key mapped through {@code @IdClass}, as {@code GeocodeCacheEntry} maps its
 * own, with only one key column marked personal.
 */
@Entity
@Table(schema = "mapped_columns")
@IdClass(IdClassRecordKey.class)
public class IdClassRecord {

    @Id
    @PersonalColumn
    private String address = "invented";

    @Id
    private String provider = "fixture";

    private String label = "keyed";
}
