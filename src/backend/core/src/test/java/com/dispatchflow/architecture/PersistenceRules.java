package com.dispatchflow.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.dispatchflow.shared.AggregateRoot;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaFieldAccess;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PostLoad;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import java.lang.annotation.Annotation;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.ListCrudRepository;

/**
 * The rules on how the domain is mapped for JPA (ADR-126) and how its stored forms stay closed
 * (ADR-178), built for a root package. A stored form is an {@code @Embeddable} class, not a record,
 * that a module's domain declares to store a value ({@link #isStoredForm}).
 *
 * <p>{@code com.dispatchflow} checks production code; {@code com.dispatchflow.archfixture} checks
 * the fixtures that prove each rule fires. Each rule looks at every class under the root, or at
 * every adapter there, so a module added later is covered without editing a rule.
 */
final class PersistenceRules {

    private static final List<Class<? extends Annotation>> RELATIONSHIPS =
            List.of(OneToMany.class, ManyToOne.class, OneToOne.class, ManyToMany.class);
    private static final List<Class<? extends Annotation>> MAPPED_TYPES =
            List.of(Entity.class, MappedSuperclass.class, Embeddable.class);
    private static final List<Class<?>> WIDE_REPOSITORIES = List.of(
            CrudRepository.class, ListCrudRepository.class, JpaRepository.class, JpaSpecificationExecutor.class);
    private static final String DOMAIN = "domain";
    private static final String PERSISTENCE_ADAPTER = "adapter.out.persistence";

    private PersistenceRules() {}

