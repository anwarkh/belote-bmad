package belote.app.table;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import belote.domain.Action.AutoPlay;
import belote.domain.Seat;

class SeatStateTest {

    private static final SeatState SEATED = SeatState.bound("token-1", "Camille");

    @Test
    void aNewSeatCountsNoAbsenceAndPretKeepsTheCount() {
        assertThat(SeatState.EMPTY.absences()).isZero();
        assertThat(SEATED.absences()).isZero();
        SeatState twice = SEATED.afterAutoPlay(AutoPlay.Reason.TIMEOUT).afterAutoPlay(AutoPlay.Reason.TIMEOUT);
        assertThat(twice.asReady().absences()).isEqualTo(2);
    }

    @Test
    void aTimeoutCountsOneAndTheThirdMakesTheSeatAbsent() {
        SeatState once = SEATED.afterAutoPlay(AutoPlay.Reason.TIMEOUT);
        SeatState twice = once.afterAutoPlay(AutoPlay.Reason.TIMEOUT);
        SeatState thrice = twice.afterAutoPlay(AutoPlay.Reason.TIMEOUT);

        assertThat(List.of(once, twice, thrice)).extracting(SeatState::absences).containsExactly(1, 2, 3);
        assertThat(twice.isAbsent()).isFalse();
        assertThat(thrice.isAbsent()).isTrue();
        assertThat(thrice.afterAutoPlay(AutoPlay.Reason.TIMEOUT).isAbsent()).isTrue();
    }

    @Test
    void aForcedMoveChangesNothingAndAMoveOfThePlayerResetsTheCount() {
        SeatState twice = SEATED.afterAutoPlay(AutoPlay.Reason.TIMEOUT).afterAutoPlay(AutoPlay.Reason.TIMEOUT);

        assertThat(twice.afterAutoPlay(AutoPlay.Reason.FORCED)).isEqualTo(twice);
        assertThat(twice.afterAutoPlay(AutoPlay.Reason.FORCED).afterOwnMove().absences()).isZero();
        assertThat(SEATED.afterOwnMove()).isEqualTo(SEATED);
    }

    @Test
    void aNegativeCountIsRefused() {
        assertThatThrownBy(() -> new SeatState("token-1", "Camille", false, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aTableIsAllAbsentOnlyWhenItsFourSeatsAre() {
        SeatState absent = SEATED.afterAutoPlay(AutoPlay.Reason.TIMEOUT).afterAutoPlay(AutoPlay.Reason.TIMEOUT)
                .afterAutoPlay(AutoPlay.Reason.TIMEOUT);
        TableState threeAbsent = TableState.INITIAL.withSeat(Seat.N, absent).withSeat(Seat.E, absent)
                .withSeat(Seat.S, absent).withSeat(Seat.W, SEATED);

        assertThat(TableState.INITIAL.allAbsent()).isFalse();
        assertThat(threeAbsent.allAbsent()).isFalse();
        assertThat(TableState.INITIAL.withSeat(Seat.N, absent).allAbsent()).as("empty seats").isFalse();
        assertThat(threeAbsent.withSeat(Seat.W, absent).allAbsent()).isTrue();
    }
}
