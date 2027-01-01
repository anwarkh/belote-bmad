package belote.adapters.ws.protocol;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;

/**
 * Protocol messages (AD-6): JSON objects discriminated by {@code type}. Every message here has a fixture in
 * {@code protocol/fixtures/}.
 */
public final class Messages {

    private Messages() {
    }

    public enum Seat { N, E, S, W }

    /** Suit codes of the card convention: spades, hearts, diamonds, clubs. */
    public enum Suit { S, H, D, C }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
    @JsonSubTypes({
            @JsonSubTypes.Type(Hello.class),
            @JsonSubTypes.Type(Welcome.class),
            @JsonSubTypes.Type(Ping.class),
            @JsonSubTypes.Type(Rejected.class),
            @JsonSubTypes.Type(CreateTable.class),
            @JsonSubTypes.Type(TableCreated.class),
            @JsonSubTypes.Type(OpenTable.class),
            @JsonSubTypes.Type(TakeSeat.class),
            @JsonSubTypes.Type(SetReady.class),
            @JsonSubTypes.Type(PlaceBid.class),
            @JsonSubTypes.Type(Pass.class),
            @JsonSubTypes.Type(PlayCard.class),
            @JsonSubTypes.Type(DoubleBid.class),
            @JsonSubTypes.Type(RedoubleBid.class),
            @JsonSubTypes.Type(ChangeSeat.class),
            @JsonSubTypes.Type(LeaveTable.class),
            @JsonSubTypes.Type(TableView.class),
            @JsonSubTypes.Type(TableExit.class)
    })
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public sealed interface Message permits Hello, Welcome, Ping, Rejected, Command, TableCreated, TableView,
            TableExit {
    }

    /** A client command (AD-6): it carries a client-chosen {@code cmdId}, echoed by its {@code rejected}. */
    public sealed interface Command extends Message permits CreateTable, OpenTable, SeatCommand {
        String cmdId();
    }

    /** A command addressed to one seat of one table (AD-13). */
    public sealed interface SeatCommand extends Command permits TakeSeat, SetReady, PlaceBid, Pass, PlayCard, DoubleBid,
            RedoubleBid, ChangeSeat, LeaveTable {
        String tableId();

        Seat seat();
    }

    /** Client to server, first message of every connection. {@code sessionToken} is absent on a first visit. */
    @JsonTypeName("hello")
    public record Hello(String pseudo, String sessionToken, List<Seat> watchSeats) implements Message {
    }

    /**
     * Server to client answer to {@code hello}. {@code tableId} names the table the session is seated at (or reserved
     * for); it is absent when the session holds none.
     */
    @JsonTypeName("welcome")
    public record Welcome(String sessionToken, String tableId) implements Message {
    }

    /** Heartbeat, both directions (AD-9). */
    @JsonTypeName("ping")
    public record Ping() implements Message {
    }

    /**
     * Refusal. {@code cmdId} is absent when the refused message carried none. {@code tableId} is present on
     * {@code ALREADY_SEATED} only: the table the session already holds.
     */
    @JsonTypeName("rejected")
    public record Rejected(String cmdId, String code, String tableId) implements Message {

        public Rejected(String cmdId, String code) {
            this(cmdId, code, null);
        }
    }

    /**
     * Client to server: create a table. Answered by {@code tableCreated}. {@code test} creates a test table (FR-42);
     * absent, a real one.
     */
    @JsonTypeName("createTable")
    public record CreateTable(String cmdId, Boolean test) implements Command {

        /** Whether a test table is asked for. Not named as a getter, so that it is no JSON property. */
        public boolean asksForTest() {
            return Boolean.TRUE.equals(test);
        }
    }

    /** Server to client: the table asked for by {@code cmdId} exists. */
    @JsonTypeName("tableCreated")
    public record TableCreated(String cmdId, String tableId) implements Message {
    }

    /** Client to server: follow a table, by its link. Answered by a {@code tableView}. */
    @JsonTypeName("openTable")
    public record OpenTable(String cmdId, String tableId) implements Command {
    }

    /** Client to server: sit at a free seat. */
    @JsonTypeName("takeSeat")
    public record TakeSeat(String cmdId, String tableId, Seat seat) implements SeatCommand {
    }

    /** Client to server: the seat says Prêt. */
    @JsonTypeName("setReady")
    public record SetReady(String cmdId, String tableId, Seat seat) implements SeatCommand {
    }

    /** Client to server: bid {@code value} (90 to 180, or 250 for the capot) with {@code trump}. */
    @JsonTypeName("placeBid")
    public record PlaceBid(String cmdId, String tableId, Seat seat, Integer value, Suit trump) implements SeatCommand {
    }

    /** Client to server: pass during bidding. */
    @JsonTypeName("pass")
    public record Pass(String cmdId, String tableId, Seat seat) implements SeatCommand {
    }

    /**
     * Client to server: play {@code card}, a card code such as {@code JH}, declaring {@code declaration} with it
     * (belote or rebelote, FR-11); {@code declaration} absent plays the card without declaring anything.
     */
    @JsonTypeName("playCard")
    public record PlayCard(String cmdId, String tableId, Seat seat, String card,
            TableViews.DeclarationKind declaration) implements SeatCommand {
    }

    /** Client to server: double the last bid (FR-5). Named so as not to clash with {@link java.lang.Double}. */
    @JsonTypeName("double")
    public record DoubleBid(String cmdId, String tableId, Seat seat) implements SeatCommand {
    }

    /** Client to server: redouble a doubled bid, which closes bidding (FR-5, FR-6). */
    @JsonTypeName("redouble")
    public record RedoubleBid(String cmdId, String tableId, Seat seat) implements SeatCommand {
    }

    /** Client to server, before the game: move from {@code seat} to the free seat {@code to}, not ready. */
    @JsonTypeName("changeSeat")
    public record ChangeSeat(String cmdId, String tableId, Seat seat, Seat to) implements SeatCommand {
    }

    /** Client to server, before the game: leave the table, freeing {@code seat}. */
    @JsonTypeName("leaveTable")
    public record LeaveTable(String cmdId, String tableId, Seat seat) implements SeatCommand {
    }

    /** Why a connection is no longer at a table: its session left, the table closed, or it cancelled the game. */
    public enum ExitReason { LEFT, CLOSED, CANCELLED }

    /** Server to client: this connection is no longer at {@code tableId} and no longer follows it. */
    @JsonTypeName("tableExit")
    public record TableExit(String tableId, ExitReason reason) implements Message {
    }

    /**
     * Server to client: a full view of a table (AD-6). A seat's view carries {@code seat} and, once the game has
     * started, {@code game} with that seat's hand only; a watcher's view has neither. {@code test} is {@code true} on
     * a test table's views (FR-42), absent otherwise.
     */
    @JsonTypeName("tableView")
    public record TableView(String tableId, long version, Seat seat, List<TableViews.SeatInfo> seats,
            TableViews.Game game, Boolean test) implements Message {
    }

    public static String typeOf(Message message) {
        return message.getClass().getAnnotation(JsonTypeName.class).value();
    }
}
