package com.dispatchflow.architecture.schema;

import com.dispatchflow.shared.PersonalColumn;
import com.dispatchflow.shared.PersonalData;
import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.metamodel.mapping.BasicValuedModelPart;
import org.hibernate.metamodel.mapping.CollectionPart;
import org.hibernate.metamodel.mapping.EmbeddableMappingType;
import org.hibernate.metamodel.mapping.EmbeddableValuedModelPart;
import org.hibernate.metamodel.mapping.EntityIdentifierMapping;
import org.hibernate.metamodel.mapping.EntityValuedModelPart;
import org.hibernate.metamodel.mapping.ModelPart;
import org.hibernate.metamodel.mapping.PluralAttributeMapping;
import org.hibernate.metamodel.mapping.SelectableMapping;
import org.hibernate.spi.NavigablePath;

/**
 * Every column the JPA mapping reads or writes, read from Hibernate's own mapping model rather than
 * from the annotations, so it sees what Hibernate validates against the schema: column overrides,
 * auto-applied converters, element collections, and the owner, order and key columns of each
 * collection.
 *
 * <p>It walks only the model's public interfaces, never an {@code internal} class, and throws on a
 * part it doesn't know, such as a to-one association, which no aggregate maps (ADR-127): a column
 * it skipped without saying so would let a test that reads it pass without looking. For the same
 * reason it throws on a column no attribute maps, which no aggregate has either: an entity's or an
 * embeddable's discriminator, a soft-delete flag, a temporal table's row times, an audit's columns,
 * or a collection's own identifier (ADR-183). It skips two things on purpose. A collection's entity
 * elements are listed with their own entity, though a join table's column that points at them is not
 * listed. A formula maps no column.
 */
final class MappedColumns {

    /** The columns an entity can map with no attribute, named when it maps one. */
    private static final String UNLISTED_ENTITY_COLUMNS =
            "a discriminator, a soft delete, a temporal table's row times or an audit's columns";

    /** The columns a collection can map with no attribute, named when it maps one. */
    private static final String UNLISTED_COLLECTION_COLUMNS =
            "an identifier, a soft delete, a temporal table's row times or an audit's columns";

    /**
     * The names Hibernate gives an {@code @IdClass} key: its identifier part, and the virtual attribute
     * that mirrors the key class.
     */
    private static final Set<String> ID_CLASS_PARTS =
            Set.of(EntityIdentifierMapping.ID_ROLE_NAME, NavigablePath.IDENTIFIER_MAPPER_PROPERTY);

    /** Ends the path of the column that ties a collection's row to its owner's. */
    private static final String OWNER_COLUMN_SUFFIX = "[owner]";

    /** Ends the path of a collection's order or map-key column. */
    private static final String INDEX_COLUMN_SUFFIX = "[index]";

    private MappedColumns() {}

    /** What a column holds for the attribute that maps it. */
    enum Role {
        /** The attribute's value, or part of it, or an element's. */
        VALUE,
        /** The key that ties a collection's row to its owner. */
        OWNER,
        /** A collection's order column or map key. */
        INDEX
    }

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
     * @param fields the Java field of each attribute along the path, outermost first, where the class
     *     declares one
     * @param role whether the column holds a value or a collection's own key or order
     * @param holdsPartOfAPersonalValue whether its value is a {@link PersonalData} value, or one part
     *     of such a value stored over several columns, such as a {@code GeoPoint}'s latitude
     */
    record MappedColumn(
            String table,
            String column,
            Class<?> javaType,
            String path,
            List<Field> fields,
            Role role,
            boolean holdsPartOfAPersonalValue) {

        MappedColumn {
            fields = List.copyOf(fields);
        }

        /**
         * Whether the column holds an enum.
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

        /**
         * Whether the column holds a value and a field along its path carries {@link
         * PersonalColumn}. A mark on a collection covers its elements' columns only, so a
         * collection's own key and order columns are never marked.
         *
         * @return true when the column holds a value and an attribute on its path is marked
         */
        boolean isMarkedPersonal() {
            return role == Role.VALUE
                    && fields.stream().anyMatch(field -> field.isAnnotationPresent(PersonalColumn.class));
        }
    }

