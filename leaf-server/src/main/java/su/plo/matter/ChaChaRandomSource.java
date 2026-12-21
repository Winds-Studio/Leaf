package su.plo.matter;

import com.google.common.annotations.VisibleForTesting;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.BitRandomSource;
import net.minecraft.world.level.levelgen.MarsagliaPolarGaussian;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class ChaChaRandomSource implements BitRandomSource {
    private static final int CONSTANT_0 = 0x61707865;
    private static final int CONSTANT_1 = 0x3320646E;
    private static final int CONSTANT_2 = 0x79622D32;
    private static final int CONSTANT_3 = 0x6B206574;

    /// half
    private final int rounds;
    private int key0;
    private int key1;
    private int key2;
    private int key3;
    private int key4;
    private int key5;
    private int key6;
    private int key7;
    private int n0;
    private int n1;
    private int n2;
    private int n3;
    private final int[] generated = new int[16];
    private int pos = 16;

    private final MarsagliaPolarGaussian gaussianSource = new MarsagliaPolarGaussian(this);

    public ChaChaRandomSource(long seed) {
        Tylo64 rng = new Tylo64(seed);
        this(6, rng.nextInt(), rng.nextInt(), rng.nextInt(), rng.nextInt(), rng.nextInt(), rng.nextInt(), rng.nextInt(), rng.nextInt());
    }

    public ChaChaRandomSource(final int rounds, final int key0, final int key1, final int key2, final int key3, final int key4, final int key5, final int key6, final int key7) {
        this.rounds = rounds;
        this.key0 = key0;
        this.key1 = key1;
        this.key2 = key2;
        this.key3 = key3;
        this.key4 = key4;
        this.key5 = key5;
        this.key6 = key6;
        this.key7 = key7;
    }

    private void generate() {
        int x0 = CONSTANT_0;
        int x1 = CONSTANT_1;
        int x2 = CONSTANT_2;
        int x3 = CONSTANT_3;
        int x4 = this.key0;
        int x5 = this.key1;
        int x6 = this.key2;
        int x7 = this.key3;
        int x8 = this.key4;
        int x9 = this.key5;
        int x10 = this.key6;
        int x11 = this.key7;
        int x12 = n0;
        int x13 = n1;
        int x14 = n2;
        int x15 = n3;
        generated[0] = x0;
        generated[1] = x1;
        generated[2] = x2;
        generated[3] = x3;
        generated[4] = x4;
        generated[5] = x5;
        generated[6] = x6;
        generated[7] = x7;
        generated[8] = x8;
        generated[9] = x9;
        generated[10] = x10;
        generated[11] = x11;
        generated[12] = x12;
        generated[13] = x13;
        generated[14] = x14;
        generated[15] = x15;

        for (int round = 0; round < this.rounds; round++) {
            x0 += x4;
            x12 = Integer.rotateLeft(x12 ^ x0, 16);
            x8 += x12;
            x4 = Integer.rotateLeft(x4 ^ x8, 12);
            x0 += x4;
            x12 = Integer.rotateLeft(x12 ^ x0, 8);
            x8 += x12;
            x4 = Integer.rotateLeft(x4 ^ x8, 7);

            x1 += x5;
            x13 = Integer.rotateLeft(x13 ^ x1, 16);
            x9 += x13;
            x5 = Integer.rotateLeft(x5 ^ x9, 12);
            x1 += x5;
            x13 = Integer.rotateLeft(x13 ^ x1, 8);
            x9 += x13;
            x5 = Integer.rotateLeft(x5 ^ x9, 7);

            x2 += x6;
            x14 = Integer.rotateLeft(x14 ^ x2, 16);
            x10 += x14;
            x6 = Integer.rotateLeft(x6 ^ x10, 12);
            x2 += x6;
            x14 = Integer.rotateLeft(x14 ^ x2, 8);
            x10 += x14;
            x6 = Integer.rotateLeft(x6 ^ x10, 7);

            x3 += x7;
            x15 = Integer.rotateLeft(x15 ^ x3, 16);
            x11 += x15;
            x7 = Integer.rotateLeft(x7 ^ x11, 12);
            x3 += x7;
            x15 = Integer.rotateLeft(x15 ^ x3, 8);
            x11 += x15;
            x7 = Integer.rotateLeft(x7 ^ x11, 7);

            x0 += x5;
            x15 = Integer.rotateLeft(x15 ^ x0, 16);
            x10 += x15;
            x5 = Integer.rotateLeft(x5 ^ x10, 12);
            x0 += x5;
            x15 = Integer.rotateLeft(x15 ^ x0, 8);
            x10 += x15;
            x5 = Integer.rotateLeft(x5 ^ x10, 7);

            x1 += x6;
            x12 = Integer.rotateLeft(x12 ^ x1, 16);
            x11 += x12;
            x6 = Integer.rotateLeft(x6 ^ x11, 12);
            x1 += x6;
            x12 = Integer.rotateLeft(x12 ^ x1, 8);
            x11 += x12;
            x6 = Integer.rotateLeft(x6 ^ x11, 7);

            x2 += x7;
            x13 = Integer.rotateLeft(x13 ^ x2, 16);
            x8 += x13;
            x7 = Integer.rotateLeft(x7 ^ x8, 12);
            x2 += x7;
            x13 = Integer.rotateLeft(x13 ^ x2, 8);
            x8 += x13;
            x7 = Integer.rotateLeft(x7 ^ x8, 7);

            x3 += x4;
            x14 = Integer.rotateLeft(x14 ^ x3, 16);
            x9 += x14;
            x4 = Integer.rotateLeft(x4 ^ x9, 12);
            x3 += x4;
            x14 = Integer.rotateLeft(x14 ^ x3, 8);
            x9 += x14;
            x4 = Integer.rotateLeft(x4 ^ x9, 7);
        }

        generated[0] += x0;
        generated[1] += x1;
        generated[2] += x2;
        generated[3] += x3;
        generated[4] += x4;
        generated[5] += x5;
        generated[6] += x6;
        generated[7] += x7;
        generated[8] += x8;
        generated[9] += x9;
        generated[10] += x10;
        generated[11] += x11;
        generated[12] += x12;
        generated[13] += x13;
        generated[14] += x14;
        generated[15] += x15;

        ++n0;
        pos = 0;
    }

    public void setNonce0(final int n0) {
        this.n0 = n0;
    }

    public void setNonce1(final int n1) {
        this.n1 = n1;
    }

    public void setNonce2(final int n2) {
        this.n2 = n2;
    }

    public void setNonce3(final int n3) {
        this.n3 = n3;
    }

    @Override
    public RandomSource fork() {
        return new ChaChaRandomSource(rounds, nextInt(), nextInt(), nextInt(), nextInt(), nextInt(), nextInt(), nextInt(), nextInt());
    }

    @Override
    public PositionalRandomFactory forkPositional() {
        return new ChaChaRandomSourcePositionalRandomFactory(nextLong());
    }

    @Override
    public void setSeed(final long seed) {
        Tylo64 rng = new Tylo64(seed);
        this.key0 = rng.nextInt();
        this.key1 = rng.nextInt();
        this.key2 = rng.nextInt();
        this.key3 = rng.nextInt();
        this.key4 = rng.nextInt();
        this.key5 = rng.nextInt();
        this.key6 = rng.nextInt();
        this.key7 = rng.nextInt();
    }

    @Override
    public int next(final int bits) {
        if (pos == 16) {
            generate();
        }
        return generated[pos++] >>> (32 - bits);
    }

    @Override
    public int nextInt() {
        if (pos == 16) {
            generate();
        }
        return generated[pos++];
    }

    @Override
    public long nextLong() {
        return (long) this.nextInt() << Integer.SIZE | Integer.toUnsignedLong(this.nextInt());
    }

    @Override
    public double nextGaussian() {
        return this.gaussianSource.nextGaussian();
    }

    @Override
    public void consumeCount(final int count) {
        if (count <= 0) {
            return;
        }
        int target = pos + count;
        if (Integer.compareUnsigned(target, 16) <= 0) {
            pos = target;
            return;
        }
        int past = target - 16;
        n0 += past >>> 4;
        int offset = past & 15;
        generate();
        pos = offset;
    }

    private record ChaChaRandomSourcePositionalRandomFactory(long seed) implements PositionalRandomFactory {
        @Override
        public RandomSource at(int x, int y, int z) {
            return new ChaChaRandomSource(Mth.getSeed(x, y, z) ^ this.seed);
        }

        @Override
        public RandomSource fromHashOf(String seed) {
            int i = seed.hashCode();
            return new ChaChaRandomSource((long) i ^ this.seed);
        }

        @Override
        public RandomSource fromSeed(long seed) {
            return new ChaChaRandomSource(seed);
        }

        @VisibleForTesting
        @Override
        public void parityConfigString(StringBuilder info) {
            info.append("ChaChaRandomSourcePositionalRandomFactory{").append(this.seed).append("}");
        }
    }
}
