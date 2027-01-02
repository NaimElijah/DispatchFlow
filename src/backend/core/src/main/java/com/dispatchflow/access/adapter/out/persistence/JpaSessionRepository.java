package com.dispatchflow.access.adapter.out.persistence;

import com.dispatchflow.access.application.port.out.SessionRepository;
import com.dispatchflow.access.domain.AccountGeneration;
import com.dispatchflow.access.domain.TokenHash;
import com.dispatchflow.access.domain.session.Session;
import com.dispatchflow.access.domain.session.SessionGeneration;
import com.dispatchflow.access.domain.session.SessionState;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.SessionId;
import com.dispatchflow.shared.adapter.out.persistence.OpenTransaction;
import com.dispatchflow.shared.adapter.out.persistence.VersionedSave;
import com.dispatchflow.shared.application.StaleVersion;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * Keeps sessions in {@code access.session}, their refresh tokens in {@code access.refresh_token}
 * and their contact times in {@code access.session_contact}.
 *
 * <p>A session's contact times are excluded from its optimistic lock, so a save that only kept or
 * dropped them flushes them with no version check and moves no version (DL §4.1). The session
 * tells which save it needs through {@link Session#hasChangesBeyondContactTimes()}.
 *
 * <p>{@link #findLiveGeneration} reads the database on every call: the revocation cache the port
 * names is not built yet.
 */
@Component
class JpaSessionRepository implements SessionRepository {

    // The entity's name, which the shared save also gives a conflict as its kind.
    private static final String KIND = Session.class.getSimpleName();

    /** The migration's name for the key of a session's contact time, the session and the instant. */
    private static final String CONTACT_KEY = "session_contact_pkey";

    private final Sessions sessions;
    private final VersionedSave versionedSave;
    private final EntityManager entityManager;

    /**
     * Creates the adapter.
     *
     * @param sessions the Spring Data interface
     * @param versionedSave the shared save, which moves the version by exactly 1
     * @param entityManager the transaction-bound entity manager, which flushes an add and a save of
     *     contact times alone, and detaches a session whose revocation the adapter writes
     */
    JpaSessionRepository(Sessions sessions, VersionedSave versionedSave, EntityManager entityManager) {
        this.sessions = Objects.requireNonNull(sessions, "sessions");
        this.versionedSave = Objects.requireNonNull(versionedSave, "versionedSave");
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
    }

    @Override
    public Optional<Session> find(SessionId id) {
        return load(id.value());
    }

    @Override
    public Optional<SessionGeneration> findLiveGeneration(SessionId session) {
        return sessions.findLiveGeneration(session.value()).map(SessionGeneration::of);
    }

    @Override
    public Optional<Session> findByRefreshToken(TokenHash token) {
        return sessions.findIdByRefreshToken(token).flatMap(this::load);
    }

    @Override
    public List<Session> listEndedByRevocation(AccountId account, AccountGeneration revokedTo, Instant revokedAt) {
        return sessions.listIdsEndedByRevocation(account.value(), revokedTo.value(), revokedAt).stream()
                .map(this::load)
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    public List<SessionId> listLiveIds() {
        return toSessionIds(sessions.listLiveIds());
    }

    @Override
    public List<Instant> listContactTimes(AccountId account, Instant from, Instant to) {
        return sessions.listContactTimes(account, from, to);
    }

    @Override
    public void add(Session session) {
        sessions.save(session);
        entityManager.flush();
    }

    /**
     * {@inheritDoc}
     *
     * <p>A session whose change only kept or dropped contact times is flushed as it is: nothing
     * checks or moves its version, because those times are excluded from its optimistic lock. Any
     * other change goes through the shared save.
     *
     * <p>Either way, a contact time this copy keeps that another call stored after it was loaded
     * breaks the times' key, and answers {@code StaleVersion}. No version check sees that conflict,
     * and a retry finds the time already kept. Any other constraint violation passes through.
     */
    @Override
    public void save(Session session) {
        try {
            if (session.hasChangesBeyondContactTimes()) {
                versionedSave.save(session, sessions::save);
                return;
            }
            sessions.save(session);
            entityManager.flush();
        } catch (ConstraintViolationException | DataIntegrityViolationException violation) {
            if (isDuplicateContactTime(violation)) {
                throw new StaleVersion(KIND, session.id().value(), violation);
            }
            throw violation;
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>It detaches the session first, so the persistence context never writes the rest of its
     * change, and then revokes the stored row with one native {@code UPDATE}.
     */
    @Override
    public void saveRevocation(Session session) {
        if (!(session.state() instanceof SessionState.Revoked(Instant revokedAt))) {
            throw new IllegalArgumentException("a live session is saved through save, not saveRevocation");
        }
        entityManager.detach(session);
        sessions.revoke(session.id().value(), revokedAt);
    }

    @Override
    public List<SessionId> deleteEndedUpTo(Instant cutoff) {
        OpenTransaction.require("deleteEndedUpTo");
        return toSessionIds(sessions.deleteEndedUpTo(cutoff, Session.REFRESH_TOKEN_LIFETIME.toString()));
    }

    @Override
    public List<SessionId> listIdsWithContactsBefore(Instant cutoff) {
        return toSessionIds(sessions.listIdsWithContactsBefore(cutoff));
    }

    /** Loads a session whole: its refresh tokens with it, then its contact times into the same instance. */
    private Optional<Session> load(UUID id) {
        Optional<Session> session = sessions.findById(id);
        session.ifPresent(found -> sessions.fetchContactTimes(id));
        return session;
    }

    private static List<SessionId> toSessionIds(List<UUID> keys) {
        return keys.stream().map(SessionId::of).toList();
    }

    private static boolean isDuplicateContactTime(RuntimeException violation) {
        for (Throwable cause = violation; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraint
                    && CONTACT_KEY.equals(constraint.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
