package com.dispatchflow.fleet.application.port.out;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.Optional;

/**
 * Fleet's one register, in memory, for application tests. It keeps the register it is given and does
 * to it what the JPA adapter's writes do: {@link #add} refuses a register that is already stored
 * with {@code StaleVersion}, as a losing first save does, and {@link #save} refuses a register whose
 * version moved since it was loaded, as {@code VersionedSave} does. Both publish the register's
 * events through {@code SaveEvents.publish} and move its version, by {@link
 * com.dispatchflow.shared.AsSaved#saveInMemory} (ADR-126, ADR-127).
 */
public final class InMemoryFleetRegisterRepository implements FleetRegisterRepository {

    private static final String KIND = FleetRegister.class.getSimpleName();

    private FleetRegister register;
    private Version storedVersion;

    /**
     * Keeps a register a test built and saved, at the version it was saved at.
     *
     * @param saved the register, saved at least once
     * @return this repository
     * @throws IllegalArgumentException when the register was never saved
     */
    public InMemoryFleetRegisterRepository addSaved(FleetRegister saved) {
        this.storedVersion = saved.savedVersion()
                .orElseThrow(() -> new IllegalArgumentException("a register added as saved must have been saved"));
        this.register = saved;
        return this;
    }

    @Override
    public Optional<FleetRegister> find() {
        return Optional.ofNullable(register);
    }

    /**
     * The version the register was last stored at, empty before it is first stored. {@link #find}
     * hands out the live instance, so a test reads this to tell a {@code Change} that saved from one
     * that only mutated the loaded register without calling {@code add} or {@code save}.
     *
     * @return the stored version, or empty
     */
    public Optional<Version> storedVersion() {
        return Optional.ofNullable(storedVersion);
    }

    @Override
    public void add(FleetRegister register) {
        if (register.savedVersion().isPresent()) {
            throw new IllegalArgumentException("add takes a register never saved");
        }
        if (this.register != null) {
            throw new StaleVersion(KIND, FleetRegister.KEY);
        }
        saveInMemory(register);
        this.register = register;
        this.storedVersion = register.version();
    }

    @Override
    public void save(FleetRegister register) {
        if (this.register == null) {
            throw new IllegalStateException("save takes a register that was added or held");
        }
        if (!register.version().equals(storedVersion)) {
            throw new StaleVersion(KIND, FleetRegister.KEY);
        }
        saveInMemory(register);
        this.register = register;
        this.storedVersion = register.version();
    }
}
