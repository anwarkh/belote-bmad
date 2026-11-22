package belote.app;

import java.util.concurrent.atomic.AtomicLong;

/** Test clock whose time only moves when the test says so. */
public final class ManualClock implements Clock {

    private final AtomicLong now;

    public ManualClock(long startMillis) {
        now = new AtomicLong(startMillis);
    }

    public ManualClock() {
        this(0);
    }

    @Override
    public long nowMillis() {
        return now.get();
    }

    public void advance(long millis) {
        if (millis < 0) {
            throw new IllegalArgumentException("negative advance: " + millis);
        }
        now.addAndGet(millis);
    }
}
