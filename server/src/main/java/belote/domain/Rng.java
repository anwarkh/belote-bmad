package belote.domain;

/**
 * Reproducible randomness (AD-12). Each draw is SplitMix64 of {@code (seed, counter)}, then the counter moves on,
 * so {@code Rng.of(seed, counter)} resumes the same sequence after a snapshot. It is never a field of the engine:
 * the caller builds it from the state ({@code dealSeed}, {@code rngCounter}) for each {@link Engine#decide} call.
 */
public final class Rng {

    private static final long GOLDEN_GAMMA = 0x9E3779B97F4A7C15L;

    private final long seed;
    private long counter;

    private Rng(long seed, long counter) {
        this.seed = seed;
        this.counter = counter;
    }

    public static Rng of(long seed, long counter) {
        if (counter < 0) {
            throw new IllegalArgumentException("negative counter: " + counter);
        }
        return new Rng(seed, counter);
    }

    public long seed() {
        return seed;
    }

    /** The number of draws made since counter 0: the value to store next to the seed. */
    public long counter() {
        return counter;
    }

    public long nextLong() {
        long z = seed + (counter + 1) * GOLDEN_GAMMA;
        counter++;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /**
     * A value in {@code [0, bound)} from one draw. The modulo bias is below 2^-57 for the small bounds the engine
     * uses (at most 32).
     */
    public int nextInt(int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("bound must be positive: " + bound);
        }
        return (int) ((nextLong() >>> 1) % bound);
    }
}
