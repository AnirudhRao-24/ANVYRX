public class MoveGenerator {
    private static final int[] CASTLING_MASK = new int[64];
    private static final int[] NPM_VALUES = {0, 0, 320, 330, 500, 900, 0};

    static {
        for (int i = 0; i < 64; i++) {
            CASTLING_MASK[i] = 0xF;
        }
        CASTLING_MASK[0] = 0xF ^ Board.BQ_CASTLE;
        CASTLING_MASK[4] = 0xF ^ (Board.BK_CASTLE | Board.BQ_CASTLE);
        CASTLING_MASK[7] = 0xF ^ Board.BK_CASTLE;
        CASTLING_MASK[56] = 0xF ^ Board.WQ_CASTLE;
        CASTLING_MASK[60] = 0xF ^ (Board.WK_CASTLE | Board.WQ_CASTLE);
        CASTLING_MASK[63] = 0xF ^ Board.WK_CASTLE;
    }

    private static final int MODE_ALL = 0;
    private static final int MODE_CAPTURES = 1;
    private static final int MODE_QUIETS = 2;

    public static int generatePseudoLegalMoves(Board board, int[] outMoves, int offset) {
        return generateMoves(board, outMoves, offset, MODE_ALL);
    }

    public static int generatePseudoLegalCaptures(Board board, int[] outMoves, int offset) {
        return generateMoves(board, outMoves, offset, MODE_CAPTURES);
    }

    public static int generatePseudoLegalQuiets(Board board, int[] outMoves, int offset) {
        return generateMoves(board, outMoves, offset, MODE_QUIETS);
    }

    public static int generateLegalMoves(Board board, int[] outMoves, int offset) {
        int[] tmp = new int[256];
        int pseudoCount = generateMoves(board, tmp, 0, MODE_ALL);
        int count = 0;
        boolean side = board.whiteToMove;

        for (int i = 0; i < pseudoCount; i++) {
            int m = tmp[i];
            makeMove(board, m);
            if (!isKingInCheck(board, side)) {
                outMoves[offset + count++] = m;
            }
            unmakeMove(board, m);
        }
        return count;
    }

    private static int generateMoves(Board board, int[] moves, int startOffset, int mode) {
        int idx = startOffset;
        boolean white = board.whiteToMove;
        int side = white ? 1 : 0;
        long ownOcc = board.occ[side];
        long enemyOcc = board.occ[side ^ 1];
        long allOcc = board.occ[2];
        long empty = ~allOcc;
        boolean doCaptures = (mode != MODE_QUIETS);
        boolean doQuiets = (mode != MODE_CAPTURES);
        long targetMask = (mode == MODE_CAPTURES) ? enemyOcc : (mode == MODE_QUIETS ? empty : ~ownOcc);

        // 1. Pawns (bitboard bulk shifts)
        long pawns = board.pieceBB[(white ? Board.WP : Board.BP) + 6];
        long promoRank = white ? Attacks.RANK_8 : Attacks.RANK_1;

        if (white) {
            long singlePush = (pawns >>> 8) & empty;
            long pushPromos = singlePush & promoRank;
            long quietPush = singlePush & ~promoRank;

            if (doCaptures) {
                while (pushPromos != 0L) {
                    int to = Long.numberOfTrailingZeros(pushPromos);
                    idx = addPromotions(to + 8, to, 0, moves, idx);
                    pushPromos &= pushPromos - 1;
                }
            }
            if (doQuiets) {
                long doublePush = ((quietPush & Attacks.RANK_3) >>> 8) & empty;
                while (quietPush != 0L) {
                    int to = Long.numberOfTrailingZeros(quietPush);
                    moves[idx++] = Move.pack(to + 8, to);
                    quietPush &= quietPush - 1;
                }
                while (doublePush != 0L) {
                    int to = Long.numberOfTrailingZeros(doublePush);
                    moves[idx++] = Move.pack(to + 16, to);
                    doublePush &= doublePush - 1;
                }
            }

            if (doCaptures) {
                long capLeft = ((pawns & Attacks.NOT_FILE_A) >>> 9) & enemyOcc;
                long capRight = ((pawns & Attacks.NOT_FILE_H) >>> 7) & enemyOcc;
                while (capLeft != 0L) {
                    int to = Long.numberOfTrailingZeros(capLeft);
                    if ((promoRank & (1L << to)) != 0L) {
                        idx = addPromotions(to + 9, to, Move.FLAG_CAPTURE, moves, idx);
                    } else {
                        moves[idx++] = Move.pack(to + 9, to, 0, Move.FLAG_CAPTURE);
                    }
                    capLeft &= capLeft - 1;
                }
                while (capRight != 0L) {
                    int to = Long.numberOfTrailingZeros(capRight);
                    if ((promoRank & (1L << to)) != 0L) {
                        idx = addPromotions(to + 7, to, Move.FLAG_CAPTURE, moves, idx);
                    } else {
                        moves[idx++] = Move.pack(to + 7, to, 0, Move.FLAG_CAPTURE);
                    }
                    capRight &= capRight - 1;
                }
            }
        } else {
            long singlePush = (pawns << 8) & empty;
            long pushPromos = singlePush & promoRank;
            long quietPush = singlePush & ~promoRank;

            if (doCaptures) {
                while (pushPromos != 0L) {
                    int to = Long.numberOfTrailingZeros(pushPromos);
                    idx = addPromotions(to - 8, to, 0, moves, idx);
                    pushPromos &= pushPromos - 1;
                }
            }
            if (doQuiets) {
                long doublePush = ((quietPush & Attacks.RANK_6) << 8) & empty;
                while (quietPush != 0L) {
                    int to = Long.numberOfTrailingZeros(quietPush);
                    moves[idx++] = Move.pack(to - 8, to);
                    quietPush &= quietPush - 1;
                }
                while (doublePush != 0L) {
                    int to = Long.numberOfTrailingZeros(doublePush);
                    moves[idx++] = Move.pack(to - 16, to);
                    doublePush &= doublePush - 1;
                }
            }

            if (doCaptures) {
                long capLeft = ((pawns & Attacks.NOT_FILE_A) << 7) & enemyOcc;
                long capRight = ((pawns & Attacks.NOT_FILE_H) << 9) & enemyOcc;
                while (capLeft != 0L) {
                    int to = Long.numberOfTrailingZeros(capLeft);
                    if ((promoRank & (1L << to)) != 0L) {
                        idx = addPromotions(to - 7, to, Move.FLAG_CAPTURE, moves, idx);
                    } else {
                        moves[idx++] = Move.pack(to - 7, to, 0, Move.FLAG_CAPTURE);
                    }
                    capLeft &= capLeft - 1;
                }
                while (capRight != 0L) {
                    int to = Long.numberOfTrailingZeros(capRight);
                    if ((promoRank & (1L << to)) != 0L) {
                        idx = addPromotions(to - 9, to, Move.FLAG_CAPTURE, moves, idx);
                    } else {
                        moves[idx++] = Move.pack(to - 9, to, 0, Move.FLAG_CAPTURE);
                    }
                    capRight &= capRight - 1;
                }
            }
        }

        if (doCaptures && board.epSquare != -1) {
            long epAttackers = Attacks.PAWN_ATTACKS[side ^ 1][board.epSquare] & pawns;
            while (epAttackers != 0L) {
                int from = Long.numberOfTrailingZeros(epAttackers);
                moves[idx++] = Move.pack(from, board.epSquare, 0, Move.FLAG_EP | Move.FLAG_CAPTURE);
                epAttackers &= epAttackers - 1;
            }
        }

        // 2. Knights
        long knights = board.pieceBB[(white ? Board.WN : Board.BN) + 6];
        while (knights != 0L) {
            int from = Long.numberOfTrailingZeros(knights);
            long att = Attacks.KNIGHT_ATTACKS[from] & targetMask;
            idx = emitMoves(from, att, enemyOcc, moves, idx);
            knights &= knights - 1;
        }

        // 3. Bishops
        long bishops = board.pieceBB[(white ? Board.WB : Board.BB) + 6];
        while (bishops != 0L) {
            int from = Long.numberOfTrailingZeros(bishops);
            long att = Attacks.bishopAttacks(from, allOcc) & targetMask;
            idx = emitMoves(from, att, enemyOcc, moves, idx);
            bishops &= bishops - 1;
        }

        // 4. Rooks
        long rooks = board.pieceBB[(white ? Board.WR : Board.BR) + 6];
        while (rooks != 0L) {
            int from = Long.numberOfTrailingZeros(rooks);
            long att = Attacks.rookAttacks(from, allOcc) & targetMask;
            idx = emitMoves(from, att, enemyOcc, moves, idx);
            rooks &= rooks - 1;
        }

        // 5. Queens
        long queens = board.pieceBB[(white ? Board.WQ : Board.BQ) + 6];
        while (queens != 0L) {
            int from = Long.numberOfTrailingZeros(queens);
            long att = Attacks.queenAttacks(from, allOcc) & targetMask;
            idx = emitMoves(from, att, enemyOcc, moves, idx);
            queens &= queens - 1;
        }

        // 6. King + Castling
        int kSq = board.kingSq[side];
        if (kSq >= 0) {
            long att = Attacks.KING_ATTACKS[kSq] & targetMask;
            idx = emitMoves(kSq, att, enemyOcc, moves, idx);

            if (doQuiets) {
                if (white && kSq == 60) {
                    if ((board.castlingRights & Board.WK_CASTLE) != 0
                            && (allOcc & ((1L << 61) | (1L << 62))) == 0L
                            && board.squares[63] == Board.WR
                            && !isSquareAttacked(board, 60, false)
                            && !isSquareAttacked(board, 61, false)
                            && !isSquareAttacked(board, 62, false)) {
                        moves[idx++] = Move.pack(60, 62, 0, Move.FLAG_CASTLE);
                    }
                    if ((board.castlingRights & Board.WQ_CASTLE) != 0
                            && (allOcc & ((1L << 59) | (1L << 58) | (1L << 57))) == 0L
                            && board.squares[56] == Board.WR
                            && !isSquareAttacked(board, 60, false)
                            && !isSquareAttacked(board, 59, false)
                            && !isSquareAttacked(board, 58, false)) {
                        moves[idx++] = Move.pack(60, 58, 0, Move.FLAG_CASTLE);
                    }
                } else if (!white && kSq == 4) {
                    if ((board.castlingRights & Board.BK_CASTLE) != 0
                            && (allOcc & ((1L << 5) | (1L << 6))) == 0L
                            && board.squares[7] == Board.BR
                            && !isSquareAttacked(board, 4, true)
                            && !isSquareAttacked(board, 5, true)
                            && !isSquareAttacked(board, 6, true)) {
                        moves[idx++] = Move.pack(4, 6, 0, Move.FLAG_CASTLE);
                    }
                    if ((board.castlingRights & Board.BQ_CASTLE) != 0
                            && (allOcc & ((1L << 3) | (1L << 2) | (1L << 1))) == 0L
                            && board.squares[0] == Board.BR
                            && !isSquareAttacked(board, 4, true)
                            && !isSquareAttacked(board, 3, true)
                            && !isSquareAttacked(board, 2, true)) {
                        moves[idx++] = Move.pack(4, 2, 0, Move.FLAG_CASTLE);
                    }
                }
            }
        }

        return idx - startOffset;
    }

    private static int emitMoves(int from, long att, long enemyOcc, int[] moves, int idx) {
        long caps = att & enemyOcc;
        long quiets = att & ~enemyOcc;
        while (caps != 0L) {
            int to = Long.numberOfTrailingZeros(caps);
            moves[idx++] = Move.pack(from, to, 0, Move.FLAG_CAPTURE);
            caps &= caps - 1;
        }
        while (quiets != 0L) {
            int to = Long.numberOfTrailingZeros(quiets);
            moves[idx++] = Move.pack(from, to);
            quiets &= quiets - 1;
        }
        return idx;
    }

    private static int addPromotions(int from, int to, int flags, int[] moves, int idx) {
        moves[idx++] = Move.pack(from, to, Board.WQ, flags);
        moves[idx++] = Move.pack(from, to, Board.WR, flags);
        moves[idx++] = Move.pack(from, to, Board.WB, flags);
        moves[idx++] = Move.pack(from, to, Board.WN, flags);
        return idx;
    }

    public static boolean isPseudoLegal(Board board, int move) {
        if (move == Move.NONE) {
            return false;
        }
        int from = Move.from(move);
        int to = Move.to(move);
        if (from == to) {
            return false;
        }
        int piece = board.squares[from];
        if (piece == Board.EMPTY) {
            return false;
        }
        boolean white = board.whiteToMove;
        if ((piece > 0) != white) {
            return false;
        }
        int pType = Math.abs(piece);
        int promo = Move.promo(move);
        if (promo != 0 && (pType != Board.WP || promo < Board.WN || promo > Board.WQ)) {
            return false;
        }
        boolean isCap = Move.isCapture(move);
        boolean isEp = Move.isEnPassant(move);
        boolean isCastle = Move.isCastling(move);

        if (isCastle) {
            if (pType != Board.WK || isCap || isEp || promo != 0) {
                return false;
            }
            long allOcc = board.occ[2];
            if (white && from == 60) {
                if (to == 62) {
                    return (board.castlingRights & Board.WK_CASTLE) != 0
                            && (allOcc & ((1L << 61) | (1L << 62))) == 0L
                            && board.squares[63] == Board.WR
                            && !isSquareAttacked(board, 60, false)
                            && !isSquareAttacked(board, 61, false)
                            && !isSquareAttacked(board, 62, false);
                } else if (to == 58) {
                    return (board.castlingRights & Board.WQ_CASTLE) != 0
                            && (allOcc & ((1L << 59) | (1L << 58) | (1L << 57))) == 0L
                            && board.squares[56] == Board.WR
                            && !isSquareAttacked(board, 60, false)
                            && !isSquareAttacked(board, 59, false)
                            && !isSquareAttacked(board, 58, false);
                }
            } else if (!white && from == 4) {
                if (to == 6) {
                    return (board.castlingRights & Board.BK_CASTLE) != 0
                            && (allOcc & ((1L << 5) | (1L << 6))) == 0L
                            && board.squares[7] == Board.BR
                            && !isSquareAttacked(board, 4, true)
                            && !isSquareAttacked(board, 5, true)
                            && !isSquareAttacked(board, 6, true);
                } else if (to == 2) {
                    return (board.castlingRights & Board.BQ_CASTLE) != 0
                            && (allOcc & ((1L << 3) | (1L << 2) | (1L << 1))) == 0L
                            && board.squares[0] == Board.BR
                            && !isSquareAttacked(board, 4, true)
                            && !isSquareAttacked(board, 3, true)
                            && !isSquareAttacked(board, 2, true);
                }
            }
            return false;
        }

        int side = white ? 1 : 0;
        if (isEp) {
            if (pType != Board.WP || !isCap || promo != 0 || to != board.epSquare) {
                return false;
            }
            return (Attacks.PAWN_ATTACKS[side ^ 1][to] & (1L << from)) != 0L;
        }

        int captured = board.squares[to];
        if (isCap) {
            if (captured == Board.EMPTY || (captured > 0) == white || Math.abs(captured) == Board.WK) {
                return false;
            }
        } else {
            if (captured != Board.EMPTY) {
                return false;
            }
        }

        long toBit = 1L << to;
        if (pType == Board.WP) {
            int toRank = to >>> 3;
            boolean isBackRank = white ? (toRank == 0) : (toRank == 7);
            if (isBackRank != (promo != 0)) {
                return false;
            }
            if (isCap) {
                return (Attacks.PAWN_ATTACKS[side][from] & toBit) != 0L;
            }
            int dir = white ? -8 : 8;
            if (from + dir == to) {
                return true;
            }
            if (from + 2 * dir == to && promo == 0) {
                int fromRank = from >>> 3;
                boolean startRank = white ? (fromRank == 6) : (fromRank == 1);
                return startRank && board.squares[from + dir] == Board.EMPTY;
            }
            return false;
        }

        return switch (pType) {
            case Board.WN -> (Attacks.KNIGHT_ATTACKS[from] & toBit) != 0L;
            case Board.WB -> (Attacks.bishopAttacks(from, board.occ[2]) & toBit) != 0L;
            case Board.WR -> (Attacks.rookAttacks(from, board.occ[2]) & toBit) != 0L;
            case Board.WQ -> (Attacks.queenAttacks(from, board.occ[2]) & toBit) != 0L;
            case Board.WK -> (Attacks.KING_ATTACKS[from] & toBit) != 0L;
            default -> false;
        };
    }

    public static void makeMove(Board board, int move) {
        int ply = board.historyPly++;
        board.histKey[ply] = board.zobristKey;
        board.histPawnKey[ply] = board.pawnKey;
        board.histNonPawnW[ply] = board.nonPawnKey[1];
        board.histNonPawnB[ply] = board.nonPawnKey[0];
        board.histCastling[ply] = board.castlingRights;
        board.histEp[ply] = board.epSquare;
        board.histHalfMove[ply] = board.halfMoveClock;
        board.histNpm[ply] = board.nonPawnMaterial;

        int from = Move.from(move);
        int to = Move.to(move);
        int promo = Move.promo(move);
        boolean isEp = Move.isEnPassant(move);
        boolean isCastle = Move.isCastling(move);

        int piece = board.squares[from];
        int captured = board.squares[to];
        board.histCaptured[ply] = captured;

        int side = board.whiteToMove ? 1 : 0;
        long fromBit = 1L << from;
        long toBit = 1L << to;
        long h = board.zobristKey;
        long pk = board.pawnKey;
        long[] npk = board.nonPawnKey;

        if (board.epSquare != -1) {
            h ^= Zobrist.EP_FILE_KEYS[board.epSquare & 7];
        }
        h ^= Zobrist.CASTLING_KEYS[board.castlingRights];

        long fromKey = Zobrist.PIECE_KEYS[piece + 6][from];
        h ^= fromKey;
        if (Math.abs(piece) == Board.WP) pk ^= fromKey; else npk[side] ^= fromKey;
        board.squares[from] = Board.EMPTY;
        board.pieceBB[piece + 6] ^= fromBit;
        board.occ[side] ^= fromBit;
        board.occ[2] ^= fromBit;

        if (captured != Board.EMPTY) {
            long capKey = Zobrist.PIECE_KEYS[captured + 6][to];
            h ^= capKey;
            int capType = Math.abs(captured);
            if (capType == Board.WP) pk ^= capKey; else npk[side ^ 1] ^= capKey;
            board.pieceBB[captured + 6] ^= toBit;
            board.occ[side ^ 1] ^= toBit;
            board.occ[2] ^= toBit;
            if (capType >= Board.WN && capType <= Board.WQ) {
                board.nonPawnCount[side ^ 1]--;
                board.nonPawnMaterial -= NPM_VALUES[capType];
            }
        }

        int placedPiece = piece;
        if (promo != 0) {
            placedPiece = board.whiteToMove ? promo : -promo;
            board.nonPawnCount[side]++;
            board.nonPawnMaterial += NPM_VALUES[promo];
        }
        board.squares[to] = placedPiece;
        board.pieceBB[placedPiece + 6] ^= toBit;
        board.occ[side] ^= toBit;
        board.occ[2] ^= toBit;
        long toKey = Zobrist.PIECE_KEYS[placedPiece + 6][to];
        h ^= toKey;
        if (Math.abs(placedPiece) == Board.WP) pk ^= toKey; else npk[side] ^= toKey;

        if (piece == Board.WK) {
            board.kingSq[1] = to;
        } else if (piece == Board.BK) {
            board.kingSq[0] = to;
        }

        if (isEp) {
            int capSq = board.whiteToMove ? (to + 8) : (to - 8);
            long capBit = 1L << capSq;
            int epPawn = board.squares[capSq];
            long epKey = Zobrist.PIECE_KEYS[epPawn + 6][capSq];
            h ^= epKey;
            pk ^= epKey;
            board.squares[capSq] = Board.EMPTY;
            board.pieceBB[epPawn + 6] ^= capBit;
            board.occ[side ^ 1] ^= capBit;
            board.occ[2] ^= capBit;
        }

        if (isCastle) {
            int rookFrom = ((to & 7) == 6) ? (to + 1) : (to - 2);
            int rookTo = ((to & 7) == 6) ? (to - 1) : (to + 1);
            long rfBit = 1L << rookFrom;
            long rtBit = 1L << rookTo;
            long rMoveBits = rfBit | rtBit;
            int rook = board.squares[rookFrom];
            long rKeys = Zobrist.PIECE_KEYS[rook + 6][rookFrom] ^ Zobrist.PIECE_KEYS[rook + 6][rookTo];
            h ^= rKeys;
            npk[side] ^= rKeys;
            board.squares[rookFrom] = Board.EMPTY;
            board.squares[rookTo] = rook;
            board.pieceBB[rook + 6] ^= rMoveBits;
            board.occ[side] ^= rMoveBits;
            board.occ[2] ^= rMoveBits;
        }

        board.pawnKey = pk;

        board.epSquare = -1;
        if (Math.abs(piece) == 1 && Math.abs(to - from) == 16) {
            board.epSquare = (from + to) >>> 1;
            h ^= Zobrist.EP_FILE_KEYS[board.epSquare & 7];
        }

        board.castlingRights &= CASTLING_MASK[from] & CASTLING_MASK[to];
        h ^= Zobrist.CASTLING_KEYS[board.castlingRights];

        if (Math.abs(piece) == 1 || captured != Board.EMPTY || isEp) {
            board.halfMoveClock = 0;
        } else {
            board.halfMoveClock++;
        }

        if (!board.whiteToMove) {
            board.fullMoveNumber++;
        }

        board.whiteToMove = !board.whiteToMove;
        h ^= Zobrist.SIDE_KEY;
        board.zobristKey = h;
    }

    public static void unmakeMove(Board board, int move) {
        int ply = --board.historyPly;
        board.whiteToMove = !board.whiteToMove;
        if (!board.whiteToMove) {
            board.fullMoveNumber--;
        }

        int side = board.whiteToMove ? 1 : 0;
        int from = Move.from(move);
        int to = Move.to(move);
        int promo = Move.promo(move);
        boolean isEp = Move.isEnPassant(move);
        boolean isCastle = Move.isCastling(move);

        long fromBit = 1L << from;
        long toBit = 1L << to;

        int placedPiece = board.squares[to];
        int movedPiece = placedPiece;
        if (promo != 0) {
            board.nonPawnCount[side]--;
            movedPiece = board.whiteToMove ? Board.WP : Board.BP;
        }

        // Remove placed piece from 'to', restore movedPiece to 'from'
        board.pieceBB[placedPiece + 6] ^= toBit;
        board.pieceBB[movedPiece + 6] ^= fromBit;
        board.occ[side] ^= (fromBit | toBit);
        board.occ[2] ^= (fromBit | toBit);
        board.squares[from] = movedPiece;

        int captured = board.histCaptured[ply];
        board.squares[to] = captured;
        if (captured != Board.EMPTY) {
            board.pieceBB[captured + 6] ^= toBit;
            board.occ[side ^ 1] ^= toBit;
            board.occ[2] ^= toBit;
            int capType = Math.abs(captured);
            if (capType >= Board.WN && capType <= Board.WQ) {
                board.nonPawnCount[side ^ 1]++;
            }
        }

        if (movedPiece == Board.WK) {
            board.kingSq[1] = from;
        } else if (movedPiece == Board.BK) {
            board.kingSq[0] = from;
        }

        if (isEp) {
            int capSq = board.whiteToMove ? (to + 8) : (to - 8);
            long capBit = 1L << capSq;
            int epPawn = board.whiteToMove ? Board.BP : Board.WP;
            board.squares[capSq] = epPawn;
            board.pieceBB[epPawn + 6] ^= capBit;
            board.occ[side ^ 1] ^= capBit;
            board.occ[2] ^= capBit;
        }

        if (isCastle) {
            int rookFrom = ((to & 7) == 6) ? (to + 1) : (to - 2);
            int rookTo = ((to & 7) == 6) ? (to - 1) : (to + 1);
            long rMoveBits = (1L << rookFrom) | (1L << rookTo);
            int rook = board.squares[rookTo];
            board.squares[rookTo] = Board.EMPTY;
            board.squares[rookFrom] = rook;
            board.pieceBB[rook + 6] ^= rMoveBits;
            board.occ[side] ^= rMoveBits;
            board.occ[2] ^= rMoveBits;
        }

        board.castlingRights = board.histCastling[ply];
        board.epSquare = board.histEp[ply];
        board.halfMoveClock = board.histHalfMove[ply];
        board.nonPawnMaterial = board.histNpm[ply];
        board.zobristKey = board.histKey[ply];
        board.pawnKey = board.histPawnKey[ply];
        board.nonPawnKey[1] = board.histNonPawnW[ply];
        board.nonPawnKey[0] = board.histNonPawnB[ply];
    }

    public static void makeNullMove(Board board) {
        int ply = board.historyPly++;
        board.histKey[ply] = board.zobristKey;
        board.histCastling[ply] = board.castlingRights;
        board.histEp[ply] = board.epSquare;
        board.histHalfMove[ply] = board.halfMoveClock;
        board.histNpm[ply] = board.nonPawnMaterial;
        board.histCaptured[ply] = Board.EMPTY;

        if (board.epSquare != -1) {
            board.zobristKey ^= Zobrist.EP_FILE_KEYS[board.epSquare & 7];
            board.epSquare = -1;
        }
        board.halfMoveClock = 0;
        board.whiteToMove = !board.whiteToMove;
        board.zobristKey ^= Zobrist.SIDE_KEY;
    }

    public static void unmakeNullMove(Board board) {
        int ply = --board.historyPly;
        board.whiteToMove = !board.whiteToMove;
        board.epSquare = board.histEp[ply];
        board.halfMoveClock = board.histHalfMove[ply];
        board.nonPawnMaterial = board.histNpm[ply];
        board.zobristKey = board.histKey[ply];
    }

    public static boolean isKingInCheck(Board board, boolean whiteKing) {
        int kSq = board.kingSq[whiteKing ? 1 : 0];
        if (kSq < 0) {
            return false;
        }
        return isSquareAttacked(board, kSq, !whiteKing);
    }

    public static boolean isSquareAttacked(Board board, int sq, boolean byWhite) {
        long occ = board.occ[2];
        if (byWhite) {
            if ((Attacks.PAWN_ATTACKS[0][sq] & board.pieceBB[Board.WP + 6]) != 0L) return true;
            if ((Attacks.KNIGHT_ATTACKS[sq] & board.pieceBB[Board.WN + 6]) != 0L) return true;
            if ((Attacks.KING_ATTACKS[sq] & board.pieceBB[Board.WK + 6]) != 0L) return true;
            long queens = board.pieceBB[Board.WQ + 6];
            if ((Attacks.bishopAttacks(sq, occ) & (board.pieceBB[Board.WB + 6] | queens)) != 0L) return true;
            if ((Attacks.rookAttacks(sq, occ) & (board.pieceBB[Board.WR + 6] | queens)) != 0L) return true;
        } else {
            if ((Attacks.PAWN_ATTACKS[1][sq] & board.pieceBB[Board.BP + 6]) != 0L) return true;
            if ((Attacks.KNIGHT_ATTACKS[sq] & board.pieceBB[Board.BN + 6]) != 0L) return true;
            if ((Attacks.KING_ATTACKS[sq] & board.pieceBB[Board.BK + 6]) != 0L) return true;
            long queens = board.pieceBB[Board.BQ + 6];
            if ((Attacks.bishopAttacks(sq, occ) & (board.pieceBB[Board.BB + 6] | queens)) != 0L) return true;
            if ((Attacks.rookAttacks(sq, occ) & (board.pieceBB[Board.BR + 6] | queens)) != 0L) return true;
        }
        return false;
    }
}
