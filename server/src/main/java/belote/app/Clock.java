package belote.app;

/** Time port (AD-5): actors read the time through it, so tests can drive it by hand. */
@FunctionalInterface
public interface Clock {

    /** Current time in milliseconds since the epoch. */
    long nowMillis();

    static Clock system() {
        return System::currentTimeMillis;
    }
}
