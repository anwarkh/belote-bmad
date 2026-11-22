package belote.app;

/** Handle on a message scheduled by a {@link Scheduler}. */
@FunctionalInterface
public interface ScheduledTimer {

    /** Prevents the message from being told if it has not been yet. Does nothing otherwise. */
    void cancel();
}
