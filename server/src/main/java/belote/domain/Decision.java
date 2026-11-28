package belote.domain;

import java.util.List;
import java.util.Objects;

/** The outcome of {@link Engine#decide}: the new state and what happened, or a refusal with the state unchanged. */
public sealed interface Decision {

    record Accepted(GameState state, List<GameEvent> events) implements Decision {
        public Accepted {
            Objects.requireNonNull(state, "state");
            events = List.copyOf(events);
        }
    }

    record Rejected(RejectCode code) implements Decision {
        public Rejected {
            Objects.requireNonNull(code, "code");
        }
    }
}
