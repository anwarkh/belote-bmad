package belote.app.lobby;

/**
 * Reply port of a {@link LobbyMessage.Hello} (AD-1: a reply is a message). The WebSocket adapter implements it by
 * sending on the connection that said {@code hello}. Called from the lobby's thread: it must never block.
 */
public interface HelloReply {

    /** The hello is accepted: the connection now belongs to the session holding {@code sessionToken}. */
    void welcome(String sessionToken);

    /** The hello is refused with a protocol {@code code} (see {@link LobbyActor#PSEUDO_TAKEN}). */
    void rejected(String code);
}
