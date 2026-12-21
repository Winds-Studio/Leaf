package su.plo.matter;

import java.util.Objects;

public final class ChaCha12 {
    public static final int KEY_BYTES = 32;

    @FunctionalInterface
    interface Seed128Factory<R> {
        R create(long seedLo, long seedHi);
    }

    private ChaCha12() {
    }

    public static PreparedKey prepare(final byte[] key) {
        return new PreparedKey(key);
    }

    public static final class PreparedKey {
        private final int key0;
        private final int key1;
        private final int key2;
        private final int key3;
        private final int key4;
        private final int key5;
        private final int key6;
        private final int key7;

        private PreparedKey(final byte[] key) {
            Objects.requireNonNull(key, "key");
            if (key.length != KEY_BYTES) {
                throw new IllegalArgumentException("ChaCha key must be exactly " + KEY_BYTES + " bytes");
            }

            this.key0 = readIntLittleEndian(key, 0);
            this.key1 = readIntLittleEndian(key, 4);
            this.key2 = readIntLittleEndian(key, 8);
            this.key3 = readIntLittleEndian(key, 12);
            this.key4 = readIntLittleEndian(key, 16);
            this.key5 = readIntLittleEndian(key, 20);
            this.key6 = readIntLittleEndian(key, 24);
            this.key7 = readIntLittleEndian(key, 28);
        }

        <R> R derive(final int nonce0, final int nonce1, final int nonce2, final Seed128Factory<R> factory) {
            Objects.requireNonNull(factory, "factory");
            ChaChaRandomSource chacha = new ChaChaRandomSource(6, key0, key1, key2, key3, key4, key5, key6, key7);
            chacha.setNonce1(nonce0);
            chacha.setNonce2(nonce1);
            chacha.setNonce3(nonce2);
            while (true) {
                long lo = chacha.nextLong();
                long hi = chacha.nextLong();
                if ((lo | hi) != 0L) {
                    return factory.create(lo, hi);
                }
            }
        }
    }

    private static int readIntLittleEndian(final byte[] input, final int offset) {
        return (input[offset] & 0xFF)
            | (input[offset + 1] & 0xFF) << 8
            | (input[offset + 2] & 0xFF) << 16
            | (input[offset + 3] & 0xFF) << 24;
    }
}