    /**
     * Lists every column of every entity the persistence unit maps, once for each attribute that
     * maps it; a column of an {@code @IdClass} key is listed twice.
     *
     * @param factory the persistence unit's factory, which Hibernate implements
     * @return the columns, in the order the model lists its entities and their attributes
     * @throws IllegalStateException when the mapping holds a part this walker doesn't know, a
     *     column no attribute maps, or a map keyed by a personal value
     */
    static List<MappedColumn> of(EntityManagerFactory factory) {
        List<MappedColumn> columns = new ArrayList<>();
        factory.unwrap(SessionFactoryImplementor.class).getMappingMetamodel().forEachEntityDescriptor(entity -> {
            Class<?> entityClass = entity.getMappedJavaType().getJavaTypeClass();
            if (entity.getDiscriminatorMapping() != null
                    || entity.getSoftDeleteMapping() != null
                    || entity.getTemporalMapping() != null
                    || entity.getAuditMapping() != null) {
                throw unlistedColumnError(entityClass.getSimpleName(), UNLISTED_ENTITY_COLUMNS);
            }
            Place root = new Place(entityClass.getSimpleName(), List.of(), Role.VALUE, false);
            EntityIdentifierMapping identifier = entity.getIdentifierMapping();
            // A composite key of several @Id fields has no one attribute, only its part's name.
            String identifierName = Objects.requireNonNullElse(identifier.getAttributeName(), identifier.getPartName());
            addColumnsOf(identifier, root.placeOfAttribute(entityClass, identifierName), columns);
            entity.forEachAttributeMapping(attribute ->
                    addColumnsOf(attribute, root.placeOfAttribute(entityClass, attribute.getAttributeName()), columns));
        });
        return List.copyOf(columns);
    }

    /** Where the walk stands: the path so far, the fields along it, and what its columns hold. */
    private record Place(String path, List<Field> fields, Role role, boolean insideAPersonalValue) {

        Place placeOfAttribute(Class<?> declaringType, String attributeName) {
            List<Field> deeper = Stream.concat(fields.stream(), fieldOf(declaringType, attributeName).stream())
                    .toList();
            // An @IdClass key's attributes sit under Hibernate's own names for the key, which no field
            // has, so the path names each by its own attribute, as the inventory does (ADR-204).
            String deeperPath = ID_CLASS_PARTS.contains(attributeName) ? path : path + "." + attributeName;
            return new Place(deeperPath, deeper, role, insideAPersonalValue);
        }

        Place asCollectionsOwnColumn(Role collectionColumn, String suffix) {
            return new Place(path + suffix, fields, collectionColumn, insideAPersonalValue);
        }

        Place markedInsideAPersonalValue() {
            return new Place(path, fields, role, true);
        }
    }

    private static void addColumnsOf(ModelPart part, Place place, List<MappedColumn> columns) {
        switch (part) {
            case PluralAttributeMapping collection -> addColumnsOfCollection(collection, place, columns);
            case EmbeddableValuedModelPart embedded -> addColumnsOfEmbedded(embedded, place, columns);
            case BasicValuedModelPart basic -> addColumn(basic, place, columns);
            default -> throw unknownPartError(part, place.path());
        }
    }

    private static void addColumnsOfEmbedded(
            EmbeddableValuedModelPart embedded, Place place, List<MappedColumn> columns) {
        EmbeddableMappingType type = embedded.getEmbeddableTypeDescriptor();
        Class<?> javaType = type.getMappedJavaType().getJavaTypeClass();
        if (type.getDiscriminatorMapping() != null) {
            throw unlistedColumnError(place.path(), "an embeddable's discriminator");
        }
        Place inside = isOnePersonalValueOverColumns(type) ? place.markedInsideAPersonalValue() : place;
        type.forEachAttributeMapping(attribute ->
                addColumnsOf(attribute, inside.placeOfAttribute(javaType, attribute.getAttributeName()), columns));
    }

    /**
     * Whether an embedded value is one personal value stored over several columns, as a {@code
     * GeoPoint} is over its latitude and longitude: it implements {@link PersonalData}, and none of
     * its parts does. A row that implements it because some of its parts are personal values, as an
     * import's preview row does, is not one value: each of its columns is judged on its own.
     */
    private static boolean isOnePersonalValueOverColumns(EmbeddableMappingType type) {
        if (!PersonalData.class.isAssignableFrom(type.getMappedJavaType().getJavaTypeClass())) {
            return false;
        }
        List<Boolean> partsArePersonalValues = new ArrayList<>();
        type.forEachAttributeMapping(attribute -> partsArePersonalValues.add(isOfAPersonalValueType(attribute)));
        return !partsArePersonalValues.contains(true);
    }

