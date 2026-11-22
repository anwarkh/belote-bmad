package belote.app.store;

import java.util.Map;

/** Port for the counter of tables (AD-10). Each increment is also logged as a {@code counter} event. */
public interface CounterStore {

    /** Applies one increment on its own, in its own transaction (the lobby's {@code created}). */
    void increment(CounterIncrement increment);

    /** Every counter that has been incremented at least once, keyed by {@code (event, kind)}. */
    Map<CounterIncrement, Long> totals();
}
