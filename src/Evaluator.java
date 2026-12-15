public class Evaluator {
    public static final int PAWN = 100;
    public static final int KNIGHT = 320;
    public static final int BISHOP = 330;
    public static final int ROOK = 500;
    public static final int QUEEN = 900;

    private static final int MAX_PHASE = 24;
    private static final int[] PHASE_WEIGHT = {0, 0, 1, 1, 2, 4, 0};

    private static final int[] MG_VALUE = {0, 82, 337, 365, 477, 1025, 0};
    private static final int[] EG_VALUE = {0, 94, 281, 297, 512, 936, 0};

    private static final int BISHOP_PAIR_MG = 30;
    private static final int BISHOP_PAIR_EG = 46;
    private static final int DOUBLED_PAWN_MG = -10;
    private static final int DOUBLED_PAWN_EG = -18;
    private static final int ISOLATED_PAWN_MG = -12;
    private static final int ISOLATED_PAWN_EG = -16;
    private static final int CONNECTED_PAWN_MG = 8;
    private static final int CONNECTED_PAWN_EG = 10;

    private static final int[] PASSED_MG = {0, 6, 12, 22, 38, 65, 105, 0};
    private static final int[] PASSED_EG = {0, 12, 24, 42, 72, 118, 180, 0};
    private static final int PROTECTED_PASSER_EG = 16;
    private static final int BLOCKED_PASSER_EG = -18;

    private static final int ROOK_OPEN_MG = 22;
    private static final int ROOK_OPEN_EG = 12;
    private static final int ROOK_SEMIOPEN_MG = 11;
    private static final int ROOK_SEMIOPEN_EG = 6;
    private static final int ROOK_7TH_MG = 18;
    private static final int ROOK_7TH_EG = 26;

    private static final int MOB_KNIGHT_MG = 4, MOB_KNIGHT_EG = 4;
    private static final int MOB_BISHOP_MG = 5, MOB_BISHOP_EG = 5;
    private static final int MOB_ROOK_MG = 2, MOB_ROOK_EG = 4;
    private static final int MOB_QUEEN_MG = 1, MOB_QUEEN_EG = 2;

    private static final int OUTPOST_KNIGHT_MG = 22, OUTPOST_KNIGHT_EG = 12;
    private static final int OUTPOST_BISHOP_MG = 14, OUTPOST_BISHOP_EG = 8;

    private static final int SHIELD_CLOSE_MG = 12;
    private static final int SHIELD_FAR_MG = 6;
    private static final int KING_OPEN_FILE_MG = -16;
    private static final int TEMPO_MG = 10;
    private static final int TEMPO_EG = 5;

    private static final int[] KING_DANGER = {
        0, 0, 1, 2, 3, 5, 7, 10, 14, 19, 25, 32, 40, 49, 59, 70,
        82, 95, 109, 124, 140, 157, 175, 194, 214, 235, 257, 280, 304, 329, 355, 380
    };

    private static final long[] FILE_MASKS = new long[8];
    private static final long[] ADJ_FILE_MASKS = new long[8];
    private static final long[][] PASSED_MASK = new long[2][64];
    private static final long[][] OUTPOST_THREAT_MASK = new long[2][64];
    private static final long[] KING_ZONE = new long[64];
    private static final long[] OUTPOST_RANKS = {
        Attacks.RANK_3 | Attacks.RANK_4 | Attacks.RANK_5, // Black
        Attacks.RANK_4 | Attacks.RANK_5 | Attacks.RANK_6  // White
    };

    static {
        for (int f = 0; f < 8; f++) {
            FILE_MASKS[f] = Attacks.FILE_A << f;
        }
        for (int f = 0; f < 8; f++) {
            long adj = 0L;
            if (f > 0) adj |= FILE_MASKS[f - 1];
            if (f < 7) adj |= FILE_MASKS[f + 1];
            ADJ_FILE_MASKS[f] = adj;
        }
        for (int sq = 0; sq < 64; sq++) {
            int r = sq >>> 3;
            int c = sq & 7;
            long files = FILE_MASKS[c] | ADJ_FILE_MASKS[c];
            long adjFiles = ADJ_FILE_MASKS[c];

            long aheadWhite = 0L;
            for (int rr = r - 1; rr >= 0; rr--) aheadWhite |= (Attacks.RANK_8 << (rr * 8));
            PASSED_MASK[1][sq] = files & aheadWhite;
            OUTPOST_THREAT_MASK[1][sq] = adjFiles & aheadWhite;

            long aheadBlack = 0L;
            for (int rr = r + 1; rr < 8; rr++) aheadBlack |= (Attacks.RANK_8 << (rr * 8));
            PASSED_MASK[0][sq] = files & aheadBlack;
            OUTPOST_THREAT_MASK[0][sq] = adjFiles & aheadBlack;

            KING_ZONE[sq] = Attacks.KING_ATTACKS[sq] | (1L << sq);
        }
    }

    // Row 0 = rank 8, row 7 = rank 1 (White perspective). Black mirrors via [7 - r][c].
    private static final int[][] MG_PAWN = {
        {  0,   0,   0,   0,   0,   0,   0,   0},
        { 98, 134,  61,  95,  68, 126,  34, -11},
        { -6,   7,  26,  31,  65,  56,  25, -20},
        {-14,  13,   6,  21,  23,  12,  17, -23},
        {-27,  -2,  -5,  12,  17,   6,  10, -25},
        {-26,  -4,  -4, -10,   3,   3,  33, -12},
        {-35,  -1, -20, -23, -15,  24,  38, -22},
        {  0,   0,   0,   0,   0,   0,   0,   0}
    };

    private static final int[][] EG_PAWN = {
        {  0,   0,   0,   0,   0,   0,   0,   0},
        {178, 173, 158, 134, 147, 132, 165, 187},
        { 94, 100,  85,  67,  56,  53,  82,  84},
        { 32,  24,  13,   5,  -2,   4,  17,  17},
        { 13,   9,  -3,  -7,  -7,  -8,   3,  -1},
        {  4,   7,  -6,   1,   0,  -5,  -1,  -8},
        { 13,   8,   8,  10,  13,   0,   2,  -7},
        {  0,   0,   0,   0,   0,   0,   0,   0}
    };

    private static final int[][] MG_KNIGHT = {
        {-167, -89, -34, -49,  61, -97, -15, -107},
        { -73, -41,  72,  36,  23,  62,   7,  -17},
        { -47,  60,  37,  65,  84, 129,  73,   44},
        {  -9,  17,  19,  53,  37,  69,  18,   22},
        { -13,   4,  16,  13,  28,  19,  21,   -8},
        { -23,  -9,  12,  10,  19,  17,  25,  -16},
        { -29, -53, -12,  -3,  -1,  18, -14,  -19},
        {-105, -21, -58, -33, -17, -28, -19,  -23}
    };

    private static final int[][] EG_KNIGHT = {
        {-58, -38, -13, -28, -31, -27, -63, -99},
        {-25,  -8, -25,  -2,  -9, -25, -24, -52},
        {-24, -20,  10,   9,  -1,  -9, -19, -41},
        {-17,   3,  22,  22,  22,  11,   8, -18},
        {-18,  -6,  16,  25,  16,  17,   4, -18},
        {-23,  -3,  -1,  15,  10,  -3, -20, -22},
        {-42, -20, -10,  -5,  -2, -20, -23, -44},
        {-29, -51, -23, -15, -22, -18, -50, -64}
    };

    private static final int[][] MG_BISHOP = {
        {-29,   4, -82, -37, -25, -42,   7,  -8},
        {-26,  16, -18, -13,  30,  59,  18, -47},
        {-16,  37,  43,  40,  35,  50,  37,  -2},
        { -4,   5,  19,  50,  37,  37,   7,  -2},
        { -6,  13,  13,  26,  34,  12,  10,   4},
        {  0,  15,  15,  15,  14,  27,  18,  10},
        {  4,  15,  16,   0,   7,  21,  33,   1},
        {-33,  -3, -14, -21, -13, -12, -39, -21}
    };

    private static final int[][] EG_BISHOP = {
        {-14, -21, -11,  -8, -7,  -9, -17, -24},
        { -8,  -4,   7, -12, -3, -13,  -4, -14},
        {  2,  -8,   0,  -1, -2,   6,   0,   4},
        { -3,   9,  12,   9, 14,  10,   3,   2},
        { -6,   3,  13,  19,  7,  10,  -3,  -9},
        {-12,  -3,   8,  10, 13,   3,  -7, -15},
        {-14, -18,  -7,  -1,  4,  -9, -15, -27},
        {-23,  -9, -23,  -5, -9, -16,  -5, -17}
    };

    private static final int[][] MG_ROOK = {
        { 32,  42,  32,  51, 63,  9,  31,  43},
        { 27,  32,  58,  62, 80, 67,  26,  44},
        { -5,  19,  26,  36, 17, 45,  61,  16},
        {-24, -11,   7,  26, 24, 35,  -8, -20},
        {-36, -26, -12,  -1,  9, -7,   6, -23},
        {-45, -25, -16, -17,  3,  0,  -5, -33},
        {-44, -16, -20,  -9, -1, 11,  -6, -71},
        {-19, -13,   1,  17, 16,  7, -37, -26}
    };

    private static final int[][] EG_ROOK = {
        {13, 10, 18, 15, 12,  12,   8,   5},
        {11, 13, 13, 11, -3,   3,   8,   3},
        { 7,  7,  7,  5,  4,  -3,  -5,  -3},
        { 4,  3, 13,  1,  2,   1,  -1,   2},
        { 3,  5,  8,  4, -5,  -6,  -8, -11},
        {-4,  0, -5, -1, -7, -12,  -8, -16},
        {-6, -6,  0,  2, -9,  -9, -11,  -3},
        {-9,  2,  3, -1, -5, -13,   4, -20}
    };

    private static final int[][] MG_QUEEN = {
        {-28,   0,  29,  12,  59,  44,  43,  45},
        {-24, -39,  -5,   1, -16,  57,  28,  54},
        {-13, -17,   7,   8,  29,  56,  47,  57},
        {-27, -27, -16, -16,  -1,  17,  -2,   1},
        { -9, -26,  -9, -10,  -2,  -4,   3,  -3},
        {-14,   2, -11,  -2,  -5,   2,  14,   5},
        {-35,  -8,  11,   2,   8,  15,  -3,   1},
        { -1, -18,  -9,  10, -15, -25, -31, -50}
    };

    private static final int[][] EG_QUEEN = {
        { -9,  22,  22,  27,  27,  19,  10,  20},
        {-17,  20,  32,  41,  58,  25,  30,   0},
        {-20,   6,   9,  49,  47,  35,  19,   9},
        {  3,  22,  24,  45,  57,  40,  57,  36},
        {-18,  28,  19,  47,  31,  34,  39,  23},
        {-16, -27,  15,   6,   9,  17,  10,   5},
        {-22, -23, -30, -16, -16, -23, -36, -32},
        {-33, -28, -22, -43,  -5, -32, -20, -41}
    };

    private static final int[][] MG_KING = {
        {-65,  23,  16, -15, -56, -34,   2,  13},
        { 29,  -1, -20,  -7,  -8,  -4, -38, -29},
        { -9,  24,   2, -16, -20,   6,  22, -22},
        {-17, -20, -12, -27, -30, -25, -14, -36},
        {-49,  -1, -27, -39, -46, -44, -33, -51},
        {-14, -14, -22, -46, -44, -30, -15, -27},
        {  1,   7,  -8, -64, -43, -16,   9,   8},
        {-15,  36,  12, -54,   8, -28,  24,  14}
    };

    private static final int[][] EG_KING = {
        {-74, -35, -18, -18, -11,  15,   4, -17},
        {-12,  17,  14,  17,  17,  38,  23,  11},
        { 10,  17,  23,  15,  20,  45,  44,  13},
        { -8,  22,  24,  27,  26,  33,  26,   3},
        {-18,  -4,  21,  24,  27,  23,   9, -11},
        {-19,  -3,  11,  21,  23,  16,   7,  -9},
        {-27, -11,   4,  13,  14,   4,  -5, -17},
        {-53, -33, -12,  -1, -11, -14, -39, -58}
    };

    private static final int[][][] MG_TABLES = {
        null, MG_PAWN, MG_KNIGHT, MG_BISHOP, MG_ROOK, MG_QUEEN, MG_KING
    };

    private static final int[][][] EG_TABLES = {
        null, EG_PAWN, EG_KNIGHT, EG_BISHOP, EG_ROOK, EG_QUEEN, EG_KING
    };

    public static int pieceValue(int piece) {
        return switch (Math.abs(piece)) {
            case Board.WP -> PAWN;
            case Board.WN -> KNIGHT;
            case Board.WB -> BISHOP;
            case Board.WR -> ROOK;
            case Board.WQ -> QUEEN;
            default -> 0;
        };
    }

    public static int evaluate(Board board) {
        int mgWhite = 0;
        int egWhite = 0;
        int phase = 0;

        long allOcc = board.occ[2];
        long wOcc = board.occ[1];
        long bOcc = board.occ[0];

        long wPawns = board.pieceBB[Board.WP + 6];
        long bPawns = board.pieceBB[Board.BP + 6];
        long wPawnAttacks = ((wPawns & Attacks.NOT_FILE_A) >>> 9) | ((wPawns & Attacks.NOT_FILE_H) >>> 7);
        long bPawnAttacks = ((bPawns & Attacks.NOT_FILE_A) << 7) | ((bPawns & Attacks.NOT_FILE_H) << 9);

        long wMobArea = ~(wOcc | bPawnAttacks);
        long bMobArea = ~(bOcc | wPawnAttacks);

        int wKingSq = board.kingSq[1];
        int bKingSq = board.kingSq[0];
        long wKingZone = (wKingSq >= 0) ? KING_ZONE[wKingSq] : 0L;
        long bKingZone = (bKingSq >= 0) ? KING_ZONE[bKingSq] : 0L;

        int wKingAttackUnits = 0;
        int bKingAttackUnits = 0;

        // 1. PeSTO PSTs + Piece Mobility + Outposts + Rooks + King Attack Units
        // Pawns
        long bb = wPawns;
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            mgWhite += MG_VALUE[1] + MG_PAWN[r][c];
            egWhite += EG_VALUE[1] + EG_PAWN[r][c];
            if ((PASSED_MASK[1][sq] & bPawns) == 0L) {
                int rank = 7 - r;
                mgWhite += PASSED_MG[rank];
                egWhite += PASSED_EG[rank];
                if ((Attacks.PAWN_ATTACKS[0][sq] & wPawns) != 0L) {
                    egWhite += PROTECTED_PASSER_EG;
                }
                int blockSq = sq - 8;
                if (blockSq >= 0 && board.squares[blockSq] != Board.EMPTY) {
                    egWhite += BLOCKED_PASSER_EG;
                }
                if (wKingSq >= 0 && bKingSq >= 0) {
                    egWhite += (chebyshev(bKingSq, sq) - chebyshev(wKingSq, sq)) * 4;
                }
            }
            bb &= bb - 1;
        }

        bb = bPawns;
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            mgWhite -= MG_VALUE[1] + MG_PAWN[7 - r][c];
            egWhite -= EG_VALUE[1] + EG_PAWN[7 - r][c];
            if ((PASSED_MASK[0][sq] & wPawns) == 0L) {
                int rank = r;
                mgWhite -= PASSED_MG[rank];
                egWhite -= PASSED_EG[rank];
                if ((Attacks.PAWN_ATTACKS[1][sq] & bPawns) != 0L) {
                    egWhite -= PROTECTED_PASSER_EG;
                }
                int blockSq = sq + 8;
                if (blockSq < 64 && board.squares[blockSq] != Board.EMPTY) {
                    egWhite -= BLOCKED_PASSER_EG;
                }
                if (wKingSq >= 0 && bKingSq >= 0) {
                    egWhite -= (chebyshev(wKingSq, sq) - chebyshev(bKingSq, sq)) * 4;
                }
            }
            bb &= bb - 1;
        }

        // Connected/Phalanx pawns
        long wConnected = wPawns & (wPawnAttacks | ((wPawns & Attacks.NOT_FILE_A) >>> 1) | ((wPawns & Attacks.NOT_FILE_H) << 1));
        long bConnected = bPawns & (bPawnAttacks | ((bPawns & Attacks.NOT_FILE_A) >>> 1) | ((bPawns & Attacks.NOT_FILE_H) << 1));
        int connDiff = Long.bitCount(wConnected) - Long.bitCount(bConnected);
        mgWhite += connDiff * CONNECTED_PAWN_MG;
        egWhite += connDiff * CONNECTED_PAWN_EG;

        // File-based Doubled & Isolated pawns
        for (int f = 0; f < 8; f++) {
            long fMask = FILE_MASKS[f];
            int wc = Long.bitCount(wPawns & fMask);
            int bc = Long.bitCount(bPawns & fMask);
            if (wc > 1) {
                mgWhite += (wc - 1) * DOUBLED_PAWN_MG;
                egWhite += (wc - 1) * DOUBLED_PAWN_EG;
            }
            if (bc > 1) {
                mgWhite -= (bc - 1) * DOUBLED_PAWN_MG;
                egWhite -= (bc - 1) * DOUBLED_PAWN_EG;
            }
            if (wc > 0 && (wPawns & ADJ_FILE_MASKS[f]) == 0L) {
                mgWhite += wc * ISOLATED_PAWN_MG;
                egWhite += wc * ISOLATED_PAWN_EG;
            }
            if (bc > 0 && (bPawns & ADJ_FILE_MASKS[f]) == 0L) {
                mgWhite -= bc * ISOLATED_PAWN_MG;
                egWhite -= bc * ISOLATED_PAWN_EG;
            }
        }

        // Knights
        bb = board.pieceBB[Board.WN + 6];
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            phase += PHASE_WEIGHT[2];
            mgWhite += MG_VALUE[2] + MG_KNIGHT[r][c];
            egWhite += EG_VALUE[2] + EG_KNIGHT[r][c];
            long att = Attacks.KNIGHT_ATTACKS[sq];
            int mob = Long.bitCount(att & wMobArea);
            mgWhite += (mob - 4) * MOB_KNIGHT_MG;
            egWhite += (mob - 4) * MOB_KNIGHT_EG;
            if ((att & bKingZone) != 0L) bKingAttackUnits += 2;
            if ((OUTPOST_RANKS[1] & (1L << sq)) != 0L
                    && (Attacks.PAWN_ATTACKS[0][sq] & wPawns) != 0L
                    && (OUTPOST_THREAT_MASK[1][sq] & bPawns) == 0L) {
                mgWhite += OUTPOST_KNIGHT_MG;
                egWhite += OUTPOST_KNIGHT_EG;
            }
            bb &= bb - 1;
        }

        bb = board.pieceBB[Board.BN + 6];
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            phase += PHASE_WEIGHT[2];
            mgWhite -= MG_VALUE[2] + MG_KNIGHT[7 - r][c];
            egWhite -= EG_VALUE[2] + EG_KNIGHT[7 - r][c];
            long att = Attacks.KNIGHT_ATTACKS[sq];
            int mob = Long.bitCount(att & bMobArea);
            mgWhite -= (mob - 4) * MOB_KNIGHT_MG;
            egWhite -= (mob - 4) * MOB_KNIGHT_EG;
            if ((att & wKingZone) != 0L) wKingAttackUnits += 2;
            if ((OUTPOST_RANKS[0] & (1L << sq)) != 0L
                    && (Attacks.PAWN_ATTACKS[1][sq] & bPawns) != 0L
                    && (OUTPOST_THREAT_MASK[0][sq] & wPawns) == 0L) {
                mgWhite -= OUTPOST_KNIGHT_MG;
                egWhite -= OUTPOST_KNIGHT_EG;
            }
            bb &= bb - 1;
        }

        // Bishops
        long wBishops = board.pieceBB[Board.WB + 6];
        if (Long.bitCount(wBishops) >= 2) {
            mgWhite += BISHOP_PAIR_MG;
            egWhite += BISHOP_PAIR_EG;
        }
        bb = wBishops;
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            phase += PHASE_WEIGHT[3];
            mgWhite += MG_VALUE[3] + MG_BISHOP[r][c];
            egWhite += EG_VALUE[3] + EG_BISHOP[r][c];
            long att = Attacks.bishopAttacks(sq, allOcc);
            int mob = Long.bitCount(att & wMobArea);
            mgWhite += (mob - 6) * MOB_BISHOP_MG;
            egWhite += (mob - 6) * MOB_BISHOP_EG;
            if ((att & bKingZone) != 0L) bKingAttackUnits += 2;
            if ((OUTPOST_RANKS[1] & (1L << sq)) != 0L
                    && (Attacks.PAWN_ATTACKS[0][sq] & wPawns) != 0L
                    && (OUTPOST_THREAT_MASK[1][sq] & bPawns) == 0L) {
                mgWhite += OUTPOST_BISHOP_MG;
                egWhite += OUTPOST_BISHOP_EG;
            }
            bb &= bb - 1;
        }

        long bBishops = board.pieceBB[Board.BB + 6];
        if (Long.bitCount(bBishops) >= 2) {
            mgWhite -= BISHOP_PAIR_MG;
            egWhite -= BISHOP_PAIR_EG;
        }
        bb = bBishops;
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            phase += PHASE_WEIGHT[3];
            mgWhite -= MG_VALUE[3] + MG_BISHOP[7 - r][c];
            egWhite -= EG_VALUE[3] + EG_BISHOP[7 - r][c];
            long att = Attacks.bishopAttacks(sq, allOcc);
            int mob = Long.bitCount(att & bMobArea);
            mgWhite -= (mob - 6) * MOB_BISHOP_MG;
            egWhite -= (mob - 6) * MOB_BISHOP_EG;
            if ((att & wKingZone) != 0L) wKingAttackUnits += 2;
            if ((OUTPOST_RANKS[0] & (1L << sq)) != 0L
                    && (Attacks.PAWN_ATTACKS[1][sq] & bPawns) != 0L
                    && (OUTPOST_THREAT_MASK[0][sq] & wPawns) == 0L) {
                mgWhite -= OUTPOST_BISHOP_MG;
                egWhite -= OUTPOST_BISHOP_EG;
            }
            bb &= bb - 1;
        }

        // Rooks
        bb = board.pieceBB[Board.WR + 6];
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            phase += PHASE_WEIGHT[4];
            mgWhite += MG_VALUE[4] + MG_ROOK[r][c];
            egWhite += EG_VALUE[4] + EG_ROOK[r][c];
            long att = Attacks.rookAttacks(sq, allOcc);
            int mob = Long.bitCount(att & wMobArea);
            mgWhite += (mob - 7) * MOB_ROOK_MG;
            egWhite += (mob - 7) * MOB_ROOK_EG;
            if ((att & bKingZone) != 0L) bKingAttackUnits += 3;
            long fMask = FILE_MASKS[c];
            if ((wPawns & fMask) == 0L) {
                if ((bPawns & fMask) == 0L) {
                    mgWhite += ROOK_OPEN_MG;
                    egWhite += ROOK_OPEN_EG;
                } else {
                    mgWhite += ROOK_SEMIOPEN_MG;
                    egWhite += ROOK_SEMIOPEN_EG;
                }
            }
            if (r == 1) {
                mgWhite += ROOK_7TH_MG;
                egWhite += ROOK_7TH_EG;
            }
            bb &= bb - 1;
        }

        bb = board.pieceBB[Board.BR + 6];
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            phase += PHASE_WEIGHT[4];
            mgWhite -= MG_VALUE[4] + MG_ROOK[7 - r][c];
            egWhite -= EG_VALUE[4] + EG_ROOK[7 - r][c];
            long att = Attacks.rookAttacks(sq, allOcc);
            int mob = Long.bitCount(att & bMobArea);
            mgWhite -= (mob - 7) * MOB_ROOK_MG;
            egWhite -= (mob - 7) * MOB_ROOK_EG;
            if ((att & wKingZone) != 0L) wKingAttackUnits += 3;
            long fMask = FILE_MASKS[c];
            if ((bPawns & fMask) == 0L) {
                if ((wPawns & fMask) == 0L) {
                    mgWhite -= ROOK_OPEN_MG;
                    egWhite -= ROOK_OPEN_EG;
                } else {
                    mgWhite -= ROOK_SEMIOPEN_MG;
                    egWhite -= ROOK_SEMIOPEN_EG;
                }
            }
            if (r == 6) {
                mgWhite -= ROOK_7TH_MG;
                egWhite -= ROOK_7TH_EG;
            }
            bb &= bb - 1;
        }

        // Queens
        bb = board.pieceBB[Board.WQ + 6];
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            phase += PHASE_WEIGHT[5];
            mgWhite += MG_VALUE[5] + MG_QUEEN[r][c];
            egWhite += EG_VALUE[5] + EG_QUEEN[r][c];
            long att = Attacks.queenAttacks(sq, allOcc);
            int mob = Long.bitCount(att & wMobArea);
            mgWhite += (mob - 14) * MOB_QUEEN_MG;
            egWhite += (mob - 14) * MOB_QUEEN_EG;
            if ((att & bKingZone) != 0L) bKingAttackUnits += 5;
            bb &= bb - 1;
        }

        bb = board.pieceBB[Board.BQ + 6];
        while (bb != 0L) {
            int sq = Long.numberOfTrailingZeros(bb);
            int r = sq >>> 3, c = sq & 7;
            phase += PHASE_WEIGHT[5];
            mgWhite -= MG_VALUE[5] + MG_QUEEN[7 - r][c];
            egWhite -= EG_VALUE[5] + EG_QUEEN[7 - r][c];
            long att = Attacks.queenAttacks(sq, allOcc);
            int mob = Long.bitCount(att & bMobArea);
            mgWhite -= (mob - 14) * MOB_QUEEN_MG;
            egWhite -= (mob - 14) * MOB_QUEEN_EG;
            if ((att & wKingZone) != 0L) wKingAttackUnits += 5;
            bb &= bb - 1;
        }

        // Kings: PeSTO + Pawn Shield + Attack Danger
        if (wKingSq >= 0) {
            int r = wKingSq >>> 3, c = wKingSq & 7;
            mgWhite += MG_KING[r][c];
            egWhite += EG_KING[r][c];
            mgWhite += evalKingShield(board, wKingSq, true, wPawns);
            mgWhite -= KING_DANGER[Math.min(31, wKingAttackUnits)];
        }
        if (bKingSq >= 0) {
            int r = bKingSq >>> 3, c = bKingSq & 7;
            mgWhite -= MG_KING[7 - r][c];
            egWhite -= EG_KING[7 - r][c];
            mgWhite -= evalKingShield(board, bKingSq, false, bPawns);
            mgWhite += KING_DANGER[Math.min(31, bKingAttackUnits)];
        }

        int mgPhase = Math.min(phase, MAX_PHASE);
        int egPhase = MAX_PHASE - mgPhase;
        int whiteScore = (mgWhite * mgPhase + egWhite * egPhase) / MAX_PHASE;

        int stmScore = board.whiteToMove ? whiteScore : -whiteScore;
        int tempo = (TEMPO_MG * mgPhase + TEMPO_EG * egPhase) / MAX_PHASE;
        return stmScore + tempo;
    }

    private static int evalKingShield(Board board, int kingSq, boolean white, long ownPawns) {
        int kr = kingSq >>> 3;
        int kc = kingSq & 7;
        int score = 0;

        if ((ownPawns & FILE_MASKS[kc]) == 0L) {
            score += KING_OPEN_FILE_MG;
        }
        if (white ? (kr >= 6) : (kr <= 1)) {
            int dir = white ? -1 : 1;
            int r1 = kr + dir;
            int r2 = kr + 2 * dir;
            int left = Math.max(0, kc - 1);
            int right = Math.min(7, kc + 1);
            for (int f = left; f <= right; f++) {
                if (r1 >= 0 && r1 < 8 && (ownPawns & (1L << ((r1 << 3) | f))) != 0L) {
                    score += SHIELD_CLOSE_MG;
                } else if (r2 >= 0 && r2 < 8 && (ownPawns & (1L << ((r2 << 3) | f))) != 0L) {
                    score += SHIELD_FAR_MG;
                }
            }
        }
        return score;
    }

    private static int chebyshev(int sq1, int sq2) {
        int dr = Math.abs((sq1 >>> 3) - (sq2 >>> 3));
        int dc = Math.abs((sq1 & 7) - (sq2 & 7));
        return Math.max(dr, dc);
    }
}