    private static boolean isOfAPersonalValueType(ModelPart part) {
        Class<?> javaType = switch (part) {
            case PluralAttributeMapping collection ->
                collection.getElementDescriptor().getExpressibleJavaType().getJavaTypeClass();
            case EmbeddableValuedModelPart embedded ->
                embedded.getEmbeddableTypeDescriptor().getMappedJavaType().getJavaTypeClass();
            case BasicValuedModelPart basic -> javaTypeOf(basic);
            default -> throw unknownPartError(part, part.getPartName());
        };
        return PersonalData.class.isAssignableFrom(javaType);
    }

    /**
     * Adds a collection's owner column and its order or map-key column, then its elements' columns.
     * Elements that are entities, such as a one-to-many's, are skipped: each entity is listed on
     * its own.
     */
    private static void addColumnsOfCollection(
            PluralAttributeMapping collection, Place place, List<MappedColumn> columns) {
        if (collection.getIdentifierDescriptor() != null
                || collection.getSoftDeleteMapping() != null
                || collection.getTemporalMapping() != null
                || collection.getAuditMapping() != null) {
            throw unlistedColumnError(place.path(), UNLISTED_COLLECTION_COLUMNS);
        }
        Place owner = place.asCollectionsOwnColumn(Role.OWNER, OWNER_COLUMN_SUFFIX);
        collection.getKeyDescriptor().visitKeySelectables((index, key) -> addColumn(key, owner, columns));
        CollectionPart index = collection.getIndexDescriptor();
        if (index != null && isOfAPersonalValueType(index)) {
            // A mark on the map covers its values, never its key, so a personal key could be neither
            // marked nor listed.
            throw new IllegalStateException(place.path() + " is a map keyed by a personal value: teach"
                    + " MappedColumns to mark its key column before mapping one");
        }
        if (index != null) {
            addColumnsOf(index, place.asCollectionsOwnColumn(Role.INDEX, INDEX_COLUMN_SUFFIX), columns);
        }
        CollectionPart element = collection.getElementDescriptor();
        if (!(element instanceof EntityValuedModelPart)) {
            addColumnsOf(element, place, columns);
        }
    }

    /** Adds the column a selectable reads, unless it is a formula, which reads none of its own. */
    private static void addColumn(SelectableMapping selectable, Place place, List<MappedColumn> columns) {
        if (selectable.isFormula()) {
            return;
        }
        Class<?> javaType = javaTypeOf(selectable);
        columns.add(new MappedColumn(
                toCatalogName(selectable.getContainingTableExpression()),
                toCatalogName(selectable.getSelectionExpression()),
                javaType,
                place.path(),
                place.fields(),
                place.role(),
                place.role() == Role.VALUE
                        && (place.insideAPersonalValue() || PersonalData.class.isAssignableFrom(javaType))));
    }

    private static Class<?> javaTypeOf(SelectableMapping selectable) {
        return selectable.getJdbcMapping().getJavaTypeDescriptor().getJavaTypeClass();
    }

    /** The field a class or one of its superclasses declares for an attribute, if any does. */
    private static Optional<Field> fieldOf(Class<?> declaringType, String attributeName) {
        for (Class<?> type = declaringType; type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getName().equals(attributeName)) {
                    return Optional.of(field);
                }
            }
        }
        return Optional.empty();
    }

    /** PostgreSQL folds an unquoted name to lower case, and the catalog prints it that way. */
    private static String toCatalogName(String name) {
        return name.replace("\"", "").toLowerCase(Locale.ROOT);
    }

    private static IllegalStateException unknownPartError(ModelPart part, String path) {
        return new IllegalStateException("MappedColumns can't list the columns of " + path + ", a "
                + part.getClass().getName() + ": teach it this kind of part before mapping one");
    }

    private static IllegalStateException unlistedColumnError(String path, String whatMapsIt) {
        return new IllegalStateException(path + " maps a column no attribute holds, " + whatMapsIt
                + ", which MappedColumns doesn't list: teach it that column before mapping one");
    }
}
