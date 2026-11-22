package belote.app.store;

import java.util.Locale;
import java.util.Objects;

/** One +1 on the counter of tables (AD-10), keyed by what happened and whether the table is real or test. */
public record CounterIncrement(Event event, Kind kind) {

    public enum Event {
        CREATED, STARTED, FINISHED;

        /** The stored and logged name: {@code created}, {@code started}, {@code finished}. */
        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Kind {
        REAL, TEST;

        /** The stored and logged name: {@code real}, {@code test}. */
        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public CounterIncrement {
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(kind, "kind");
    }

    public static CounterIncrement of(Event event, Kind kind) {
        return new CounterIncrement(event, kind);
    }
}
