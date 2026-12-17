import java.util.Arrays;

public class TranspositionTable {
    public static final int BOUND_NONE = 0;
    public static final int BOUND_EXACT = 1;
    public static final int BOUND_LOWER = 2;
    public static final int BOUND_UPPER = 3;

    private long[] keys;
    private long[] data;
    private int mask;
    private int size;
    private int generation = 1;

    public TranspositionTable(int sizeMb) {
        resize(sizeMb);
    }

    public void resize(int sizeMb) {
        long clampedMb = Math.max(1L, Math.min(2048L, sizeMb));
        long bytes = clampedMb * 1024L * 1024L;
        // 16 bytes per entry: 8 (key^data) + 8 (packed data)
        long maxEntries = bytes / 16L;
        int pow2 = 1;
        while ((long) (pow2 << 1) <= maxEntries && (pow2 << 1) > 0) {
            pow2 <<= 1;
        }
        size = pow2;
        mask = size - 1;
        keys = new long[size];
        data = new long[size];
    }

    public void clear() {
        Arrays.fill(keys, 0L);
        Arrays.fill(data, 0L);
        generation = 1;
    }

    public void newSearch() {
        generation = (generation + 1) & 0x1F;
        if (generation == 0) {
            generation = 1;
        }
    }

    // Packed layout in 64-bit data:
    // bits  0..31: move (32)
    // bits 32..47: score + 32768 (16)
    // bits 48..55: depth (8)
    // bits 56..57: bound (2)
    // bit  58:     ttPv (1)
    // bits 59..63: generation (5)
    public long probe(long key) {
        int idx = (int) (key & mask);
        long d = data[idx];
        long k = keys[idx];
        if ((k ^ d) == key && unpackBound(d) != BOUND_NONE) {
            return d;
        }
        return 0L;
    }

    public void store(long key, int move, int score, int depth, int bound, int ply) {
        store(key, move, score, depth, bound, ply, false);
    }

    public void store(long key, int move, int score, int depth, int bound, int ply, boolean ttPv) {
        int idx = (int) (key & mask);
        long existingData = data[idx];
        long existingKey = keys[idx] ^ existingData;
        boolean sameKey = (existingKey == key && unpackBound(existingData) != BOUND_NONE);

        if (!sameKey && unpackBound(existingData) != BOUND_NONE) {
            int existingDepth = unpackDepth(existingData);
            int existingGen = unpackGen(existingData);
            if (existingGen == generation && existingDepth > depth && bound != BOUND_EXACT) {
                return;
            }
        }

        int storedMove = (move != Move.NONE) ? move : (sameKey ? unpackMove(existingData) : Move.NONE);
        boolean pvFlag = ttPv || (sameKey && unpackPv(existingData));
        int ttScore = scoreToTT(score, ply);
        long packed = (storedMove & 0xFFFFFFFFL)
                | (((long) (ttScore + 32768) & 0xFFFFL) << 32)
                | (((long) Math.min(255, Math.max(0, depth)) & 0xFFL) << 48)
                | (((long) bound & 0x3L) << 56)
                | (pvFlag ? (1L << 58) : 0L)
                | (((long) generation & 0x1FL) << 59);

        // Lockless XOR verification: reader checks (keys[idx] ^ data[idx]) == key
        data[idx] = packed;
        keys[idx] = key ^ packed;
    }

    public static int unpackMove(long d) {
        return (int) d;
    }

    public static int unpackScore(long d, int ply) {
        int raw = ((int) (d >>> 32) & 0xFFFF) - 32768;
        return scoreFromTT(raw, ply);
    }

    public static int unpackDepth(long d) {
        return (int) (d >>> 48) & 0xFF;
    }

    public static int unpackBound(long d) {
        return (int) (d >>> 56) & 0x3;
    }

    public static boolean unpackPv(long d) {
        return ((d >>> 58) & 1L) != 0L;
    }

    private static int unpackGen(long d) {
        return (int) (d >>> 59) & 0x1F;
    }

    public int hashfullPermill() {
        int sample = Math.min(1000, size);
        int used = 0;
        for (int i = 0; i < sample; i++) {
            long d = data[i];
            if (unpackBound(d) != BOUND_NONE && unpackGen(d) == generation) {
                used++;
            }
        }
        return (used * 1000) / sample;
    }

    private static int scoreToTT(int score, int ply) {
        if (score >= Search.MATE_THRESHOLD) {
            return score + ply;
        }
        if (score <= -Search.MATE_THRESHOLD) {
            return score - ply;
        }
        return score;
    }

    private static int scoreFromTT(int score, int ply) {
        if (score >= Search.MATE_THRESHOLD) {
            return score - ply;
        }
        if (score <= -Search.MATE_THRESHOLD) {
            return score + ply;
        }
        return score;
    }
}
