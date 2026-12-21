package su.plo.matter;

public final class Tylo64 {
    private long a, b, w;
    private final long k;

    public Tylo64(long seed) {
        a = b = w = seed;
        this.k = 1;
        for (int i = 0; i < 12; i++) {
            nextLong();
        }
    }

    public Tylo64(long a, long b, long w, long k) {
        this.a = a;
        this.b = b;
        this.w = w;
        this.k = Math.max(1, k);
    }

    public long nextLong() {
        long t = b;
        w += k;
        long out = a ^ w;
        a = (t + (t << 3)) ^ (t >>> 11);
        b = Long.rotateLeft(t, 24) + out;
        return out;
    }

    public int nextInt() {
        return (int) nextLong();
    }
}
