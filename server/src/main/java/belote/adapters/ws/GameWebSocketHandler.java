package belote.adapters.ws;

import java.io.IOException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import belote.adapters.ws.protocol.Messages;
import belote.adapters.ws.protocol.Messages.ChangeSeat;
import belote.adapters.ws.protocol.Messages.Command;
import belote.adapters.ws.protocol.Messages.CreateTable;
import belote.adapters.ws.protocol.Messages.DoubleBid;
import belote.adapters.ws.protocol.Messages.ExitReason;
import belote.adapters.ws.protocol.Messages.Hello;
import belote.adapters.ws.protocol.Messages.LeaveTable;
import belote.adapters.ws.protocol.Messages.Message;
import belote.adapters.ws.protocol.Messages.OpenTable;
import belote.adapters.ws.protocol.Messages.Ping;
import belote.adapters.ws.protocol.Messages.PlaceBid;
import belote.adapters.ws.protocol.Messages.PlayCard;
import belote.adapters.ws.protocol.Messages.RedoubleBid;
import belote.adapters.ws.protocol.Messages.Rejected;
import belote.adapters.ws.protocol.Messages.SeatCommand;
import belote.adapters.ws.protocol.Messages.SetReady;
import belote.adapters.ws.protocol.Messages.TableCreated;
import belote.adapters.ws.protocol.Messages.TableExit;
import belote.adapters.ws.protocol.Messages.TakeSeat;
import belote.adapters.ws.protocol.Messages.Welcome;
import belote.adapters.ws.protocol.TableViews;
import belote.app.lobby.CreateTableReply;
import belote.app.lobby.HelloReply;
import belote.app.lobby.LobbyActor;
import belote.app.lobby.LobbyMessage;
import belote.app.table.TableActor;
import belote.app.table.TableMessage;
import belote.app.table.TableView;
import belote.app.table.TableViewSink;
import belote.domain.Action;
import belote.domain.Card;
import belote.domain.Declaration;
import belote.domain.Seat;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * The WebSocket adapter on {@code /ws} (AD-6, AD-9, AD-16). Every session is wrapped in a
 * {@link ConcurrentWebSocketSessionDecorator}, since the handler, the lobby and the presence sweep all send on it.
 * {@code hello} must come first ({@code ping} excepted) and only once; it is told to the {@link LobbyActor}, which
 * answers through {@link HelloReply}. A welcomed connection that closes or falls silent is reported to the lobby as
 * {@link LobbyMessage.ConnectionLost}, exactly once.
 *
 * <p>Table commands are accepted only after {@code welcome}. Creating a table and taking a seat go through the lobby
 * (AD-8); the other table commands go straight to the table, found in the lobby's published
 * {@link belote.app.table.TableDirectory} ({@code UNKNOWN_TABLE} otherwise). A connection follows at most one table:
 * {@code openTable} makes it a watcher of that table, and a lost connection is unwatched. A {@code tableExit} makes it
 * forget that table.
 *
 * <p>{@code hello.watchSeats} (entry 9) are kept on the connection and passed in every {@link TableMessage.Watch} it
 * sends. The table alone chooses the views of each watcher: only it knows which seats the session holds. This adapter
 * filters nothing.
 *
 * <p>Logs carry only the opaque connection id: never a pseudo, a token or a payload (AD-7).
 */
