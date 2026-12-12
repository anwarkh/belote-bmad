package belote.domain;

/**
 * Why {@link Engine#decide} refused an action. When several apply, the first in this order wins: game over, not
 * your turn, not forced, wrong phase, then the illegal bid, card or declaration.
 */
public enum RejectCode {
    NOT_YOUR_TURN, ILLEGAL_BID, ILLEGAL_CARD,
    /**
     * A {@link Action.PlayCard} with a declaration, in {@code PLAYING}, from a seat to act, whose card is legal
     * without declaration but whose declaration is not offered with it (FR-11). An illegal card stays
     * {@link #ILLEGAL_CARD}, declaration or not.
     */
    ILLEGAL_DECLARATION,
    WRONG_PHASE, GAME_OVER,
    /**
     * An {@link Action.AutoPlay} with reason {@code FORCED} for a seat that {@link Engine#forcedSeat} does not name:
     * a table bug, never a player error, since clients never send {@code AutoPlay}.
     */
    NOT_FORCED
}
