package com.dispatchflow.archfixture.mappedcolumns;

import jakarta.persistence.Entity;

/** The subtype that gives {@link InheritedRecord} its discriminator. */
@Entity
public class InheritedRecordChild extends InheritedRecord {

    private String detail = "child";
}
