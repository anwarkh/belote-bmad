package belote.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** FR-2 and the seat convention: rotation N, W, S, E; facing seats are partners. */
class SeatTest {

    @Test
    void rotationIsNWSE() {
        assertThat(Seat.N.next()).isEqualTo(Seat.W);
        assertThat(Seat.W.next()).isEqualTo(Seat.S);
        assertThat(Seat.S.next()).isEqualTo(Seat.E);
        assertThat(Seat.E.next()).isEqualTo(Seat.N);
    }

    @Test
    void facingSeatsArePartnersInTheSameTeam() {
        assertThat(Seat.N.partner()).isEqualTo(Seat.S);
        assertThat(Seat.S.partner()).isEqualTo(Seat.N);
        assertThat(Seat.E.partner()).isEqualTo(Seat.W);
        assertThat(Seat.W.partner()).isEqualTo(Seat.E);
        assertThat(Seat.N.team()).isEqualTo(Team.NS);
        assertThat(Seat.S.team()).isEqualTo(Team.NS);
        assertThat(Seat.E.team()).isEqualTo(Team.EW);
        assertThat(Seat.W.team()).isEqualTo(Team.EW);
    }

    @Test
    void nextSeatIsAlwaysAnOpponent() {
        for (Seat seat : Seat.values()) {
            assertThat(seat.next().team()).isNotEqualTo(seat.team());
        }
    }
}
