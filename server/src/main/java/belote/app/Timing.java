package belote.app;

/** Pacing constants, in milliseconds (architecture convention "Constantes de rythme"). */
public final class Timing {

    public static final long TURN_MS = 15_000;
    public static final long RECONNECT_PAUSE_MS = 20_000;
    public static final long INVITE_TTL_MS = 30_000;
    public static final long REMATCH_TTL_MS = 30_000;
    public static final long RESTORE_GRACE_MS = 30_000;
    public static final long SESSION_TTL_MS = 60_000;
    public static final long TRICK_DISPLAY_MS = 1_500;
    public static final long DEAL_SCORE_DISPLAY_MS = 5_000;
    public static final long HEARTBEAT_MS = 1_000;
    public static final long DISCONNECT_MS = 4_000;

    private Timing() {
    }
}
