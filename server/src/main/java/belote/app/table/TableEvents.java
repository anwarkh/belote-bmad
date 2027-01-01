package belote.app.table;

/**
 * The port a table uses to tell the lobby what only the table can decide (AD-1, AD-8): a session left its seat, or
 * the table is empty and closed. The lobby alone edits the registry and the session → table relation; it implements
 * this port by telling itself messages. Called from the table's thread: it must never block.
 */
public interface TableEvents {

    /** No one to tell: a table outside any lobby (tests). */
    TableEvents NONE = new TableEvents() {
        @Override
        public void seatTaken(String sessionToken) {
        }

        @Override
        public void seatLeft(String sessionToken) {
        }

        @Override
        public void closed() {
        }
    };

    /**
     * A seat was just bound to session {@code sessionToken}: the lobby records it at this table again if it holds no
     * table, so a release that reached it after this bind cannot make it forget a seated session (AD-8).
     */
    void seatTaken(String sessionToken);

    /** Session {@code sessionToken} left its seat before the game: the lobby releases it. */
    void seatLeft(String sessionToken);

    /**
     * The last seated player left, or nobody plays the table any more (FR-47): every watcher already got its
     * {@code exit}. The lobby removes the table from the registry and stops its actor;
     * until then the table refuses every message with {@code UNKNOWN_TABLE}.
     */
    void closed();
}
