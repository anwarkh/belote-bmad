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
import belote.app.lobby.LobbyMessage.SeatTaken;
import belote.app.lobby.LobbyMessage.SessionExpired;
import belote.app.lobby.LobbyMessage.TableClosed;
import belote.app.lobby.LobbyMessage.TakeSeat;
import belote.app.store.CounterIncrement;
import belote.app.store.CounterStore;
import belote.app.store.SnapshotStore;
import belote.app.table.TableActor;
import belote.app.table.TableDirectory;
import belote.app.table.TableEvents;
import belote.app.table.TableIds;
import belote.app.table.TableMessage;
import belote.app.table.TableStateCodec;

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
 * seated from birth. Every seat bound is told back ({@link SeatTaken}), which records the session at that table again
 * if a release reached the lobby after the bind. A leave releases the session ({@link SeatReleased}); the table alone
 * decides it is empty and tells {@link TableClosed}, upon which the lobby drops it from the registry, then stops its
 * actor.
 *
 * <p>An expiring session that holds a table is told to that table ({@link TableMessage.SessionExpired}); the lobby
 * never edits seats nor guesses the game phase. Before the game the table frees the seat and answers
 * {@link SeatReleased}; during the game it keeps the seat, so the token's {@code tableByToken} entry stays and a return
 * with that token is told its table. Until the lobby forgets that table ({@link SeatReleased}, {@link TableClosed})
 * or the token comes back, the expired session's pseudo stays reserved for its token: a hello from another token
 * with that pseudo is refused {@link #PSEUDO_TAKEN}.
 *
 * <p>A test table (FR-42) is created by {@link CreateTable#test()} and published as such in the directory. A session
 * already at its own test table may take more seats there; every other case keeps one table, one seat (AD-8).
 *
 * <p>Each table created counts {@code created} in the {@link CounterStore} before the table exists (AD-10): if the
 * increment throws, no table is created; it is {@code kind = test} for a test table. The lobby hands the
 * {@link SnapshotStore} and the {@link TableStateCodec} on to every table, which snapshots its own changes (AD-3).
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
    private final Stores stores;

    private final Map<String, Session> sessionsByToken = new HashMap<>();
    private final Map<String, Session> sessionsByPseudoKey = new HashMap<>();
    /** Session token → the table it is seated at or reserved for. Kept apart from sessions, which may expire. */
    private final Map<String, String> tableByToken = new HashMap<>();
    /** Pseudo key → the token of an expired session that still holds a table: nobody else may take that pseudo. */
    private final Map<String, String> reservedPseudos = new HashMap<>();
    /** Written by the lobby's thread only, read by any thread: each value is immutable. */
    private volatile TableDirectory tables = TableDirectory.EMPTY;

    /** The stores the lobby counts in and hands on to its tables, and the encoding of the tables' snapshots. */
    public record Stores(CounterStore counters, SnapshotStore snapshots, TableStateCodec codec) {

        public Stores {
            Objects.requireNonNull(counters, "counters");
            Objects.requireNonNull(snapshots, "snapshots");
            Objects.requireNonNull(codec, "codec");
        }
    }

    /**
     * @param tableIds draws the id of each new table
     * @param seeds    draws the seed of each new game, handed to every table
     * @param stores   counts {@code created}, and is handed to every table for its snapshots
     */
    public LobbyActor(Clock clock, Scheduler scheduler, Supplier<String> tableIds, LongSupplier seeds,
            Stores stores) {
        this(clock, scheduler, SessionTokens::newToken, tableIds, seeds, stores);
    }

    LobbyActor(Clock clock, Scheduler scheduler, Supplier<String> tokens, Stores stores) {
        this(clock, scheduler, tokens, TableIds::newId, () -> {
            throw new IllegalStateException("no seed supplier");
        }, stores);
    }

    LobbyActor(Clock clock, Scheduler scheduler, Supplier<String> tokens, Supplier<String> tableIds,
            LongSupplier seeds, Stores stores) {
        super("lobby");
        this.stores = Objects.requireNonNull(stores, "stores");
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
            case SeatReleased released -> {
                tableByToken.remove(released.sessionToken(), released.tableId());
                dropStaleReservations();
            }
            case SeatTaken taken -> onSeatTaken(taken);
            case TableClosed closed -> onTableClosed(closed);
        }
    }

    /**
     * A table bound a seat to the session: it holds that table. A release handled after that bind may have dropped the
     * relation, so it is put back; a session that holds another table is a broken invariant (AD-8), only logged.
     */
    private void onSeatTaken(SeatTaken taken) {
        if (tables.find(taken.tableId()).isEmpty()) {
            return; // the table closed since: its TableClosed already dropped every relation to it
        }
        String held = tableByToken.putIfAbsent(taken.sessionToken(), taken.tableId());
        if (held != null && !held.equals(taken.tableId())) {
            log.atWarn().addKeyValue("tableId", taken.tableId()).addKeyValue("heldTableId", held)
                    .log("seat taken by a session that holds another table");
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
        // Counted first (AD-10): if the store throws, no table exists and the failure drops the message.
        stores.counters().increment(CounterIncrement.of(CounterIncrement.Event.CREATED,
                create.test() ? CounterIncrement.Kind.TEST : CounterIncrement.Kind.REAL));
        String token = session.token;
        TableEvents events = new TableEvents() {
            @Override
            public void seatTaken(String sessionToken) {
                tell(new SeatTaken(sessionToken, tableId));
            }

            @Override
            public void seatLeft(String sessionToken) {
                tell(new SeatReleased(sessionToken, tableId));
            }

            @Override
            public void closed() {
                tell(new TableClosed(tableId));
            }
        };
        TableActor table = new TableActor(tableId, token, session.pseudo, events, seeds, clock, scheduler,
                stores.snapshots(), stores.codec(), create.test());
        tableByToken.put(token, tableId);
        table.start();
        tables = tables.with(table, create.test()); // published before the reply, so the creator can open it at once
        log.atInfo().addKeyValue("tableId", tableId).addKeyValue("tables", tables.size())
                .addKeyValue("test", create.test()).log("table created");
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
        dropStaleReservations();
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
        boolean ownTestTable = take.tableId().equals(held) && tables.isTest(held);
        if (held != null && !ownTestTable) {
            // One table per session (AD-8), whether it is this one or another; leaving the table releases it. The only
            // relaxation: several seats at its own test table (FR-42), which the table itself allows.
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
        String reservedFor = reservedPseudos.get(key);
        boolean reservedForOther = reservedFor != null && !reservedFor.equals(hello.sessionToken());
        if (sessionsByPseudoKey.containsKey(key) || reservedForOther) {
            log.atInfo().addKeyValue("connId", hello.connId()).log("hello rejected: PSEUDO_TAKEN");
            hello.reply().rejected(PSEUDO_TAKEN);
            return;
        }
        boolean recreated = hello.sessionToken() != null;
        String token = recreated ? hello.sessionToken() : tokens.get();
        // The reserving token is back: the recreated session holds its own pseudo, whatever it brings.
        reservedPseudos.values().removeIf(token::equals);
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
        String tableId = tableByToken.get(session.token);
        if (tableId != null) {
            // Its seat may outlive it (a game in progress): the pseudo stays reserved for the token meanwhile.
            reservedPseudos.put(session.pseudoKey, session.token);
            // The table alone decides (AD-1): it frees the seat before the game, through SeatReleased, or keeps it.
            tables.find(tableId).ifPresent(table -> table.tell(new TableMessage.SessionExpired(session.token)));
        }
        log.atInfo().addKeyValue("holdsTable", tableId != null).log("session expired");
    }

    /** Ends the pseudo reservations of the tokens that no longer hold a table. */
    private void dropStaleReservations() {
        reservedPseudos.values().removeIf(token -> !tableByToken.containsKey(token));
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
