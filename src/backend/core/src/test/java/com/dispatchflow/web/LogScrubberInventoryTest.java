package com.dispatchflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.architecture.ProductionClasses;
import com.dispatchflow.architecture.schema.DataInventory;
import com.dispatchflow.architecture.schema.DataInventory.PersonalColumnEntry;
import com.dispatchflow.shared.PersonalColumn;
import com.tngtech.archunit.core.domain.JavaField;
import org.junit.jupiter.api.Test;

/**
 * Every field the data inventory lists as personal is on {@link LogScrubber}'s list by its own name
 * (NFR-156, ADR-164, ADR-181). The scrubber is a backstop for a personal value logged by mistake
 * under its field's name; a stem catches many names, but the list is checked name by name so that a
 * new personal field can't rely on one by chance.
 */
class LogScrubberInventoryTest {

    @Test
    void GivenTheDataInventory_WhenEachPersonalFieldsNameIsLookedUp_ThenTheScrubbersListHoldsIt() {
        assertThat(DataInventory.readPersonalColumns().stream()
                        .map(PersonalColumnEntry::fieldName)
                        .filter(name -> !LogScrubber.isListed(name))
                        .distinct()
                        .sorted())
                .as("each personal field's name is on LogScrubber.NAMES (core's CLAUDE.md); a generic word such as"
                        + " at or text is no field's name: rename the field for what it holds (ADR-165)")
                .isEmpty();
    }

    /**
     * A mark on a value of several columns, such as {@code emailSetByAnother}, names the field a
     * log line would use for the whole value, which the inventory's rows, one per column, don't.
     */
    @Test
    void GivenEveryFieldMarkedPersonal_WhenItsNameIsLookedUp_ThenTheScrubbersListHoldsIt() {
        assertThat(ProductionClasses.ALL.stream()
                        .flatMap(type -> type.getFields().stream())
                        .filter(field -> field.isAnnotatedWith(PersonalColumn.class))
                        .map(JavaField::getName)
                        .filter(name -> !LogScrubber.isListed(name))
                        .distinct()
                        .sorted())
                .as("each field marked @PersonalColumn is on LogScrubber.NAMES by its own name (ADR-181)")
                .isEmpty();
    }
}
