public final class Attacks {
    public static final long FILE_A = 0x0101010101010101L;
    public static final long FILE_B = FILE_A << 1;
    public static final long FILE_G = FILE_A << 6;
    public static final long FILE_H = FILE_A << 7;
    public static final long NOT_FILE_A = ~FILE_A;
    public static final long NOT_FILE_H = ~FILE_H;

    public static final long RANK_8 = 0x00000000000000FFL;
    public static final long RANK_7 = RANK_8 << 8;
    public static final long RANK_6 = RANK_8 << 16;
    public static final long RANK_5 = RANK_8 << 24;
    public static final long RANK_4 = RANK_8 << 32;
    public static final long RANK_3 = RANK_8 << 40;
    public static final long RANK_2 = RANK_8 << 48;
    public static final long RANK_1 = RANK_8 << 56;

    // Indexed by [side][sq] where side 0 = Black, 1 = White
    public static final long[][] PAWN_ATTACKS = new long[2][64];
    public static final long[] KNIGHT_ATTACKS = new long[64];
    public static final long[] KING_ATTACKS = new long[64];

    private static final long[] ROOK_MASKS = new long[64];
    private static final int[] ROOK_SHIFTS = new int[64];
    private static final long[][] ROOK_TABLE = new long[64][4096];

    private static final long[] BISHOP_MASKS = new long[64];
    private static final int[] BISHOP_SHIFTS = new int[64];
    private static final long[][] BISHOP_TABLE = new long[64][512];

    private static final long[] ROOK_MAGICS = {
        0x010012800021C100L, 0x0440004010002000L, 0x2080082004821000L, 0x2080068028007000L,
        0x0A00200200085024L, 0x0100040001000802L, 0x0480008002000100L, 0x2080004100002880L,
        0x0030802040008000L, 0x0011002100804000L, 0x8012001208208040L, 0x1000800800100082L,
        0x0201000801001004L, 0x0046000200104408L, 0x0002002162000804L, 0x0040800100004080L,
        0x0040018001402180L, 0x1010004000402010L, 0x0210002008040020L, 0x0320210010000900L,
        0x0003850010080100L, 0x0004008002000480L, 0x0800040048810210L, 0x0000020020510684L,
        0x0340810200220041L, 0x0200500040002000L, 0x0010104100200102L, 0x0000420200100821L,
        0x0008001980040081L, 0x0000200801044010L, 0xA004010400621810L, 0x84000102001048A4L,
        0x00C0058244800020L, 0x3010002000C04000L, 0x8008200088801001L, 0x0808090021001001L,
        0x1018010049001094L, 0x4802000802000510L, 0x080A002102004824L, 0x00048700C2000094L,
        0x58844000800A8022L, 0x0010024220044011L, 0x0050080024002000L, 0x0010000900210010L,
        0x0000080004008080L, 0x0200020004008080L, 0x000010080E540003L, 0x0000104094020021L,
        0x0280002000400040L, 0x0850002000400540L, 0x1900122001004300L, 0x1000801000080080L,
        0x2000800800040080L, 0x8010040080020080L, 0x8018380201500400L, 0x2800048D004C0200L,
        0x8080402812008102L, 0x018C422280110202L, 0x0008108200200842L, 0x200A00202830C006L,
        0x4E21000800040211L, 0x021500082400C201L, 0x2888223C88100104L, 0x0488AA418104042AL
    };

