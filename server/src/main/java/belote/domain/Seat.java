package belote.domain;

/** The four seats. Turn order is N, W, S, E, counter-clockwise (FR-2). Facing seats are partners. */
public enum Seat {
    N, E, S, W;

    /** The seat that speaks, plays and deals after this one: N to W to S to E to N. */
    public Seat next() {
        return switch (this) {
            case N -> W;
            case W -> S;
            case S -> E;
            case E -> N;
        };
    }

    public Seat partner() {
        return switch (this) {
            case N -> S;
            case S -> N;
            case E -> W;
            case W -> E;
        };
    }

    public Team team() {
        return this == N || this == S ? Team.NS : Team.EW;
    }
}