    /**
     * Relationships stay inside one aggregate: no relationship's target is in another module, or is
     * another aggregate's root or child. The rule first works out each entity's owners, the roots
     * that reach it through relationships without passing another root. A child's reference back to
     * the root that owns it is inside its aggregate, so it is allowed; two roots that refer to each
     * other are not, and neither is a relationship to an entity that two roots reach.
     */
    static ArchRule relationshipsStayInsideTheAggregate(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<JavaClass>("relate only to entities of its own aggregate") {
                    private Map<JavaClass, Set<JavaClass>> owners = Map.of();

                    @Override
                    public void init(Collection<JavaClass> allClasses) {
                        owners = ownersOf(root, allClasses);
                    }

                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        relationshipFields(item)
                                .forEach(field -> targetsOf(root, field)
                                        .filter(target -> !staysInsideTheAggregate(root, item, target, owners))
                                        .forEach(target -> events.add(SimpleConditionEvent.violated(
                                                field,
                                                field.getFullName() + " relates to " + target.getName()
                                                        + ", outside its aggregate"))));
                    }
                })
                .because("ADR-126 and DL §3.1: between aggregates and between modules there are only IDs");
    }

    /** Only {@code AggregateRoot} declares {@code @Version}, so a child entity never has its own. */
    static ArchRule onlyTheAggregateRootIsVersioned(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<JavaClass>("declare no @Version") {
                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        if (item.isEquivalentTo(AggregateRoot.class)) {
                            return;
                        }
                        item.getFields().stream()
                                .filter(field -> field.isAnnotatedWith(Version.class))
                                .forEach(field -> events.add(SimpleConditionEvent.violated(
                                        field, field.getFullName() + " is a @Version outside AggregateRoot")));
                        item.getMethods().stream()
                                .filter(method -> method.isAnnotatedWith(Version.class))
                                .forEach(method -> events.add(SimpleConditionEvent.violated(
                                        method, method.getFullName() + " is a @Version outside AggregateRoot")));
                    }
                })
                .because("ADR-126 and ADR-057: the root's version guards its whole aggregate");
    }

    /**
     * Every enum a mapped class stores is stored by name: alone, as an element collection's value,
     * or as a map's key, which takes {@code @MapKeyEnumerated} because {@code @Enumerated} governs
     * only the value. The default stores the enum's position, which reordering the enum would
     * silently corrupt.
     */
    static ArchRule enumsAreStoredByName(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<JavaClass>("store every enum by name") {
                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        if (!isMapped(item)) {
                            return;
                        }
                        persistentFields(item)
                                .filter(field -> storesAnEnumValue(field) && !isStoredByName(field))
                                .forEach(field -> events.add(SimpleConditionEvent.violated(
                                        field, field.getFullName() + " stores an enum without EnumType.STRING")));
                        persistentFields(item)
                                .filter(field -> keysAMapByAnEnum(field) && !isKeyedByName(field))
                                .forEach(field -> events.add(SimpleConditionEvent.violated(
                                        field,
                                        field.getFullName()
                                                + " keys a map by an enum without @MapKeyEnumerated(STRING)")));
                    }
                })
                .because("ADR-126: a reordered enum must not change what a stored row means");
    }

    /**
     * Every aggregate root is an entity, so Hibernate stores and rebuilds every one: none is left
     * for a mapper or a {@code restore} (ADR-126).
     */
    static ArchRule everyAggregateIsAnEntity(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<JavaClass>("be an @Entity when an aggregate root") {
                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        if (RestrictedTypes.isAggregate(item) && !item.isAnnotatedWith(Entity.class)) {
                            events.add(SimpleConditionEvent.violated(
                                    item, item.getName() + " is an aggregate root that is not an @Entity"));
                        }
                    }
                })
                .because("ADR-126: Hibernate alone stores and rebuilds an aggregate");
    }

    /**
     * Every entity root declares its own {@code @PostLoad} check, which runs the invariants at rest
     * (what must hold for a stored row) and throws {@code StoredStateInvalid}. The rule checks only
     * that the method is there.
     */
    static ArchRule everyEntityRootChecksWhatItLoads(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<JavaClass>("declare a @PostLoad method when an entity root") {
                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        if (item.isAnnotatedWith(Entity.class)
                                && RestrictedTypes.isAggregate(item)
                                && item.getMethods().stream()
                                        .noneMatch(method -> method.isAnnotatedWith(PostLoad.class))) {
                            events.add(SimpleConditionEvent.violated(
                                    item, item.getName() + " is an entity root with no @PostLoad check"));
                        }
                    }
                })
                .because("ADR-126 decision 8: a damaged row is refused when it loads");
    }

    /** No key is generated: every ID comes from {@code IdGenerator}. */
    static ArchRule noKeyIsGenerated(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<JavaClass>("declare no @GeneratedValue") {
                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        item.getFields().stream()
                                .filter(field -> field.isAnnotatedWith(GeneratedValue.class))
                                .forEach(field -> events.add(SimpleConditionEvent.violated(
                                        field, field.getFullName() + " is a generated key")));
                        item.getMethods().stream()
                                .filter(method -> method.isAnnotatedWith(GeneratedValue.class))
                                .forEach(method -> events.add(SimpleConditionEvent.violated(
                                        method, method.getFullName() + " is a generated key")));
                    }
                })
                .because("ADR-126 decision 10 and DL §3.9 rule 3: IDs come from IdGenerator");
    }

    /**
     * No interface extends {@code CrudRepository}, {@code ListCrudRepository}, {@code JpaRepository}
     * or {@code JpaSpecificationExecutor}, so no adapter inherits a bulk method that passes by {@code
     * @Version}, {@code @PostLoad} and the events. It doesn't check the writes an adapter declares
     * itself, with or without {@code @Modifying}: a native statement such as a session's revocation
     * or a retention delete, or a derived {@code deleteBy…}. Each is its port's own, and review
     * checks it against ADR-126.
     */
    static ArchRule noRepositoryOffersMoreThanItsPortNeeds(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(
                        new ArchCondition<JavaClass>(
                                "not extend CrudRepository, ListCrudRepository, JpaRepository or JpaSpecificationExecutor") {
                            @Override
                            public void check(JavaClass item, ConditionEvents events) {
                                WIDE_REPOSITORIES.stream()
                                        .filter(item::isAssignableTo)
                                        .findFirst()
                                        .ifPresent(wide -> events.add(SimpleConditionEvent.violated(
                                                item, item.getName() + " extends " + wide.getSimpleName())));
                            }
                        })
                .because("ADR-126 decision 6: no saveAll, deleteAll or batch delete on an aggregate");
    }

    /**
     * Every table an entity maps is in its own module's schema: its {@code @Table}, the {@code
     * @CollectionTable} of each element collection, and the {@code @JoinTable} of each relationship
     * that has one, including the join table a one-to-many with neither {@code mappedBy} nor a
     * {@code @JoinColumn} gets by default. A table without a schema lands in the database's default
     * one (ADR-041). The rule reads only the fields an entity declares itself: a table mapped by a
     * field of a superclass or of an embeddable is left to review.
     */
    static ArchRule everyEntityLivesInItsModulesSchema(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<JavaClass>("keep every table it maps in its module's schema when an entity") {
                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        if (!item.isAnnotatedWith(Entity.class)) {
                            return;
                        }
                        String module = moduleOf(root, item.getPackageName());
                        Optional<String> schema =
                                item.tryGetAnnotationOfType(Table.class).map(Table::schema);
                        if (!schema.map(module::equals).orElse(false)) {
                            events.add(SimpleConditionEvent.violated(
                                    item,
                                    item.getName() + " is in schema " + schema.orElse("(none)") + ", not its module's, "
                                            + module));
                        }
                        item.getFields().stream()
                                .filter(field -> !secondaryTableSchema(field)
                                        .map(module::equals)
                                        .orElse(true))
                                .forEach(field -> events.add(SimpleConditionEvent.violated(
                                        field,
                                        field.getFullName() + " maps a table outside its module's schema, " + module)));
                    }
                })
                .because("ADR-041: each module owns its tables, in its own PostgreSQL schema");
    }

    /**
     * No adapter, a persistence adapter or any other, uses another module's entity: another
     * module's tables are reached through that module's {@code api}, never its mapping (ADR-041,
     * ADR-040). The kernel's adapters are held too, so they use no module's entity.
     */
    static ArchRule adaptersUseOnlyTheirModulesEntities(String root) {
        return classes()
                .that()
                .resideInAPackage(root + ".*.adapter..")
                .should(new ArchCondition<JavaClass>("use no other module's entity") {
                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        String module = moduleOf(root, item.getPackageName());
                        item.getDirectDependenciesFromSelf().stream()
                                .filter(dependency ->
                                        dependency.getTargetClass().isAnnotatedWith(Entity.class))
                                .filter(dependency -> !moduleOf(
                                                root,
                                                dependency.getTargetClass().getPackageName())
                                        .equals(module))
                                .forEach(dependency -> events.add(
                                        SimpleConditionEvent.violated(dependency, dependency.getDescription())));
                    }
                })
                .because("ADR-041: a module's adapter reads and writes only its own schema");
    }

    /**
     * A stored form stays inside its module: only the module's own {@code domain} and {@code
     * adapter.out.persistence} packages depend on one, so a read adapter can select it while no
     * other layer or module learns its columns. No class extends one, because a subclass could reach
     * the protected constructor Hibernate needs and make a stored form its aggregate never made
     * (ADR-178).
     */
    static ArchRule storedFormsStayInsideTheirModule(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(
                        new ArchCondition<JavaClass>(
                                "depend only on its own module's stored forms, from its domain or persistence adapter,"
                                        + " and extend none") {
                            @Override
                            public void check(JavaClass item, ConditionEvents events) {
                                String module = moduleOf(root, item.getPackageName());
                                boolean mayReadStoredForms = isInLayer(root, module, DOMAIN, item.getPackageName())
                                        || isInLayer(root, module, PERSISTENCE_ADAPTER, item.getPackageName());
                                item.getDirectDependenciesFromSelf().stream()
                                        .filter(dependency -> isStoredForm(root, dependency.getTargetClass()))
                                        .filter(dependency -> {
                                            String targetModule = moduleOf(
                                                    root,
                                                    dependency.getTargetClass().getPackageName());
                                            boolean ownModulesReader =
                                                    mayReadStoredForms && targetModule.equals(module);
                                            return !ownModulesReader;
                                        })
                                        .forEach(dependency -> events.add(SimpleConditionEvent.violated(
                                                dependency, dependency.getDescription())));
                                item.getRawSuperclass()
                                        .filter(superclass -> isStoredForm(root, superclass))
                                        .ifPresent(superclass -> events.add(SimpleConditionEvent.violated(
                                                item,
                                                item.getName() + " extends the stored form " + superclass.getName())));
                            }
                        })
                .because("ADR-178: a stored form is read only through its own module's domain and persistence"
                        + " adapter");
    }

    /**
     * A stored form opens no way to build or change one: no public constructor, no protected one but
     * Hibernate's without parameters, no field that isn't private, no public static method, and no
     * public instance method that takes a value or itself writes one of its fields. That leaves
     * making and changing one to code in its own package, where only its aggregate should
     * (ADR-178), even once a view may read it. {@code equals(Object)} is no writer, so it may stay
     * public.
     */
    static ArchRule storedFormsOpenNoWayToBuildOrChangeThem(String root) {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<JavaClass>("open no way to build or change it, if it is a stored form") {
                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        if (!isStoredForm(root, item)) {
                            return;
                        }
                        item.getConstructors().stream()
                                .filter(constructor ->
                                        constructor.getModifiers().contains(JavaModifier.PUBLIC)
                                                || (constructor.getModifiers().contains(JavaModifier.PROTECTED)
                                                        && !constructor
                                                                .getRawParameterTypes()
                                                                .isEmpty()))
                                .forEach(constructor -> events.add(SimpleConditionEvent.violated(
                                        constructor, constructor.getFullName() + " opens a way to build it")));
                        item.getFields().stream()
                                .filter(field -> !field.getModifiers().contains(JavaModifier.PRIVATE))
                                .forEach(field -> events.add(
                                        SimpleConditionEvent.violated(field, field.getFullName() + " is not private")));
                        item.getMethods().stream()
                                .filter(method -> method.getModifiers().contains(JavaModifier.PUBLIC))
                                .filter(method -> method.getModifiers().contains(JavaModifier.STATIC)
                                        || (!method.getRawParameterTypes().isEmpty() && !isEquals(method))
                                        || writesAFieldOf(item, method))
                                .forEach(method -> events.add(SimpleConditionEvent.violated(
                                        method,
                                        method.getFullName()
                                                + (method.getModifiers().contains(JavaModifier.STATIC)
                                                        ? " opens a way to build it"
                                                        : " opens a way to change it"))));
                    }
                })
                .because("ADR-178: only its aggregate and Hibernate make or change a stored form");
    }

    /** Whether a method sets a field of the given class, as a writer that takes no value does. */
    private static boolean writesAFieldOf(JavaClass owner, JavaMethod method) {
        return method.getFieldAccesses().stream()
                .anyMatch(access -> access.getAccessType() == JavaFieldAccess.AccessType.SET
                        && access.getTargetOwner().equals(owner));
    }

    /** Whether a method is {@code equals(Object)}, which compares and changes nothing. */
    private static boolean isEquals(JavaMethod method) {
        return method.getName().equals("equals")
                && method.getRawParameterTypes().size() == 1
                && method.getRawParameterTypes().getFirst().isEquivalentTo(Object.class);
    }

    /**
     * Whether a type is a stored form: a class, not a record, annotated {@code @Embeddable} and
     * declared in a module's {@code domain} package or below it, nested classes included (ADR-127
     * decision 3, ADR-178). A record embeddable is a public value anyone may build, so it is not one,
     * and neither is an embeddable declared outside a module's domain, such as one a persistence
     * adapter keeps for itself.
     *
     * @param root the root package the rules are built for
     * @param type the type to judge
     * @return whether it is a stored form
     */
    static boolean isStoredForm(String root, JavaClass type) {
        String packageName = type.getPackageName();
        // A dependency can point anywhere, the JDK included, and moduleOf reads only a package under the root.
        return type.isAnnotatedWith(Embeddable.class)
                && !type.isRecord()
                && packageName.startsWith(root + ".")
                && isInLayer(root, moduleOf(root, packageName), DOMAIN, packageName);
    }

    /** Whether a package is a module's given layer, such as {@code domain}, or lies below it. */
    private static boolean isInLayer(String root, String module, String layer, String packageName) {
        if (module.isEmpty()) {
            return false;
        }
        String layerPackage = root + "." + module + "." + layer;
        return packageName.equals(layerPackage) || packageName.startsWith(layerPackage + ".");
    }

    /**
     * The schema of the table beside the owner's that a field maps, or empty when the field maps
     * none; a table without a schema answers the empty string.
     */
    private static Optional<String> secondaryTableSchema(JavaField field) {
        Optional<JoinTable> joinTable = field.tryGetAnnotationOfType(JoinTable.class);
        if (joinTable.isPresent()) {
            return joinTable.map(JoinTable::schema);
        }
        if (field.isAnnotatedWith(ElementCollection.class)) {
            return Optional.of(field.tryGetAnnotationOfType(CollectionTable.class)
                    .map(CollectionTable::schema)
                    .orElse(""));
        }
        boolean defaultJoinTable = field.tryGetAnnotationOfType(OneToMany.class)
                        .map(oneToMany -> oneToMany.mappedBy().isEmpty())
                        .orElse(false)
                && !field.isAnnotatedWith(JoinColumn.class);
        boolean manyToMany = field.tryGetAnnotationOfType(ManyToMany.class)
                .map(relation -> relation.mappedBy().isEmpty())
                .orElse(false);
        return defaultJoinTable || manyToMany ? Optional.of("") : Optional.empty();
    }

    private static Stream<JavaField> relationshipFields(JavaClass item) {
        return item.getFields().stream().filter(field -> RELATIONSHIPS.stream().anyMatch(field::isAnnotatedWith));
    }

    /** The classes under the root that a relationship field names, its type arguments included. */
    private static Stream<JavaClass> targetsOf(String root, JavaField field) {
        return erasuresIn(field.getType()).filter(type -> type.getPackageName().startsWith(root + "."));
    }

    /**
     * Each entity's owners: the aggregate roots that reach it through relationship fields without
     * passing another root.
     */
    private static Map<JavaClass, Set<JavaClass>> ownersOf(String root, Collection<JavaClass> allClasses) {
        Map<JavaClass, Set<JavaClass>> owners = new HashMap<>();
        allClasses.stream().filter(RestrictedTypes::isAggregate).forEach(aggregate -> {
            Deque<JavaClass> toVisit = new ArrayDeque<>(List.of(aggregate));
            Set<JavaClass> reached = new HashSet<>();
            while (!toVisit.isEmpty()) {
                relationshipFields(toVisit.pop())
                        .flatMap(field -> targetsOf(root, field))
                        .filter(target -> !RestrictedTypes.isAggregate(target))
                        .filter(reached::add)
                        .forEach(target -> {
                            owners.computeIfAbsent(target, ignored -> new HashSet<>())
                                    .add(aggregate);
                            toVisit.push(target);
                        });
            }
        });
        return owners;
    }

    /**
     * Whether a relationship from {@code item} to {@code target} stays inside one aggregate. The
     * target must be in the same module. If the target is a root, {@code item} must be a child that
     * the root owns. If not, no aggregate but {@code item}'s own may reach the target.
     */
    private static boolean staysInsideTheAggregate(
            String root, JavaClass item, JavaClass target, Map<JavaClass, Set<JavaClass>> owners) {
        if (!moduleOf(root, target.getPackageName()).equals(moduleOf(root, item.getPackageName()))) {
            return false;
        }
        Set<JavaClass> itemsAggregate =
                RestrictedTypes.isAggregate(item) ? Set.of(item) : owners.getOrDefault(item, Set.of());
        if (RestrictedTypes.isAggregate(target)) {
            return !RestrictedTypes.isAggregate(item) && itemsAggregate.contains(target);
        }
        Set<JavaClass> targetsOwners = owners.getOrDefault(target, Set.of());
        return targetsOwners.size() <= 1 && itemsAggregate.containsAll(targetsOwners);
    }

    private static boolean isMapped(JavaClass item) {
        return MAPPED_TYPES.stream().anyMatch(item::isAnnotatedWith);
    }

    private static Stream<JavaField> persistentFields(JavaClass item) {
        return item.getFields().stream()
                .filter(field -> !field.getModifiers().contains(JavaModifier.STATIC))
                .filter(field -> !field.getModifiers().contains(JavaModifier.TRANSIENT))
                .filter(field -> !field.isAnnotatedWith(Transient.class));
    }

    /** An enum field, or an element collection whose element or map value is an enum. */
    private static boolean storesAnEnumValue(JavaField field) {
        if (field.getRawType().isEnum()) {
            return true;
        }
        if (!field.isAnnotatedWith(ElementCollection.class)) {
            return false;
        }
        List<JavaType> arguments = typeArguments(field);
        boolean map = field.getRawType().isAssignableTo(Map.class);
        int value = map ? 1 : 0;
        return arguments.size() > value && arguments.get(value).toErasure().isEnum();
    }

    /** A map, of values or of entities, whose key is an enum. */
    private static boolean keysAMapByAnEnum(JavaField field) {
        List<JavaType> arguments = typeArguments(field);
        return field.getRawType().isAssignableTo(Map.class)
                && !arguments.isEmpty()
                && arguments.get(0).toErasure().isEnum();
    }

    private static List<JavaType> typeArguments(JavaField field) {
        return field.getType() instanceof JavaParameterizedType parameterized
                ? parameterized.getActualTypeArguments()
                : List.of();
    }

    private static boolean isStoredByName(JavaField field) {
        return field.tryGetAnnotationOfType(Enumerated.class)
                .map(enumerated -> enumerated.value() == EnumType.STRING)
                .orElse(false);
    }

    private static boolean isKeyedByName(JavaField field) {
        return field.tryGetAnnotationOfType(MapKeyEnumerated.class)
                .map(enumerated -> enumerated.value() == EnumType.STRING)
                .orElse(false);
    }

    /**
     * The first package segment below the root: a module's name, or {@code shared} or {@code web};
     * empty for the root package itself.
     */
    private static String moduleOf(String root, String packageName) {
        return packageName.equals(root)
                ? ""
                : packageName.substring(root.length() + 1).split("\\.")[0];
    }

    /** The erasure of a type and of every type argument inside it, at any depth. */
    private static Stream<JavaClass> erasuresIn(JavaType type) {
        Stream<JavaClass> self = Stream.of(type.toErasure());
        if (type instanceof JavaParameterizedType parameterized) {
            return Stream.concat(
                    self, parameterized.getActualTypeArguments().stream().flatMap(PersistenceRules::erasuresIn));
        }
        return self;
    }
}