    private static final long[] BISHOP_MAGICS = {
        0x1082101000990042L, 0x0820010401045600L, 0x0012080202280084L, 0x0004041090000601L,
        0x0001104009008C01L, 0x0002020220044000L, 0x1021080222204000L, 0x9040104904104000L,
        0x0000052008111108L, 0x0040028204041080L, 0x211810052A012080L, 0x0400082600400020L,
        0x00044202104A0004L, 0x418502010421C0A2L, 0x340006080C030900L, 0x0020020200848400L,
        0x0042005002020423L, 0xC908280401040420L, 0x0850002700420040L, 0x0008000082034000L,
        0x8008100101400000L, 0x0A02020100410420L, 0x242A040088010838L, 0x0308540022021020L,
        0x1802080052301000L, 0x0002198020090400L, 0x0104020010008010L, 0x1004040104401080L,
        0x0041001011004014L, 0x0038020000404200L, 0x3012020006451000L, 0x0000504822010400L,
        0x0014200418491000L, 0x00A8821024081080L, 0x0000944800900080L, 0x0000110800040040L,
        0x0908020400141100L, 0x0008100101229044L, 0x2001044404009602L, 0x0108020222004128L,
        0x3286180A18024004L, 0x140402C40C817010L, 0x000808441000C208L, 0x0000304200811801L,
        0x24010C0104000610L, 0x0144008802040040L, 0x2090828481002408L, 0x0042008222000080L,
        0x44D1041002082400L, 0x201050420820220EL, 0x0081120042082643L, 0x9000800104090020L,
        0x1100041002022800L, 0x9000200930052000L, 0x0A08080820842010L, 0x0005282801022010L,
        0x4482022A01042007L, 0x2040044100901000L, 0x0109004022291000L, 0x8004040000840400L,
        0x20108040200CAC02L, 0x0018081102500440L, 0x0216042008021080L, 0x3221021403002204L
    };

    static {
        int[][] knightOffsets = {{-2, -1}, {-2, 1}, {-1, -2}, {-1, 2}, {1, -2}, {1, 2}, {2, -1}, {2, 1}};
        int[][] kingOffsets = {{-1, -1}, {-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}, {1, 0}, {1, 1}};

        for (int sq = 0; sq < 64; sq++) {
            int r = sq >>> 3;
            int c = sq & 7;

            if (r - 1 >= 0) {
                if (c - 1 >= 0) PAWN_ATTACKS[1][sq] |= 1L << (((r - 1) << 3) | (c - 1));
                if (c + 1 < 8)  PAWN_ATTACKS[1][sq] |= 1L << (((r - 1) << 3) | (c + 1));
            }
            if (r + 1 < 8) {
                if (c - 1 >= 0) PAWN_ATTACKS[0][sq] |= 1L << (((r + 1) << 3) | (c - 1));
                if (c + 1 < 8)  PAWN_ATTACKS[0][sq] |= 1L << (((r + 1) << 3) | (c + 1));
            }

            for (int[] d : knightOffsets) {
                int nr = r + d[0], nc = c + d[1];
                if ((nr & ~7) == 0 && (nc & ~7) == 0) {
                    KNIGHT_ATTACKS[sq] |= 1L << ((nr << 3) | nc);
                }
            }

            for (int[] d : kingOffsets) {
                int nr = r + d[0], nc = c + d[1];
                if ((nr & ~7) == 0 && (nc & ~7) == 0) {
                    KING_ATTACKS[sq] |= 1L << ((nr << 3) | nc);
                }
            }

            initSliderSquare(sq, false);
            initSliderSquare(sq, true);
        }
    }

    private Attacks() {
    }

    private static void initSliderSquare(int sq, boolean bishop) {
        long mask = bishop ? bishopMask(sq) : rookMask(sq);
        int bits = Long.bitCount(mask);
        int shift = 64 - bits;
        long magic = bishop ? BISHOP_MAGICS[sq] : ROOK_MAGICS[sq];

        if (bishop) {
            BISHOP_MASKS[sq] = mask;
            BISHOP_SHIFTS[sq] = shift;
        } else {
            ROOK_MASKS[sq] = mask;
            ROOK_SHIFTS[sq] = shift;
        }

        int n = 1 << bits;
        long subset = 0L;
        for (int i = 0; i < n; i++) {
            int idx = (int) ((subset * magic) >>> shift);
            long attacks = bishop ? bishopAttacksSlow(sq, subset) : rookAttacksSlow(sq, subset);
            if (bishop) {
                BISHOP_TABLE[sq][idx] = attacks;
            } else {
                ROOK_TABLE[sq][idx] = attacks;
            }
            subset = (subset - mask) & mask;
        }
    }

    private static long rookMask(int sq) {
        int r = sq >>> 3, c = sq & 7;
        long m = 0L;
        for (int rr = r + 1; rr <= 6; rr++) m |= 1L << ((rr << 3) | c);
        for (int rr = r - 1; rr >= 1; rr--) m |= 1L << ((rr << 3) | c);
        for (int cc = c + 1; cc <= 6; cc++) m |= 1L << ((r << 3) | cc);
        for (int cc = c - 1; cc >= 1; cc--) m |= 1L << ((r << 3) | cc);
        return m;
    }

