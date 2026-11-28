package belote.domain;

/**
 * Why {@link Engine#decide} refused an action. When several apply, the first in this order wins: game over, not
 * your turn, wrong phase, then the illegal bid or card.
 */
public enum RejectCode {
    NOT_YOUR_TURN, ILLEGAL_BID, ILLEGAL_CARD, WRONG_PHASE, GAME_OVER
}
