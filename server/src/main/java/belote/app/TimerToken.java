package belote.app;

import java.util.Objects;

/**
 * Identifies an armed timer (AD-5): the owning actor's state {@code version} at arming time, and the timer's
 * {@code type}. When the timer fires, the actor ignores it unless {@link #isCurrent(long)} holds for its current
 * version.
 */
public record TimerToken<T>(long version, T type) {

    public TimerToken {
        Objects.requireNonNull(type, "type");
    }

    public boolean isCurrent(long currentVersion) {
        return version == currentVersion;
    }
}
