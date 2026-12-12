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
     * This connection is no longer at table {@code tableId} and no longer follows it: {@code reason} is
     * {@code LEFT} (its session left the table) or {@code CLOSED} (the table closed).
     */
    void exit(String tableId, String reason);
}
