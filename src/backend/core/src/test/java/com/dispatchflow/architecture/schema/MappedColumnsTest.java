package com.dispatchflow.architecture.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.tuple;

import com.dispatchflow.archfixture.mappedcolumns.AuditedLabelsRecord;
import com.dispatchflow.archfixture.mappedcolumns.AuditedRecord;
import com.dispatchflow.archfixture.mappedcolumns.IdClassRecord;
import com.dispatchflow.archfixture.mappedcolumns.IdentifiedLabelsRecord;
import com.dispatchflow.archfixture.mappedcolumns.InheritedRecord;
import com.dispatchflow.archfixture.mappedcolumns.InheritedRecordChild;
import com.dispatchflow.archfixture.mappedcolumns.PlainRecord;
import com.dispatchflow.archfixture.mappedcolumns.SoftDeletedLabelsRecord;
import com.dispatchflow.archfixture.mappedcolumns.SoftDeletedRecord;
import com.dispatchflow.archfixture.mappedcolumns.TemporalLabelsRecord;
import com.dispatchflow.archfixture.mappedcolumns.TemporalRecord;
import com.dispatchflow.architecture.schema.MappedColumns.MappedColumn;
import java.util.List;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.dialect.PostgreSQLDialect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * {@link MappedColumns} lists each attribute's columns, and refuses a mapping with a column no
 * attribute holds rather than leave that column out (ADR-183). Each case builds a metamodel of a
 * few fixture entities, with no database: Hibernate reads no JDBC metadata while it starts. Some
 * refusals have no case: of a part the walker doesn't know, of a map keyed by a personal value, and
 * of an embeddable's discriminator, since Hibernate 7.4 built no embeddable subtype from annotated
 * classes alone.
 */
class MappedColumnsTest {

    @Test
    void GivenAnEntityWhoseColumnsAllBelongToAttributes_WhenItsColumnsAreListed_ThenEachIsListedWithItsPath() {
        assertThat(columnsOf(PlainRecord.class))
                .extracting(MappedColumn::tableAndColumn, MappedColumn::path)
                .containsExactlyInAnyOrder(
                        tuple("mapped_columns.plainrecord.id", "PlainRecord.id"),
                        tuple("mapped_columns.plainrecord.label", "PlainRecord.label"));
    }

    @Test
    void GivenAnIdClassKey_WhenItsColumnsAreListed_ThenEachKeyColumnIsListedByItsOwnAttribute() {
        assertThat(columnsOf(IdClassRecord.class))
                .extracting(MappedColumn::tableAndColumn, MappedColumn::path, MappedColumn::isMarkedPersonal)
                // Hibernate maps each key column twice, as the key's part and in its mirror of the key
                // class: both list it under its own attribute, so containsOnly, not an exact count.
                .containsOnly(
                        tuple("mapped_columns.idclassrecord.address", "IdClassRecord.address", true),
                        tuple("mapped_columns.idclassrecord.provider", "IdClassRecord.provider", false),
                        tuple("mapped_columns.idclassrecord.label", "IdClassRecord.label", false));
    }

    static Stream<Arguments> mappingsWithAColumnNoAttributeHolds() {
        return Stream.of(
                Arguments.of("a soft-deleted entity", List.of(SoftDeletedRecord.class)),
                Arguments.of("an entity with a subtype", List.of(InheritedRecord.class, InheritedRecordChild.class)),
                Arguments.of("a temporal entity", List.of(TemporalRecord.class)),
                Arguments.of("an audited entity", List.of(AuditedRecord.class)),
                Arguments.of("a collection with its own identifier", List.of(IdentifiedLabelsRecord.class)),
                Arguments.of("a soft-deleted collection", List.of(SoftDeletedLabelsRecord.class)),
                Arguments.of("a temporal collection", List.of(TemporalLabelsRecord.class)),
                Arguments.of("an audited collection", List.of(AuditedLabelsRecord.class)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("mappingsWithAColumnNoAttributeHolds")
    void GivenAMappingWithAColumnNoAttributeHolds_WhenItsColumnsAreListed_ThenItIsRefused(
            String mapping, List<Class<?>> annotatedClasses) {
        assertThatIllegalStateException()
                .isThrownBy(() -> columnsOf(annotatedClasses.toArray(Class<?>[]::new)))
                .withMessageContaining("maps a column no attribute holds");
    }

    /** Builds a metamodel of the given classes alone, lists its columns, and closes it. */
    private static List<MappedColumn> columnsOf(Class<?>... annotatedClasses) {
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting(AvailableSettings.DIALECT, PostgreSQLDialect.class.getName())
                .applySetting(AvailableSettings.ALLOW_METADATA_ON_BOOT, false)
                .build();
        try {
            MetadataSources sources = new MetadataSources(registry);
            for (Class<?> annotatedClass : annotatedClasses) {
                sources.addAnnotatedClass(annotatedClass);
            }
            try (SessionFactory factory = sources.buildMetadata().buildSessionFactory()) {
                return MappedColumns.of(factory);
            }
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }
}
