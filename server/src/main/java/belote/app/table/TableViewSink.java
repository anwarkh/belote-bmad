package belote.app.table;

/**
 * Reply port of one connection watching a table (AD-1: a reply is a message). The WebSocket adapter implements it
 * by sending on that connection. Called from the table's or the lobby's thread: it must never block.
 */
public interface TableViewSink {

    /** A full view of the table for this connection (AD-6). */
    void view(TableView view);

    /** A command sent through this connection is refused with a protocol {@code code}; nothing changed. */
    void rejected(String cmdId, String code);

    /**
     * A command sent through this connection is refused {@code ALREADY_SEATED}: its session already holds table
     * {@code tableId}, named in the refusal so the client can go back to it. Nothing changed.
     */
    default void alreadySeated(String cmdId, String tableId) {
        rejected(cmdId, TableActor.ALREADY_SEATED);
    }

    /**
     * A {@code Watch} of this connection is refused by table {@code tableId} ({@code TABLE_FULL}, or
     * {@code UNKNOWN_TABLE} once closed): the connection does not follow that table. Sent as a plain refusal.
     */
    default void watchRefused(String tableId, String cmdId, String code) {
        rejected(cmdId, code);
    }

    /**
     * This connection is no longer at table {@code tableId} and no longer follows it: {@code reason} is
     * {@code LEFT} (its session left the table), {@code CLOSED} (the table closed) or {@code CANCELLED} (the table
     * cancelled the game, nobody playing it any more).
     */
    void exit(String tableId, String reason);
}
