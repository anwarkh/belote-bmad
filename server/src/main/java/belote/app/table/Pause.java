package belote.app.table;

import belote.app.Timing;

/**
 * A display pause the table holds after the eighth trick (AD-5): no seat acts and no turn chrono runs while it is
 * on. {@link #TRICK} shows the eighth trick, then {@link #DEAL_SCORE} the deal score, before the next deal.
 */
public enum Pause {
    /** The eighth trick stays on the table, {@link Timing#TRICK_DISPLAY_MS}. */
    TRICK(Timing.TRICK_DISPLAY_MS),
    /** The deal score is shown, {@link Timing#DEAL_SCORE_DISPLAY_MS}. */
    DEAL_SCORE(Timing.DEAL_SCORE_DISPLAY_MS);

    private final long durationMs;

    Pause(long durationMs) {
        this.durationMs = durationMs;
    }

    public long durationMs() {
        return durationMs;
    }
}