public final class GameWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(GameWebSocketHandler.class);

    static final String BAD_MESSAGE = "BAD_MESSAGE";
    static final String UNKNOWN_TABLE = LobbyActor.UNKNOWN_TABLE;
    static final String ALREADY_SEATED = TableActor.ALREADY_SEATED;
    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 256 * 1024;

    private final ObjectMapper mapper;
    private final LobbyActor lobby;
    private final PresenceMonitor presence;
    private final Map<String, Connection> connections = new ConcurrentHashMap<>();

    public GameWebSocketHandler(ObjectMapper mapper, LobbyActor lobby, PresenceMonitor presence) {
        this.mapper = mapper;
        this.lobby = lobby;
        this.presence = presence;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        // AD-16: larger messages close the connection with 1009 (Tomcat resizes its buffer to the session limit).
        session.setTextMessageSizeLimit(WebSocketConfig.MAX_MESSAGE_CHARS);
        session.setBinaryMessageSizeLimit(WebSocketConfig.MAX_MESSAGE_CHARS);
        Connection connection = new Connection(session.getId(),
                new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT_BYTES));
        connection.sink = new Sink(connection);
        connections.put(connection.id, connection);
        presence.track(connection.id, () -> send(connection, new Ping()), () -> silent(connection));
        log.atInfo().addKeyValue("connId", connection.id).log("ws connection opened");
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        presence.forget(session.getId());
        Connection connection = connections.remove(session.getId());
        log.atInfo().addKeyValue("connId", session.getId()).addKeyValue("closeCode", status.getCode())
                .log("ws connection closed");
        if (connection != null) {
            connectionLost(connection);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage textMessage) {
        Connection connection = connections.get(session.getId());
        if (connection == null) {
            return;
        }
        presence.received(connection.id);
        Message message;
        try {
            message = mapper.readValue(textMessage.getPayload(), Message.class);
        } catch (JacksonException e) {
            // The exception message may quote the payload: only its class is logged.
            reject(connection, e.getClass().getSimpleName());
            return;
        }
        switch (message) {
            case null -> reject(connection, "null message");
            case Ping ignored -> {
                // Heartbeat (AD-9): any message counts as a sign of life, no reply required.
            }
            case Hello hello when hello.pseudo() != null && !hello.pseudo().isBlank() && hello.watchSeats() != null
                    && !hello.watchSeats().contains(null) -> onHello(connection, hello);
            case Command command when connection.isWelcomed() && isWellFormed(command) ->
                    onCommand(connection, command);
            default -> reject(connection, connection.isWelcomed() || message instanceof Hello
                    ? "unexpected " + Messages.typeOf(message) : "hello expected first");
        }
    }

    private void onHello(Connection connection, Hello hello) {
        if (!connection.beginHello()) {
            reject(connection, "second hello");
            return;
        }
        List<String> seats = hello.watchSeats().stream().map(Enum::name).toList();
        connection.watchSeats(hello.watchSeats().stream().map(TableViews::seat).toList());
        lobby.tell(new LobbyMessage.Hello(connection.id, hello.pseudo(), hello.sessionToken(), seats,
                new Reply(connection)));
    }

    /**
     * Required fields present, card code valid. Anything else is {@code BAD_MESSAGE}, without its {@code cmdId}; an
     * unknown {@code declaration} already fails parsing, hence {@code BAD_MESSAGE} too.
     */
    private static boolean isWellFormed(Command command) {
        if (command.cmdId() == null || command.cmdId().isBlank()) {
            return false;
        }
        return switch (command) {
            case CreateTable ignored -> true;
            case OpenTable open -> open.tableId() != null;
            case SeatCommand seatCommand when seatCommand.tableId() == null || seatCommand.seat() == null -> false;
            case ChangeSeat move -> move.to() != null;
            case PlaceBid bid -> bid.value() != null && bid.trump() != null;
            case PlayCard play -> isCardCode(play.card());
            case SeatCommand ignored -> true;
        };
    }

    private static boolean isCardCode(String code) {
        try {
            Card.parse(code);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private void onCommand(Connection connection, Command command) {
        String token = connection.token();
        Sink sink = connection.sink;
        switch (command) {
            case CreateTable create ->
                    lobby.tell(new LobbyMessage.CreateTable(create.cmdId(), token, create.asksForTest(),
                            new CreateReply(connection)));
            case OpenTable open -> withTable(connection, open.cmdId(), open.tableId(),
                    table -> connection.watch(table, new TableMessage.Watch(connection.id, open.cmdId(), token,
                            connection.watchSeats(), sink)));
            case TakeSeat take -> {
                // The connection follows the table it sits at, through its own watch: one table per connection, and
                // unwatched on close. Told before the lobby forwards the seat, so the table knows the watcher first.
                lobby.tables().find(take.tableId()).ifPresent(table -> connection.watchIfNotWatching(table,
                        new TableMessage.Watch(connection.id, take.cmdId(), token, connection.watchSeats(), sink)));
                lobby.tell(new LobbyMessage.TakeSeat(take.cmdId(), token, take.tableId(),
                        TableViews.seat(take.seat()), sink));
            }
            case SetReady ready -> withTable(connection, ready.cmdId(), ready.tableId(), table -> table.tell(
                    new TableMessage.SetReady(ready.cmdId(), token, TableViews.seat(ready.seat()), sink)));
            case ChangeSeat move -> withTable(connection, move.cmdId(), move.tableId(), table -> table.tell(
                    new TableMessage.ChangeSeat(move.cmdId(), token, TableViews.seat(move.seat()),
                            TableViews.seat(move.to()), sink)));
            case LeaveTable leave -> withTable(connection, leave.cmdId(), leave.tableId(), table -> table.tell(
                    new TableMessage.Leave(leave.cmdId(), token, TableViews.seat(leave.seat()), sink)));
            case PlaceBid bid -> play(connection, bid, new Action.PlaceBid(TableViews.seat(bid.seat()), bid.value(),
                    TableViews.suit(bid.trump())));
            case Messages.Pass pass -> play(connection, pass, new Action.Pass(TableViews.seat(pass.seat())));
            case DoubleBid d -> play(connection, d, new Action.Double(TableViews.seat(d.seat())));
            case RedoubleBid r -> play(connection, r, new Action.Redouble(TableViews.seat(r.seat())));
            case PlayCard card -> play(connection, card, new Action.PlayCard(TableViews.seat(card.seat()),
                    Card.parse(card.card()), card.declaration() == null ? Declaration.NONE
                            : Declaration.valueOf(card.declaration().name())));
        }
    }

    private void play(Connection connection, SeatCommand command, Action action) {
        Seat seat = TableViews.seat(command.seat());
        withTable(connection, command.cmdId(), command.tableId(), table -> table.tell(
                new TableMessage.Play(command.cmdId(), connection.token(), seat, action, connection.sink)));
    }

    private void withTable(Connection connection, String cmdId, String tableId, Consumer<TableActor> then) {
        lobby.tables().find(tableId).ifPresentOrElse(then, () -> {
            log.atInfo().addKeyValue("connId", connection.id).log("table command rejected: UNKNOWN_TABLE");
            send(connection, new Rejected(cmdId, UNKNOWN_TABLE));
        });
    }

    /** Silent for {@code DISCONNECT_MS}: the lobby learns it first, then the server closes the connection. */
    private void silent(Connection connection) {
        log.atInfo().addKeyValue("connId", connection.id).log("ws connection silent");
        connectionLost(connection);
        try {
            connection.session.close(CloseStatus.SERVER_ERROR); // 1011
        } catch (IOException e) {
            log.atWarn().addKeyValue("connId", connection.id).addKeyValue("exceptionClass", e.getClass().getName())
                    .log("ws close failed");
        }
    }

    /** Reports a welcomed connection to the lobby as lost, at most once whatever the path (close or silence). */
    private void connectionLost(Connection connection) {
        String token = connection.closed();
        if (token != null) {
            lobby.tell(new LobbyMessage.ConnectionLost(token, connection.id));
        }
    }

    private void reject(Connection connection, String reason) {
        log.atWarn().addKeyValue("connId", connection.id).addKeyValue("reason", reason)
                .log("message rejected: BAD_MESSAGE");
        send(connection, new Rejected(null, BAD_MESSAGE));
    }

    private void send(Connection connection, Message message) {
        if (!connection.session.isOpen()) {
            return;
        }
        try {
            connection.session.sendMessage(new TextMessage(mapper.writeValueAsString(message)));
        } catch (IOException | RuntimeException e) {
            log.atWarn().addKeyValue("connId", connection.id).addKeyValue("exceptionClass", e.getClass().getName())
                    .log("ws send failed");
        }
    }

    /** {@link HelloReply} of one connection: called on the lobby's thread, sends through the decorator. */
    private final class Reply implements HelloReply {

        private final Connection connection;

        Reply(Connection connection) {
            this.connection = connection;
        }

        @Override
        public void welcome(String sessionToken, String tableId) {
            if (connection.welcomed(sessionToken)) {
                send(connection, new Welcome(sessionToken, tableId));
                log.atInfo().addKeyValue("connId", connection.id).log("hello accepted");
            } else {
                // Closed while the hello was in flight: the lobby must still learn that this connection is gone.
                lobby.tell(new LobbyMessage.ConnectionLost(sessionToken, connection.id));
            }
        }

        @Override
        public void rejected(String code) {
            connection.helloRejected();
            log.atInfo().addKeyValue("connId", connection.id).addKeyValue("code", code).log("hello rejected");
            send(connection, new Rejected(null, code));
        }
    }

    /** {@link CreateTableReply} of one connection: called on the lobby's thread. */
    private final class CreateReply implements CreateTableReply {

        private final Connection connection;

        CreateReply(Connection connection) {
            this.connection = connection;
        }

        @Override
        public void created(String cmdId, String tableId) {
            send(connection, new TableCreated(cmdId, tableId));
        }

        @Override
        public void rejected(String cmdId, String code) {
            send(connection, new Rejected(cmdId, code));
        }

        @Override
        public void alreadySeated(String cmdId, String tableId) {
            send(connection, new Rejected(cmdId, ALREADY_SEATED, tableId));
        }
    }

    /** {@link TableViewSink} of one connection: called on a table's or the lobby's thread. */
    private final class Sink implements TableViewSink {

        private final Connection connection;

        Sink(Connection connection) {
            this.connection = connection;
        }

        @Override
        public void view(TableView view) {
            send(connection, TableViews.toMessage(view));
        }

        @Override
        public void rejected(String cmdId, String code) {
            send(connection, new Rejected(cmdId, code));
        }

        @Override
        public void alreadySeated(String cmdId, String tableId) {
            send(connection, new Rejected(cmdId, ALREADY_SEATED, tableId));
        }

        @Override
        public void watchRefused(String tableId, String cmdId, String code) {
            connection.forget(tableId); // the table does not keep this watch: the next one is told again
            send(connection, new Rejected(cmdId, code));
        }

        @Override
        public void exit(String tableId, String reason) {
            connection.forget(tableId);
            send(connection, new TableExit(tableId, ExitReason.valueOf(reason)));
        }
    }

    /**
     * Per-connection state: hello, and the one table it watches. Touched by the handler, the lobby, the tables and the
     * presence threads, hence synchronized.
     */
    private static final class Connection {

        private enum State { AWAITING_HELLO, HELLO_PENDING, WELCOMED }

        final String id;
        final WebSocketSession session;
        private State state = State.AWAITING_HELLO;
        private String token;
        private boolean gone;
        private TableActor watched;
        /** The seats of the hello's {@code watchSeats}; empty for every seat. */
        private Set<Seat> watchSeats = Set.of();
        Sink sink;

        Connection(String id, WebSocketSession session) {
            this.id = id;
            this.session = session;
        }

        synchronized boolean beginHello() {
            if (state != State.AWAITING_HELLO) {
                return false;
            }
            state = State.HELLO_PENDING;
            return true;
        }

        synchronized void watchSeats(List<Seat> seats) {
            watchSeats = seats.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(seats));
        }

        /** The seats of the hello's {@code watchSeats}, handed to the table in each watch; empty for every seat. */
        synchronized Set<Seat> watchSeats() {
            return watchSeats;
        }

        synchronized boolean isWelcomed() {
            return state == State.WELCOMED;
        }

        synchronized String token() {
            return token;
        }

        /** {@link #watch}, unless {@code table} is already the watched one (which would send a needless view). */
        synchronized void watchIfNotWatching(TableActor table, TableMessage.Watch watch) {
            if (watched != table) {
                watch(table, watch);
            }
        }

        /**
         * Watches {@code table} instead of any other one. Told under the lock, so an {@code Unwatch} from
         * {@link #closed()} can never overtake this {@code Watch}.
         */
        synchronized void watch(TableActor table, TableMessage.Watch watch) {
            if (gone) {
                return;
            }
            if (watched != null && watched != table) {
                watched.tell(new TableMessage.Unwatch(id));
            }
            watched = table;
            table.tell(watch);
        }

        /**
         * The table {@code tableId} let this connection go, or refused its watch: it watches nothing any more, if that
         * was its table. Matched by id, so a late answer of a table it no longer watches leaves the current one.
         */
        synchronized void forget(String tableId) {
            if (watched != null && watched.tableId().equals(tableId)) {
                watched = null;
            }
        }

        /** Returns {@code false} if the connection is already gone, so the welcome must not be sent. */
        synchronized boolean welcomed(String sessionToken) {
            state = State.WELCOMED;
            token = sessionToken;
            return !gone;
        }

        synchronized void helloRejected() {
            if (state == State.HELLO_PENDING) {
                state = State.AWAITING_HELLO;
            }
        }

        /** Marks the connection gone. Returns the token owed to the lobby as ConnectionLost, at most once. */
        synchronized String closed() {
            if (gone) {
                return null;
            }
            gone = true;
            if (watched != null) {
                watched.tell(new TableMessage.Unwatch(id));
                watched = null;
            }
            return token;
        }
    }
}
