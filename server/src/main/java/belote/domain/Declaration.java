package belote.domain;

/**
 * What a seat declares with a {@link Action.PlayCard} (FR-11): nothing, « belote » on the first card of the trump
 * king-queen pair, or « rebelote » on the second one.
 */
public enum Declaration {
    NONE, BELOTE, REBELOTE
}
