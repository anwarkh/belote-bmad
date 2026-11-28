package belote.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** AD-12: each draw is a pure function of (seed, counter). */
class RngTest {

    @Test
    void sameSeedAndCounterGiveTheSameSequence() {
        assertThat(draws(Rng.of(42, 0), 10)).isEqualTo(draws(Rng.of(42, 0), 10));
        assertThat(draws(Rng.of(42, 0), 10)).isNotEqualTo(draws(Rng.of(43, 0), 10));
    }

    @Test
    void eachDrawAdvancesTheCounterByOne() {
        Rng rng = Rng.of(7, 3);
        rng.nextLong();
        rng.nextInt(10);
        assertThat(rng.counter()).isEqualTo(5);
        assertThat(rng.seed()).isEqualTo(7);
    }

    @Test
    void resumingFromASnapshotContinuesTheSequence() {
        List<Long> straight = draws(Rng.of(99, 0), 8);
        Rng first = Rng.of(99, 0);
        List<Long> resumed = new ArrayList<>(draws(first, 3));
        resumed.addAll(draws(Rng.of(99, first.counter()), 5));
        assertThat(resumed).isEqualTo(straight);
    }

    @Test
    void nextIntStaysInBoundsAndCoversIt() {
        Rng rng = Rng.of(1, 0);
        boolean[] seen = new boolean[4];
        for (int i = 0; i < 1000; i++) {
            int value = rng.nextInt(4);
            assertThat(value).isBetween(0, 3);
            seen[value] = true;
        }
        assertThat(seen).containsOnly(true);
    }

    @Test
    void invalidArgumentsAreRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> Rng.of(1, -1));
        assertThatIllegalArgumentException().isThrownBy(() -> Rng.of(1, 0).nextInt(0));
    }

    private static List<Long> draws(Rng rng, int count) {
        List<Long> values = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            values.add(rng.nextLong());
        }
        return values;
    }
}
