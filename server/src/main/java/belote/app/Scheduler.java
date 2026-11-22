package belote.app;

/**
 * Shared timer service (AD-1, AD-5). Its only operation is "tell this message to this actor after this delay":
 * it never runs actor code itself.
 */
public interface Scheduler {

    /**
     * Tells {@code message} to {@code target} once {@code delayMs} milliseconds have elapsed. After the scheduler
     * is closed, nothing is told: the call logs a warning (target actor name only) and returns a no-op timer.
     *
     * @throws IllegalArgumentException if {@code delayMs} is negative
     */
    <M> ScheduledTimer schedule(Actor<M> target, M message, long delayMs);
}
