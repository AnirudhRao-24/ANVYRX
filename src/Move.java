public final class Move {
    public static final int NONE = 0;

    public static final int FLAG_EP = 1 << 16;
    public static final int FLAG_CASTLE = 1 << 17;
    public static final int FLAG_CAPTURE = 1 << 18;

    private Move() {
    }

    public static int pack(int from, int to) {
        return from | (to << 6);
    }

    public static int pack(int from, int to, int promoType, int flags) {
        return from | (to << 6) | (promoType << 12) | flags;
    }

    public static int from(int move) {
        return move & 0x3F;
    }

    public static int to(int move) {
        return (move >>> 6) & 0x3F;
    }

    public static int promo(int move) {
        return (move >>> 12) & 0xF;
    }

    public static boolean isEnPassant(int move) {
        return (move & FLAG_EP) != 0;
    }

    public static boolean isCastling(int move) {
        return (move & FLAG_CASTLE) != 0;
    }

    public static boolean isCapture(int move) {
        return (move & FLAG_CAPTURE) != 0;
    }

    public static boolean isTactical(int move) {
        return (move & (FLAG_CAPTURE | FLAG_EP)) != 0 || promo(move) != 0;
    }

    public static String toUci(int move) {
        if (move == NONE) {
            return "0000";
        }
        String uci = Board.squareToString(from(move)) + Board.squareToString(to(move));
        int p = promo(move);
        if (p != 0) {
            char ch = switch (p) {
                case Board.WQ -> 'q';
                case Board.WR -> 'r';
                case Board.WB -> 'b';
                case Board.WN -> 'n';
                default -> ' ';
            };
            if (ch != ' ') {
                uci += ch;
            }
        }
        return uci;
    }
}
