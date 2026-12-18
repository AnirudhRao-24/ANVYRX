public class Board {
    public static final int EMPTY = 0;
    public static final int WP = 1, WN = 2, WB = 3, WR = 4, WQ = 5, WK = 6;
    public static final int BP = -1, BN = -2, BB = -3, BR = -4, BQ = -5, BK = -6;

    public static final int WK_CASTLE = 1;
    public static final int WQ_CASTLE = 2;
    public static final int BK_CASTLE = 4;
    public static final int BQ_CASTLE = 8;

    public static final int MAX_HISTORY = 2048;

    public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    public final int[] squares = new int[64];
    public final long[] pieceBB = new long[13]; // indexed by piece + 6
    public final long[] occ = new long[3];      // 0 = Black, 1 = White, 2 = All
    public final int[] kingSq = new int[2];     // 0 = Black, 1 = White
    public final int[] nonPawnCount = new int[2];
    public int nonPawnMaterial = 0;

    public boolean whiteToMove = true;
    public int castlingRights = WK_CASTLE | WQ_CASTLE | BK_CASTLE | BQ_CASTLE;
    public int epSquare = -1;
    public int halfMoveClock = 0;
    public int fullMoveNumber = 1;
    public long zobristKey = 0L;
    public long pawnKey = 0L;
    public final long[] nonPawnKey = new long[2];

    public int historyPly = 0;
    public final long[] histKey = new long[MAX_HISTORY];
    public final long[] histPawnKey = new long[MAX_HISTORY];
    public final long[] histNonPawnW = new long[MAX_HISTORY];
    public final long[] histNonPawnB = new long[MAX_HISTORY];
    public final int[] histCastling = new int[MAX_HISTORY];
    public final int[] histEp = new int[MAX_HISTORY];
    public final int[] histHalfMove = new int[MAX_HISTORY];
    public final int[] histCaptured = new int[MAX_HISTORY];
    public final int[] histNpm = new int[MAX_HISTORY];

    public Board() {
        loadFen(START_FEN);
    }

    private Board(boolean empty) {
    }

    public void clear() {
        for (int i = 0; i < 64; i++) {
            squares[i] = EMPTY;
        }
        for (int i = 0; i < 13; i++) {
            pieceBB[i] = 0L;
        }
        occ[0] = 0L;
        occ[1] = 0L;
        occ[2] = 0L;
        kingSq[0] = -1;
        kingSq[1] = -1;
        nonPawnCount[0] = 0;
        nonPawnCount[1] = 0;
        nonPawnMaterial = 0;
        whiteToMove = true;
        castlingRights = 0;
        epSquare = -1;
        halfMoveClock = 0;
        fullMoveNumber = 1;
        historyPly = 0;
        zobristKey = 0L;
        pawnKey = 0L;
        nonPawnKey[0] = 0L;
        nonPawnKey[1] = 0L;
    }

    public void loadFen(String fen) {
        clear();
        String[] parts = fen.trim().split("\\s+");

        int row = 0;
        int col = 0;
        for (int i = 0; i < parts[0].length(); i++) {
            char ch = parts[0].charAt(i);
            if (ch == '/') {
                row++;
                col = 0;
            } else if (ch >= '1' && ch <= '8') {
                col += ch - '0';
            } else {
                int piece = charToPiece(ch);
                int sq = (row << 3) | col;
                if (piece != EMPTY) {
                    long bit = 1L << sq;
                    squares[sq] = piece;
                    pieceBB[piece + 6] |= bit;
                    int side = piece > 0 ? 1 : 0;
                    occ[side] |= bit;
                    occ[2] |= bit;
                    if (piece == WK) {
                        kingSq[1] = sq;
                    } else if (piece == BK) {
                        kingSq[0] = sq;
                    } else if (Math.abs(piece) >= WN && Math.abs(piece) <= WQ) {
                        nonPawnCount[side]++;
                        int absP = Math.abs(piece);
                        nonPawnMaterial += (absP == WN ? 320 : absP == WB ? 330 : absP == WR ? 500 : 900);
                    }
                }
                col++;
            }
        }

        if (parts.length > 1) {
            whiteToMove = parts[1].equals("w");
        }

        if (parts.length > 2 && !parts[2].equals("-")) {
            if (parts[2].indexOf('K') >= 0) castlingRights |= WK_CASTLE;
            if (parts[2].indexOf('Q') >= 0) castlingRights |= WQ_CASTLE;
            if (parts[2].indexOf('k') >= 0) castlingRights |= BK_CASTLE;
            if (parts[2].indexOf('q') >= 0) castlingRights |= BQ_CASTLE;
        }

        if (parts.length > 3 && !parts[3].equals("-")) {
            int epCol = parts[3].charAt(0) - 'a';
            int epRow = 8 - (parts[3].charAt(1) - '0');
            epSquare = (epRow << 3) | epCol;
        }

        if (parts.length > 4) {
            halfMoveClock = Integer.parseInt(parts[4]);
        }

        if (parts.length > 5) {
            fullMoveNumber = Integer.parseInt(parts[5]);
        }

        zobristKey = Zobrist.computeHash(this);
        pawnKey = Zobrist.computePawnHash(this);
        nonPawnKey[0] = Zobrist.computeNonPawnHash(this, 0);
        nonPawnKey[1] = Zobrist.computeNonPawnHash(this, 1);
    }

    public Board copy() {
        Board clone = new Board(true);
        System.arraycopy(this.squares, 0, clone.squares, 0, 64);
        System.arraycopy(this.pieceBB, 0, clone.pieceBB, 0, 13);
        clone.occ[0] = this.occ[0];
        clone.occ[1] = this.occ[1];
        clone.occ[2] = this.occ[2];
        clone.kingSq[0] = this.kingSq[0];
        clone.kingSq[1] = this.kingSq[1];
        clone.nonPawnCount[0] = this.nonPawnCount[0];
        clone.nonPawnCount[1] = this.nonPawnCount[1];
        clone.nonPawnMaterial = this.nonPawnMaterial;
        clone.whiteToMove = this.whiteToMove;
        clone.castlingRights = this.castlingRights;
        clone.epSquare = this.epSquare;
        clone.halfMoveClock = this.halfMoveClock;
        clone.fullMoveNumber = this.fullMoveNumber;
        clone.zobristKey = this.zobristKey;
        clone.pawnKey = this.pawnKey;
        clone.nonPawnKey[0] = this.nonPawnKey[0];
        clone.nonPawnKey[1] = this.nonPawnKey[1];
        clone.historyPly = this.historyPly;
        if (this.historyPly > 0) {
            System.arraycopy(this.histKey, 0, clone.histKey, 0, this.historyPly);
            System.arraycopy(this.histPawnKey, 0, clone.histPawnKey, 0, this.historyPly);
            System.arraycopy(this.histNonPawnW, 0, clone.histNonPawnW, 0, this.historyPly);
            System.arraycopy(this.histNonPawnB, 0, clone.histNonPawnB, 0, this.historyPly);
            System.arraycopy(this.histCastling, 0, clone.histCastling, 0, this.historyPly);
            System.arraycopy(this.histEp, 0, clone.histEp, 0, this.historyPly);
            System.arraycopy(this.histHalfMove, 0, clone.histHalfMove, 0, this.historyPly);
            System.arraycopy(this.histCaptured, 0, clone.histCaptured, 0, this.historyPly);
            System.arraycopy(this.histNpm, 0, clone.histNpm, 0, this.historyPly);
        }
        return clone;
    }

    public boolean isRepetition() {
        int limit = Math.max(0, historyPly - halfMoveClock);
        for (int i = historyPly - 2; i >= limit; i -= 2) {
            if (histKey[i] == zobristKey) {
                return true;
            }
        }
        return false;
    }

    public static String squareToString(int sq) {
        return "" + (char) ('a' + (sq & 7)) + (8 - (sq >>> 3));
    }

    public static int charToPiece(char ch) {
        return switch (ch) {
            case 'P' -> WP;
            case 'N' -> WN;
            case 'B' -> WB;
            case 'R' -> WR;
            case 'Q' -> WQ;
            case 'K' -> WK;
            case 'p' -> BP;
            case 'n' -> BN;
            case 'b' -> BB;
            case 'r' -> BR;
            case 'q' -> BQ;
            case 'k' -> BK;
            default -> EMPTY;
        };
    }
}
