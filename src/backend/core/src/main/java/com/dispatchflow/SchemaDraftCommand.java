package com.dispatchflow;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;

/**
 * The {@code schema-draft} command of {@code just core-schema-draft}: writes the DDL Hibernate would
 * generate for the current mapping to {@code target/schema-draft.sql}, a draft to copy into a new
 * migration, then exits (ADR-126). The {@value #PROFILE} profile's
 * properties say where the draft goes and keep every connection closed.
 *
 * <p>Like the migrate command's context ({@link MigrateCommand}), its context holds only what the
 * command needs, here the data source, JPA and the entity scan. No use case, adapter, stand-in or
 * job is built, so a port whose adapter exists only under {@code dev} or {@code test} can't stop
 * the draft (ADR-140 decision 10, ADR-162). The data source is a pool that connects only when
 * asked, and nothing asks. The class is no {@code @Configuration}, so the core's component scan
 * never picks it up.
 */
@ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
@EntityScan(basePackageClasses = DispatchFlowApplication.class)
public final class SchemaDraftCommand {

    /** The first command-line argument that runs this command instead of the core. */
    public static final String NAME = "schema-draft";

    /** The profile the command turns on, whose properties file holds the draft's settings. */
    static final String PROFILE = "schema-draft";

    private SchemaDraftCommand() {}

    /**
     * Writes the draft, then closes the context. Hibernate writes it while the persistence unit
     * starts, so a context that started has written it.
     *
     * @param args Spring Boot's command-line arguments, without the command's name
     * @throws RuntimeException whatever Spring Boot or Hibernate raised, after Spring Boot has logged
     *     it, so the process exits with a non-zero status
     */
    static void run(String... args) {
        new SpringApplicationBuilder(SchemaDraftCommand.class)
                // Spring Boot would name the core's main class in its startup lines, which reads as
                // though the core itself had started.
                .main(SchemaDraftCommand.class)
                .web(WebApplicationType.NONE)
                .profiles(PROFILE)
                .run(args)
                .close();
    }
}
