package belote.domain;

/** Phase of the current deal. {@code DEAL_OVER} follows the eighth trick; entry 2.6 decides what comes next. */
public enum Phase {
    BIDDING, PLAYING, DEAL_OVER
}