    private static long bishopMask(int sq) {
        int r = sq >>> 3, c = sq & 7;
        long m = 0L;
        for (int rr = r + 1, cc = c + 1; rr <= 6 && cc <= 6; rr++, cc++) m |= 1L << ((rr << 3) | cc);
        for (int rr = r + 1, cc = c - 1; rr <= 6 && cc >= 1; rr++, cc--) m |= 1L << ((rr << 3) | cc);
        for (int rr = r - 1, cc = c + 1; rr >= 1 && cc <= 6; rr--, cc++) m |= 1L << ((rr << 3) | cc);
        for (int rr = r - 1, cc = c - 1; rr >= 1 && cc >= 1; rr--, cc--) m |= 1L << ((rr << 3) | cc);
        return m;
    }

    private static long rookAttacksSlow(int sq, long occ) {
        int r = sq >>> 3, c = sq & 7;
        long a = 0L;
        for (int rr = r + 1; rr <= 7; rr++) { long b = 1L << ((rr << 3) | c); a |= b; if ((occ & b) != 0) break; }
        for (int rr = r - 1; rr >= 0; rr--) { long b = 1L << ((rr << 3) | c); a |= b; if ((occ & b) != 0) break; }
        for (int cc = c + 1; cc <= 7; cc++) { long b = 1L << ((r << 3) | cc); a |= b; if ((occ & b) != 0) break; }
        for (int cc = c - 1; cc >= 0; cc--) { long b = 1L << ((r << 3) | cc); a |= b; if ((occ & b) != 0) break; }
        return a;
    }

    private static long bishopAttacksSlow(int sq, long occ) {
        int r = sq >>> 3, c = sq & 7;
        long a = 0L;
        for (int rr = r + 1, cc = c + 1; rr <= 7 && cc <= 7; rr++, cc++) { long b = 1L << ((rr << 3) | cc); a |= b; if ((occ & b) != 0) break; }
        for (int rr = r + 1, cc = c - 1; rr <= 7 && cc >= 0; rr++, cc--) { long b = 1L << ((rr << 3) | cc); a |= b; if ((occ & b) != 0) break; }
        for (int rr = r - 1, cc = c + 1; rr >= 0 && cc <= 7; rr--, cc++) { long b = 1L << ((rr << 3) | cc); a |= b; if ((occ & b) != 0) break; }
        for (int rr = r - 1, cc = c - 1; rr >= 0 && cc >= 0; rr--, cc--) { long b = 1L << ((rr << 3) | cc); a |= b; if ((occ & b) != 0) break; }
        return a;
    }

    public static long rookAttacks(int sq, long occ) {
        return ROOK_TABLE[sq][(int) (((occ & ROOK_MASKS[sq]) * ROOK_MAGICS[sq]) >>> ROOK_SHIFTS[sq])];
    }

    public static long bishopAttacks(int sq, long occ) {
        return BISHOP_TABLE[sq][(int) (((occ & BISHOP_MASKS[sq]) * BISHOP_MAGICS[sq]) >>> BISHOP_SHIFTS[sq])];
    }

    public static long queenAttacks(int sq, long occ) {
        return rookAttacks(sq, occ) | bishopAttacks(sq, occ);
    }

    public static long attackersTo(Board board, int sq, long occ) {
        long wPawns = board.pieceBB[Board.WP + 6];
        long bPawns = board.pieceBB[Board.BP + 6];
        long knights = board.pieceBB[Board.WN + 6] | board.pieceBB[Board.BN + 6];
        long kings = board.pieceBB[Board.WK + 6] | board.pieceBB[Board.BK + 6];
        long queens = board.pieceBB[Board.WQ + 6] | board.pieceBB[Board.BQ + 6];
        long bishops = board.pieceBB[Board.WB + 6] | board.pieceBB[Board.BB + 6] | queens;
        long rooks = board.pieceBB[Board.WR + 6] | board.pieceBB[Board.BR + 6] | queens;

        return (PAWN_ATTACKS[0][sq] & wPawns)
                | (PAWN_ATTACKS[1][sq] & bPawns)
                | (KNIGHT_ATTACKS[sq] & knights)
                | (KING_ATTACKS[sq] & kings)
                | (bishopAttacks(sq, occ) & bishops)
                | (rookAttacks(sq, occ) & rooks);
    }
}
