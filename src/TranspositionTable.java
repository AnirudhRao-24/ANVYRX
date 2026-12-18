import java.util.Arrays;

public class TranspositionTable {
    public static final int BOUND_NONE = 0;
    public static final int BOUND_EXACT = 1;
    public static final int BOUND_LOWER = 2;
    public static final int BOUND_UPPER = 3;

    // Interleaved [key^data, data] in one array; 4 slots (64 bytes) fit inside one CPU cache line.
    private long[] table;
    private int mask;
    private int size;
    private int generation = 1;

    public TranspositionTable(int sizeMb) {
        resize(sizeMb);
    }

    public void resize(int sizeMb) {
        long clampedMb = Math.max(1L, Math.min(2048L, sizeMb));
        long bytes = clampedMb * 1024L * 1024L;
        long maxEntries = bytes / 16L;
        int pow2 = 4;
        while ((long) (pow2 << 1) <= maxEntries && (pow2 << 2) > 0) {
            pow2 <<= 1;
        }
        size = pow2;
        mask = size - 1;
        table = new long[size * 2];
    }

    public void clear() {
        Arrays.fill(table, 0L);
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
        int base = ((int) (key & mask) & ~3) << 1;
        for (int off = 0; off < 8; off += 2) {
            long d = table[base + off + 1];
            if ((table[base + off] ^ d) == key && unpackBound(d) != BOUND_NONE) {
                return d;
            }
        }
        return 0L;
    }

    public void store(long key, int move, int score, int depth, int bound, int ply) {
        store(key, move, score, depth, bound, ply, false);
    }

    public void store(long key, int move, int score, int depth, int bound, int ply, boolean ttPv) {
        int base = ((int) (key & mask) & ~3) << 1;
        int target = base;
        int worstVal = Integer.MAX_VALUE;
        long existingData = 0L;
        boolean sameKey = false;

        for (int off = 0; off < 8; off += 2) {
            int idx = base + off;
            long d = table[idx + 1];
            int b = unpackBound(d);
            if (b == BOUND_NONE) {
                target = idx;
                worstVal = Integer.MIN_VALUE;
                break;
            }
            if ((table[idx] ^ d) == key) {
                if (bound != BOUND_EXACT && unpackGen(d) == generation && unpackDepth(d) > depth + 3) {
                    if (move != Move.NONE && unpackMove(d) == Move.NONE) {
                        long updated = (d & ~0xFFFFFFFFL) | (move & 0xFFFFFFFFL);
                        table[idx + 1] = updated;
                        table[idx] = key ^ updated;
                    }
                    return;
                }
                target = idx;
                existingData = d;
                sameKey = true;
                break;
            }
            int val = unpackDepth(d) - 8 * ((generation - unpackGen(d)) & 0x1F);
            if (val < worstVal) {
                worstVal = val;
                target = idx;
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

        table[target + 1] = packed;
        table[target] = key ^ packed;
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
            long d = table[(i << 1) + 1];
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
