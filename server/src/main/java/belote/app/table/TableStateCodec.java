package belote.app.table;

/**
 * Port: the encoding of a whole {@link TableState} into the opaque payload of a snapshot (AD-3). The payload holds
 * hidden information, session tokens and pseudos (AD-7, NFR-11): it is stored, never logged.
 *
 * <p>{@link #decode} is the exact inverse of {@link #encode}: {@code decode(encode(s))} equals {@code s} for every
 * state of the same {@link #schemaVersion}. Epic 4 reads the snapshots back with it.
 */
public interface TableStateCodec {

    /** The schema version every payload {@link #encode} writes is tagged with. */
    int schemaVersion();

    String encode(TableState state);

    /** Throws {@link IllegalArgumentException} when {@code payload} is not a state of {@link #schemaVersion}. */
    TableState decode(String payload);
}
