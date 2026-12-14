package belote.app.lobby;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import belote.app.Actor;
import belote.app.Clock;
import belote.app.Scheduler;
import belote.app.TimerToken;
import belote.app.Timing;
import belote.app.lobby.LobbyMessage.ConnectionLost;
import belote.app.lobby.LobbyMessage.CreateTable;
import belote.app.lobby.LobbyMessage.Hello;
import belote.app.lobby.LobbyMessage.SeatReleased;
import belote.app.lobby.LobbyMessage.SessionExpired;
import belote.app.lobby.LobbyMessage.TableClosed;
import belote.app.lobby.LobbyMessage.TakeSeat;
import belote.app.table.TableActor;
import belote.app.table.TableDirectory;
import belote.app.table.TableEvents;
import belote.app.table.TableIds;
import belote.app.table.TableMessage;

/**
 * Owner of the sessions and of pseudo uniqueness (AD-7, AD-8). A session is bound to its token; connections are only
 * channels, and a session may have several at once (AD-13). A session left with no live connection expires after
 * {@link Timing#SESSION_TTL_MS}, which frees its pseudo; any new connection in between makes that timer stale.
 *
 * <p>Presence detection belongs to the WebSocket adapter (AD-9): the lobby arms no presence timer, it only learns
 * of lost connections through {@link ConnectionLost}. Logs carry the {@code connId} only, never a pseudo or token.
 *
 * <p>It also owns the registry of table actors and the relation session → at most one table (AD-8). It creates and
 * starts each {@link TableActor}, then publishes a new immutable {@link TableDirectory}, read by the WebSocket adapter
 * through {@link #tables()} to route table commands. An arrival at a table reserves the session for that table before
 * the table confirms; a refusal releases it. The creator of a table is seated at N at once, so every table has someone
 * seated from birth. A leave releases the session ({@link SeatReleased}); the table alone decides it is empty and tells
 * {@link TableClosed}, upon which the lobby drops it from the registry, then stops its actor.
 */
public final class LobbyActor extends Actor<LobbyMessage> {

    public static final String PSEUDO_TAKEN = "PSEUDO_TAKEN";
    public static final String UNKNOWN_TABLE = TableActor.UNKNOWN_TABLE;
    /** A command from a token the lobby does not know: a protocol error, as the adapter only sends after welcome. */
    public static final String BAD_MESSAGE = "BAD_MESSAGE";

    private static final Logger log = LoggerFactory.getLogger(LobbyActor.class);

    private final Clock clock;
    private final Scheduler scheduler;
    private final Supplier<String> tokens;
    private final Supplier<String> tableIds;
    private final LongSupplier seeds;

    private final Map<String, Session> sessionsByToken = new HashMap<>();
    private final Map<String, Session> sessionsByPseudoKey = new HashMap<>();
    /** Session token → the table it is seated at or reserved for. Kept apart from sessions, which may expire. */
    private final Map<String, String> tableByToken = new HashMap<>();
    /** Written by the lobby's thread only, read by any thread: each value is immutable. */
    private volatile TableDirectory tables = TableDirectory.EMPTY;

    /**
     * @param tableIds draws the id of each new table
     * @param seeds    draws the seed of each new game, handed to every table
     */
    public LobbyActor(Clock clock, Scheduler scheduler, Supplier<String> tableIds, LongSupplier seeds) {
        this(clock, scheduler, SessionTokens::newToken, tableIds, seeds);
    }

    LobbyActor(Clock clock, Scheduler scheduler, Supplier<String> tokens) {
        this(clock, scheduler, tokens, TableIds::newId, () -> {
            throw new IllegalStateException("no seed supplier");
        });
    }

    LobbyActor(Clock clock, Scheduler scheduler, Supplier<String> tokens, Supplier<String> tableIds,
            LongSupplier seeds) {
        super("lobby");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.tokens = Objects.requireNonNull(tokens, "tokens");
        this.tableIds = Objects.requireNonNull(tableIds, "tableIds");
        this.seeds = Objects.requireNonNull(seeds, "seeds");
    }

    /** The current immutable copy of the table registry (AD-8). Safe to call from any thread. */
    public TableDirectory tables() {
        return tables;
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
            case CreateTable create -> onCreateTable(create);
            case TakeSeat take -> onTakeSeat(take);
            case SeatReleased released -> tableByToken.remove(released.sessionToken(), released.tableId());
            case TableClosed closed -> onTableClosed(closed);
        }
    }

    private void onCreateTable(CreateTable create) {
        Session session = sessionsByToken.get(create.sessionToken());
        if (session == null) {
            create.reply().rejected(create.cmdId(), BAD_MESSAGE);
            return;
        }
        String held = tableByToken.get(session.token);
        if (held != null) {
            create.reply().alreadySeated(create.cmdId(), held); // one table per session (AD-8)
            return;
        }
        String tableId = tableIds.get();
        String token = session.token;
        TableEvents events = new TableEvents() {
            @Override
            public void seatLeft(String sessionToken) {
                tell(new SeatReleased(sessionToken, tableId));
            }

            @Override
            public void closed() {
                tell(new TableClosed(tableId));
            }
        };
        TableActor table = new TableActor(tableId, token, session.pseudo, events, seeds, clock, scheduler);
        tableByToken.put(token, tableId);
        table.start();
        tables = tables.with(table); // published before the reply, so the creator can open it at once
        log.atInfo().addKeyValue("tableId", tableId).addKeyValue("tables", tables.size()).log("table created");
        create.reply().created(create.cmdId(), tableId);
    }

    /** The table is empty: gone from the registry first, then stopped, so it still answers what was queued. */
    private void onTableClosed(TableClosed closed) {
        TableActor table = tables.find(closed.tableId()).orElse(null);
        if (table == null) {
            return;
        }
        tables = tables.without(closed.tableId());
        tableByToken.values().removeIf(closed.tableId()::equals);
        table.stop();
        log.atInfo().addKeyValue("tableId", closed.tableId()).addKeyValue("tables", tables.size())
                .log("table removed");
    }

    private void onTakeSeat(TakeSeat take) {
        Session session = sessionsByToken.get(take.sessionToken());
        if (session == null) {
            take.sink().rejected(take.cmdId(), BAD_MESSAGE);
            return;
        }
        TableActor table = tables.find(take.tableId()).orElse(null);
        if (table == null) {
            take.sink().rejected(take.cmdId(), UNKNOWN_TABLE);
            return;
        }
        String held = tableByToken.get(session.token);
        if (held != null) {
            // One table per session (AD-8), whether it is this one or another; leaving the table releases it.
            take.sink().alreadySeated(take.cmdId(), held);
            return;
        }
        tableByToken.put(session.token, take.tableId());
        String token = session.token;
        String tableId = take.tableId();
        table.tell(new TableMessage.TakeSeat(take.cmdId(), token, session.pseudo, take.seat(),
                take.sink(), () -> tell(new SeatReleased(token, tableId))));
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
            hello.reply().welcome(known.token, tableByToken.get(known.token));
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
        hello.reply().welcome(token, tableByToken.get(token)); // a recreated token may still hold a seat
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
     * view and the table seats (epic 3); uniqueness uses its case-insensitive {@code pseudoKey}.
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
