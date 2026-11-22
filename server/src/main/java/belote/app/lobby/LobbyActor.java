package belote.app.lobby;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import belote.app.Actor;
import belote.app.Clock;
import belote.app.Scheduler;
import belote.app.TimerToken;
import belote.app.Timing;
import belote.app.lobby.LobbyMessage.ConnectionLost;
import belote.app.lobby.LobbyMessage.Hello;
import belote.app.lobby.LobbyMessage.SessionExpired;

/**
 * Owner of the sessions and of pseudo uniqueness (AD-7, AD-8). A session is bound to its token; connections are only
 * channels, and a session may have several at once (AD-13). A session left with no live connection expires after
 * {@link Timing#SESSION_TTL_MS}, which frees its pseudo; any new connection in between makes that timer stale.
 *
 * <p>Presence detection belongs to the WebSocket adapter (AD-9): the lobby arms no presence timer, it only learns
 * of lost connections through {@link ConnectionLost}. Logs carry the {@code connId} only, never a pseudo or token.
 */
public final class LobbyActor extends Actor<LobbyMessage> {

    public static final String PSEUDO_TAKEN = "PSEUDO_TAKEN";

    private static final Logger log = LoggerFactory.getLogger(LobbyActor.class);

    private final Clock clock;
    private final Scheduler scheduler;
    private final Supplier<String> tokens;

    private final Map<String, Session> sessionsByToken = new HashMap<>();
    private final Map<String, Session> sessionsByPseudoKey = new HashMap<>();

    public LobbyActor(Clock clock, Scheduler scheduler) {
        this(clock, scheduler, SessionTokens::newToken);
    }

    LobbyActor(Clock clock, Scheduler scheduler, Supplier<String> tokens) {
        super("lobby");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.tokens = Objects.requireNonNull(tokens, "tokens");
    }

    /** Pseudo identity: Unicode NFC, case-insensitive, after trimming spaces. */
    static String pseudoKey(String pseudo) {
        return Normalizer.normalize(pseudo.strip(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    @Override
    protected void handle(LobbyMessage message) {
        switch (message) {
            case Hello hello -> onHello(hello);
            case ConnectionLost lost -> onConnectionLost(lost);
            case SessionExpired expired -> onSessionExpired(expired);
        }
    }

    private void onHello(Hello hello) {
        Session known = hello.sessionToken() == null ? null : sessionsByToken.get(hello.sessionToken());
        if (known != null) {
            // A known token wins: the session keeps its own pseudo, the one in the hello is ignored.
            boolean wasOffline = known.connIds.isEmpty();
            known.connIds.add(hello.connId());
            known.version++; // any pending expiry timer is now stale
            log.atInfo().addKeyValue("connId", hello.connId())
                    .log(wasOffline ? "ConnectionRestored" : "session connection added");
            hello.reply().welcome(known.token);
            return;
        }
        String pseudo = hello.pseudo().strip();
        String key = pseudoKey(pseudo);
        if (sessionsByPseudoKey.containsKey(key)) {
            log.atInfo().addKeyValue("connId", hello.connId()).log("hello rejected: PSEUDO_TAKEN");
            hello.reply().rejected(PSEUDO_TAKEN);
            return;
        }
        boolean recreated = hello.sessionToken() != null;
        String token = recreated ? hello.sessionToken() : tokens.get();
        Session session = new Session(token, pseudo, key);
        session.connIds.add(hello.connId());
        sessionsByToken.put(token, session);
        sessionsByPseudoKey.put(key, session);
        log.atInfo().addKeyValue("connId", hello.connId()).addKeyValue("recreated", recreated)
                .log("session created");
        hello.reply().welcome(token);
    }

    private void onConnectionLost(ConnectionLost lost) {
        Session session = sessionsByToken.get(lost.sessionToken());
        if (session == null || !session.connIds.remove(lost.connId())) {
            return;
        }
        log.atInfo().addKeyValue("connId", lost.connId()).addKeyValue("liveConnections", session.connIds.size())
                .log("ConnectionLost");
        if (session.connIds.isEmpty()) {
            session.version++;
            session.offlineSince = clock.nowMillis();
            armExpiry(session, Timing.SESSION_TTL_MS);
        }
    }

    private void onSessionExpired(SessionExpired expired) {
        Session session = sessionsByToken.get(expired.sessionToken());
        if (session == null || !expired.timer().isCurrent(session.version) || !session.connIds.isEmpty()) {
            return; // stale: the session reconnected (or is already gone) since the timer was armed
        }
        long remaining = session.offlineSince + Timing.SESSION_TTL_MS - clock.nowMillis();
        if (remaining > 0) {
            armExpiry(session, remaining); // fired early against the clock: wait for the rest
            return;
        }
        sessionsByToken.remove(session.token);
        sessionsByPseudoKey.remove(session.pseudoKey);
        log.atInfo().log("session expired");
    }

    private void armExpiry(Session session, long delayMs) {
        TimerToken<LobbyMessage.Timer> timer = new TimerToken<>(session.version, LobbyMessage.Timer.SESSION_EXPIRY);
        scheduler.schedule(this, new SessionExpired(session.token, timer), delayMs);
    }

    /**
     * Mutable session state, confined to the lobby's thread. {@code pseudo} is kept as typed (trimmed) for the lobby
     * view (epic 3); uniqueness uses its case-insensitive {@code pseudoKey}.
     */
    private static final class Session {

        final String token;
        final String pseudo;
        final String pseudoKey;
        final Set<String> connIds = new LinkedHashSet<>();
        long version;
        long offlineSince;

        Session(String token, String pseudo, String pseudoKey) {
            this.token = token;
            this.pseudo = pseudo;
            this.pseudoKey = pseudoKey;
        }
    }
}
