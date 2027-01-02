package com.dispatchflow.access.application.port.out;

import com.dispatchflow.access.domain.AccountGeneration;
import com.dispatchflow.access.domain.TokenHash;
import com.dispatchflow.access.domain.session.Session;
import com.dispatchflow.access.domain.session.SessionGeneration;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.SessionId;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Where sessions are kept, whole, with their contact times and refresh-token chains (DL §3.6,
 * §4.1).
 *
 * <p>No built code calls it yet. The callers its methods name come once sign-in, the session use
 * cases, the nightly retention run and the restore steps are built.
 */
public interface SessionRepository {

    /**
     * The session with an ID.
     *
     * @param id the session's ID
     * @return the session, or empty when no session has the ID
     */
    Optional<Session> find(SessionId id);

    /**
     * A session's state and generation in one answer, which the token check compares with a token's
     * {@code sgen} on every request and the stream's heartbeat reads (ADR-045, NFR-177, NFR-267).
     * It reads no aggregate. Once the revocation cache is built, the adapter answers it through the
     * cache's atomic loader, so the cache sits in the adapter and {@code SessionValidity} keeps one
     * implementation, and {@link RevocationCache#evict(SessionId)} drops the entry after a change.
     *
     * @param session the token's session
     * @return the session's generation while it is live, or empty when no session has the ID or it
     *     is revoked
     */
    Optional<SessionGeneration> findLiveGeneration(SessionId session);

    /**
     * The session whose chain holds a refresh token with the hash, current or not, which {@code
     * Session.exchange} judges (NFR-88, NFR-178), and which a sign-out revokes (NFR-89).
     *
     * @param token the hash of the presented refresh token
     * @return the session, or empty when no chain keeps the token
     */
    Optional<Session> findByRefreshToken(TokenHash token);

    /**
     * The sessions an account's revocation ended, which the listener on {@code SessionsRevoked}
     * dates through {@code Session.revokeWithAccount} (NFR-90, NFR-258, ADR-116): those begun under
     * a generation older than {@code revokedTo} that are live, or that were revoked after {@code
     * revokedAt}, as a session signed out after its account's revocation but before the listener
     * ran. A session revoked earlier, or begun under {@code revokedTo} or later, is left out, since
     * {@code revokeWithAccount} would change nothing on it.
     *
     * @param account the account
     * @param revokedTo the account's generation after the revocation, which the event carries
     * @param revokedAt when the account's sessions were revoked
     * @return those sessions, possibly none
     */
    List<Session> listEndedByRevocation(AccountId account, AccountGeneration revokedTo, Instant revokedAt);

    /**
     * Every live session of every account, which the restore's server step revokes (NFR-252). It
     * answers IDs, so each session is loaded, revoked and saved in its own transaction.
     *
     * @return their IDs, in any order
     */
    List<SessionId> listLiveIds();

    /**
     * The contact times of every session of an account within a span, both ends included, revoked
     * sessions included: a session signed out since its contact still counts (BR-133, NFR-280).
     *
     * @param account the reporting account
     * @param from the first instant of the span
     * @param to the last instant of the span, not before {@code from}
     * @return the contact times in the span, in time order; empty when there was none
     */
    List<Instant> listContactTimes(AccountId account, Instant from, Instant to);

    /**
     * Stores a new session (DL §3.6).
     *
     * @param session the new session, never saved
     */
    void add(Session session);

    /**
     * Stores a changed session with a version check (DL §3.6, BR-76). A change that only recorded
     * or dropped contact times moves no version, so the adapter writes those times alone, with no
     * version check, and a contact never makes a refresh fail (DL §4.1).
     *
     * @param session the changed session
     * @throws StaleVersion when the stored session is no longer at the version it was loaded at;
     *     when a save with a version check deadlocks or times out waiting for another writer's
     *     lock; or when another call stored one of the contact times it keeps since it was loaded,
     *     which a retry finds kept
     */
    void save(Session session);

    /**
     * Stores a session the domain revoked, with no version check, so a version conflict never loses
     * the revocation: the one {@code Session.exchange} makes on a reused token (NFR-88), and a
     * sign-out's through {@code Session.revoke} (NFR-89). The domain decides the revocation and its
     * instant; the adapter applies no rule but the live-row guard. It writes the session's revoked
     * state only over a stored row that is still live, so a revocation already stored is kept, and
     * moves the version, so a concurrent save of a copy read before fails its own check rather than
     * writing the session live again. It writes nothing else: the rest of a refused exchange, the
     * old tokens it dropped, is housekeeping a revoked session never needs.
     *
     * <p>No version check is needed because a session only ever moves from live to revoked, and
     * nothing un-revokes one, so the write can't overwrite a change it should have seen. A retry of
     * the whole exchange could meet a conflict each time, and lose the revocation in the end.
     *
     * @param session the session, revoked by {@code Session.revoke} or {@code Session.exchange}
     * @throws IllegalArgumentException when the session is live: the use case saves a live session
     *     through {@link #save}, so this is a programming error rather than a refusal
     */
    void saveRevocation(Session session);

    /**
     * Deletes every session that ended at or before an instant, by {@code Session.endedAt}:
     * sessions are deleted 30 days after they end (NFR-258). A session that ended by its token's
     * expiry was never revoked, so it may still hold a push address, which the caller removes by
     * the IDs answered. It is refused when no read-write transaction is open.
     *
     * @param cutoff the latest end that is due
     * @return the IDs of the sessions deleted, each once, in any order
     */
    List<SessionId> deleteEndedUpTo(Instant cutoff);

    /**
     * The sessions holding a contact time older than an instant, whose old times the retention job
     * drops through {@code Session.dropOldContacts} (NFR-280).
     *
     * @param cutoff the oldest contact time kept
     * @return their IDs, in any order
     */
    List<SessionId> listIdsWithContactsBefore(Instant cutoff);
}
