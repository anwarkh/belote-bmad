package belote.domain;

/**
 * Phase of the game. {@code DEAL_OVER} follows the eighth trick of a deal that did not end the game: nobody acts
 * until {@link Engine#nextDeal} deals the next one. {@code GAME_OVER} follows the deal that ended it (FR-16); it is
 * terminal and every action is refused with {@link RejectCode#GAME_OVER}.
 */
public enum Phase {
    BIDDING, PLAYING, DEAL_OVER, GAME_OVER
}
