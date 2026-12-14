package belote.app.lobby;

/**
 * Reply port of a {@link LobbyMessage.CreateTable} (AD-1: a reply is a message). The WebSocket adapter implements it
 * by sending on the connection that asked. Called from the lobby's thread: it must never block.
 */
public interface CreateTableReply {

    /** The table exists and is already in the published directory. */
    void created(String cmdId, String tableId);

    /** The command is refused with a protocol {@code code}; nothing changed. */
    void rejected(String cmdId, String code);

    /** Refused {@code ALREADY_SEATED}: the session already holds {@code tableId}. Nothing changed. */
    void alreadySeated(String cmdId, String tableId);
}
