package com.dispatchflow;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the DispatchFlow core backend.
 *
 * <p>Component scanning starts here, so every bounded context lives in a sub-package of
 * {@code com.dispatchflow}.
 */
@SpringBootApplication
public class DispatchFlowApplication {

    /** How Spring Boot tells an option from a bare argument, which it ignores. */
    private static final String OPTION_PREFIX = "--";

    /** The commands the jar runs in the core's place, each only as the first argument. */
    private static final Set<String> COMMANDS = Set.of(MigrateCommand.NAME, SchemaDraftCommand.NAME);

    /**
     * Starts the core backend, or, when the first argument is {@value MigrateCommand#NAME}, applies
     * the pending migrations and returns ({@link MigrateCommand}), or, when it is {@value
     * SchemaDraftCommand#NAME}, writes the schema draft and returns ({@link SchemaDraftCommand}).
     *
     * @param args command-line arguments, passed on to Spring Boot, the command's name left out
     * @throws IllegalArgumentException when the first argument is neither {@value
     *     MigrateCommand#NAME} nor {@value SchemaDraftCommand#NAME}, and some argument isn't a
     *     {@code --} option or is either command written as an option, such as {@code --migrate}.
     *     Spring Boot would ignore it, so a misplaced or misspelt command would start the whole
     *     core in the migrate step's place, holding the owner's credential, and never exit
     *     (ADR-146)
     */
    public static void main(String[] args) {
        if (args.length > 0 && MigrateCommand.NAME.equals(args[0])) {
            MigrateCommand.run(Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (args.length > 0 && SchemaDraftCommand.NAME.equals(args[0])) {
            SchemaDraftCommand.run(Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (Arrays.stream(args).anyMatch(DispatchFlowApplication::isBareWordOrCommandOption)) {
            // The arguments stay out of the message: one of them may be a password.
            throw new IllegalArgumentException("The core takes only --options, and " + MigrateCommand.NAME + " or "
                    + SchemaDraftCommand.NAME + " only as the first argument, spelt so");
        }
        SpringApplication.run(DispatchFlowApplication.class, args);
    }

    /** A bare word, which the core never reads, or a command written as an option. */
    private static boolean isBareWordOrCommandOption(String argument) {
        if (!argument.startsWith(OPTION_PREFIX)) {
            return true;
        }
        String name = argument.substring(OPTION_PREFIX.length()).split("=", 2)[0];
        return COMMANDS.contains(name.strip().toLowerCase(Locale.ROOT));
    }
}
