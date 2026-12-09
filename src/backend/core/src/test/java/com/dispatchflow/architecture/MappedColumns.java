package com.dispatchflow.architecture;

import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.metamodel.mapping.BasicValuedModelPart;
import org.hibernate.metamodel.mapping.CollectionPart;
import org.hibernate.metamodel.mapping.EmbeddableValuedModelPart;
import org.hibernate.metamodel.mapping.EntityValuedModelPart;
import org.hibernate.metamodel.mapping.ModelPart;
import org.hibernate.metamodel.mapping.PluralAttributeMapping;
import org.hibernate.metamodel.mapping.SelectableMapping;

/**
 * Every column the JPA mapping reads or writes, read from Hibernate's own mapping model rather than
 * from the annotations, so it sees what Hibernate validates against the schema: column overrides,
 * auto-applied converters, element collections, and the owner, order and key columns of each
 * collection.
 *
 * <p>It walks only the model's public interfaces, never an {@code internal} class, and throws on a
 * part it doesn't know, such as a to-one association, which no aggregate maps (ADR-127): a column
 * it skipped without saying so would let a test that reads it pass without looking. It skips two
 * things on purpose. A collection's entity elements are listed with their own entity, though a join
 * table's column that points at them is not listed. A formula maps no column.
 */
final class MappedColumns {

    /** Ends the path of the column that ties a collection's row to its owner's. */
    private static final String OWNER_COLUMN_SUFFIX = "[owner]";

    /** Ends the path of a collection's order or map-key column. */
    private static final String INDEX_COLUMN_SUFFIX = "[index]";

    private MappedColumns() {}

    /**
     * One column a mapping reads or writes.
     *
     * @param table the schema-qualified table, lower case, such as {@code planning.plan}
     * @param column the column's name, unquoted and lower case
     * @param javaType the type the column's value is read into, after any converter: the enum for a
     *     column of an enum
     * @param path where the mapping holds it: the entity's simple name, then each attribute down to
     *     the column, with {@value #OWNER_COLUMN_SUFFIX} or {@value #INDEX_COLUMN_SUFFIX} after a
     *     collection's own columns, such as {@code Driver.weeklyShifts[index]}
     */
    record MappedColumn(String table, String column, Class<?> javaType, String path) {

        /**
         * Whether the column stores an enum, by its constant's name.
         *
         * @return true when the column's Java type is an enum
         */
        boolean holdsAnEnum() {
            return javaType.isEnum();
        }

        /**
         * The table and column, as one key that a catalog query can build too.
         *
         * @return {@code <schema>.<table>.<column>}
         */
        String tableAndColumn() {
            return table + "." + column;
        }
    }

    /**
     * Lists every column of every entity the persistence unit maps, each once per attribute that
     * maps it.
     *
     * @param factory the persistence unit's factory, which Hibernate implements
     * @return the columns, in the order the model lists its entities and their attributes
     * @throws IllegalStateException when the mapping holds a part this walker doesn't know
     */
    static List<MappedColumn> of(EntityManagerFactory factory) {
        List<MappedColumn> columns = new ArrayList<>();
        factory.unwrap(SessionFactoryImplementor.class).getMappingMetamodel().forEachEntityDescriptor(entity -> {
            String entityName = entity.getMappedJavaType().getJavaTypeClass().getSimpleName();
            addColumnsOf(
                    entity.getIdentifierMapping(),
                    entityName + "." + entity.getIdentifierMapping().getPartName(),
                    columns);
            entity.forEachAttributeMapping(
                    attribute -> addColumnsOf(attribute, entityName + "." + attribute.getAttributeName(), columns));
        });
        return List.copyOf(columns);
    }

    private static void addColumnsOf(ModelPart part, String path, List<MappedColumn> columns) {
        switch (part) {
            case PluralAttributeMapping collection -> addColumnsOfCollection(collection, path, columns);
            case EmbeddableValuedModelPart embedded ->
                embedded.getEmbeddableTypeDescriptor()
                        .forEachAttributeMapping(attribute ->
                                addColumnsOf(attribute, path + "." + attribute.getAttributeName(), columns));
            case BasicValuedModelPart basic -> addColumn(basic, path, columns);
            default -> throw unknownPartError(part, path);
        }
    }

    /**
     * Adds a collection's owner column and its order or map-key column, then its elements' columns.
     * An entity's elements, those of a one-to-many, are skipped: the entity is listed on its own.
     */
    private static void addColumnsOfCollection(
            PluralAttributeMapping collection, String path, List<MappedColumn> columns) {
        collection
                .getKeyDescriptor()
                .visitKeySelectables((index, key) -> addColumn(key, path + OWNER_COLUMN_SUFFIX, columns));
        CollectionPart index = collection.getIndexDescriptor();
        if (index != null) {
            addColumnsOf(index, path + INDEX_COLUMN_SUFFIX, columns);
        }
        CollectionPart element = collection.getElementDescriptor();
        if (!(element instanceof EntityValuedModelPart)) {
            addColumnsOf(element, path, columns);
        }
    }

    /** Adds the column a selectable reads, unless it is a formula, which reads none of its own. */
    private static void addColumn(SelectableMapping selectable, String path, List<MappedColumn> columns) {
        if (selectable.isFormula()) {
            return;
        }
        columns.add(new MappedColumn(
                unquoted(selectable.getContainingTableExpression()),
                unquoted(selectable.getSelectionExpression()),
                selectable.getJdbcMapping().getJavaTypeDescriptor().getJavaTypeClass(),
                path));
    }

    /** PostgreSQL folds an unquoted name to lower case, and the catalog prints it that way. */
    private static String unquoted(String name) {
        return name.replace("\"", "").toLowerCase(Locale.ROOT);
    }

    private static IllegalStateException unknownPartError(ModelPart part, String path) {
        return new IllegalStateException("MappedColumns can't list the columns of " + path + ", a "
                + part.getClass().getName() + ": teach it this kind of part before mapping one");
    }
}
