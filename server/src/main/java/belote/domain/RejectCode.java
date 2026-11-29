package belote.domain;

/**
 * Why {@link Engine#decide} refused an action. When several apply, the first in this order wins: game over, not
 * your turn, not forced, wrong phase, then the illegal bid or card.
 */
public enum RejectCode {
    NOT_YOUR_TURN, ILLEGAL_BID, ILLEGAL_CARD, WRONG_PHASE, GAME_OVER,
    /**
     * An {@link Action.AutoPlay} with reason {@code FORCED} for a seat that {@link Engine#forcedSeat} does not name:
     * a table bug, never a player error, since clients never send {@code AutoPlay}.
     */
    NOT_FORCED
}
