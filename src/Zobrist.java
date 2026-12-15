public final class Zobrist {
    public static final long[][] PIECE_KEYS = new long[13][64];
    public static final long[] CASTLING_KEYS = new long[16];
    public static final long[] EP_FILE_KEYS = new long[8];
    public static final long SIDE_KEY;

    static {
        long seed = 0x9E3779B97F4A7C15L;
        for (int p = 0; p < 13; p++) {
            for (int sq = 0; sq < 64; sq++) {
                if (p == 6) {
                    PIECE_KEYS[p][sq] = 0L;
                } else {
                    seed = nextRandom(seed);
                    PIECE_KEYS[p][sq] = seed;
                }
            }
        }
        for (int c = 0; c < 16; c++) {
            seed = nextRandom(seed);
            CASTLING_KEYS[c] = seed;
        }
        for (int f = 0; f < 8; f++) {
            seed = nextRandom(seed);
            EP_FILE_KEYS[f] = seed;
        }
        seed = nextRandom(seed);
        SIDE_KEY = seed;
    }

    private static long nextRandom(long x) {
        x += 0x9E3779B97F4A7C15L;
        long z = x;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public static long computeHash(Board board) {
        long h = 0L;
        for (int sq = 0; sq < 64; sq++) {
            int piece = board.squares[sq];
            if (piece != Board.EMPTY) {
                h ^= PIECE_KEYS[piece + 6][sq];
            }
        }
        h ^= CASTLING_KEYS[board.castlingRights];
        if (board.epSquare != -1) {
            h ^= EP_FILE_KEYS[board.epSquare & 7];
        }
        if (!board.whiteToMove) {
            h ^= SIDE_KEY;
        }
        return h;
    }

    public static long computePawnHash(Board board) {
        long h = 0L;
        for (int sq = 0; sq < 64; sq++) {
            int piece = board.squares[sq];
            if (piece == Board.WP || piece == Board.BP) {
                h ^= PIECE_KEYS[piece + 6][sq];
            }
        }
        return h;
    }

    public static long computeNonPawnHash(Board board, int side) {
        long h = 0L;
        for (int sq = 0; sq < 64; sq++) {
            int piece = board.squares[sq];
            if (piece != Board.EMPTY && Math.abs(piece) != Board.WP) {
                int pSide = piece > 0 ? 1 : 0;
                if (pSide == side) {
                    h ^= PIECE_KEYS[piece + 6][sq];
                }
            }
        }
        return h;
    }
}
