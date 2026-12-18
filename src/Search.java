public class Search {
    public static final int MATE_SCORE = 30000;
    public static final int MAX_DEPTH = 64;
    public static final int MATE_THRESHOLD = MATE_SCORE - MAX_DEPTH;
    private static final int INF = 50000;

    private static final int TT_MOVE_SCORE = 10_000_000;
    private static final int GOOD_CAP_BASE = 2_000_000;
    private static final int PROMO_BASE = 1_500_000;
    private static final int KILLER_1_SCORE = 900_000;
    private static final int KILLER_2_SCORE = 800_000;
    private static final int COUNTERMOVE_SCORE = 700_000;
    private static final int BAD_CAP_BASE = -500_000;
    private static final int MAX_HISTORY = 32_768;

    private static final int CORR_SIZE = 16_384;
    private static final int CORR_MASK = CORR_SIZE - 1;
    private static final int CORR_LIMIT = 16_384;

    private static final int MP_TT = 0;
    private static final int MP_CAP_INIT = 1;
    private static final int MP_GOOD_CAP = 2;
    private static final int MP_KILLER1 = 3;
    private static final int MP_KILLER2 = 4;
    private static final int MP_CM = 5;
    private static final int MP_QUIET_INIT = 6;
    private static final int MP_QUIET = 7;
    private static final int MP_BAD_CAP = 8;
    private static final int MP_DONE = 9;

    private static final int[] SEE_VALUES = {0, 100, 320, 330, 500, 900, 20000};
    private static final int LMR_SCALE = 1024;
    private static final int[][] LMR_TABLE = new int[64][64];

    static int tuneAspDelta = 24;
    static int tuneRfpMult = 83;
    static int tuneRazorMult = 163;
    static int tuneNmpBase = 5;
    static int tuneNmpDiv = 212;
    static int tuneProbCutMargin = 135;
    static int tuneProbCutImp = 63;
    static int tuneFutBase = 37;
    static int tuneFutMult = 78;
    static int tuneHistPruneMult = 2054;
    static int tuneSeeCapMult = 17;
    static int tuneSeeQuietMult = 34;
    static int tuneLmrBase = 82;
    static int tuneLmrDiv = 258;
    static int tuneHistLmrDiv = 8301;
    static int tuneDoubleExt = 32;
    static int tuneLmrCut = 807;
    static int tuneLmrTtpv = 1093;
    static int tuneLmrImp = 803;
    static int tuneLmrDeeper = 46;
    static int tuneMatBase = 653;
    static int tuneMatRange = 122;

    static {
        recomputeLmrTable();
    }

    private static void recomputeLmrTable() {
        double base = tuneLmrBase / 100.0;
        double div = Math.max(50, tuneLmrDiv) / 100.0;
        for (int d = 1; d < 64; d++) {
            for (int m = 1; m < 64; m++) {
                LMR_TABLE[d][m] = (int) Math.round((base + Math.log(d) * Math.log(m) / div) * LMR_SCALE);
            }
        }
    }

    public static void setTuneParam(String name, int val) {
        switch (name) {
            case "tuneaspdelta": tuneAspDelta = val; break;
            case "tunerfpmult": tuneRfpMult = val; break;
            case "tunerazormult": tuneRazorMult = val; break;
            case "tunenmpbase": tuneNmpBase = Math.max(1, val); break;
            case "tunenmpdiv": tuneNmpDiv = Math.max(20, val); break;
            case "tuneprobcutmargin": tuneProbCutMargin = val; break;
            case "tuneprobcutimp": tuneProbCutImp = val; break;
            case "tunefutbase": tuneFutBase = val; break;
            case "tunefutmult": tuneFutMult = val; break;
            case "tunehistprunemult": tuneHistPruneMult = val; break;
            case "tuneseecapmult": tuneSeeCapMult = val; break;
            case "tuneseequietmult": tuneSeeQuietMult = val; break;
            case "tunelmrbase": tuneLmrBase = val; recomputeLmrTable(); break;
            case "tunelmrdiv": tuneLmrDiv = Math.max(50, val); recomputeLmrTable(); break;
            case "tunehistlmrdiv": tuneHistLmrDiv = Math.max(512, val); break;
            case "tunedoubleext": tuneDoubleExt = val; break;
            case "tunelmrcut": tuneLmrCut = val; break;
            case "tunelmrttpv": tuneLmrTtpv = val; break;
            case "tunelmrimp": tuneLmrImp = val; break;
            case "tunelmrdeeper": tuneLmrDeeper = val; break;
            case "tunematbase": tuneMatBase = val; break;
            case "tunematrange": tuneMatRange = val; break;
        }
    }

    private static TranspositionTable tt;
    private static int hashMb = 64;
    private static int threadCount = 1;
    private static volatile boolean useNnue = true;

    private static volatile boolean stopRequested;
    private static volatile boolean aborted;
    private static long hardDeadlineNanos;
    private static long nodeLimit;

    private static SearchWorker[] workers;

    public interface SearchListener {
        void onDepthCompleted(int depth, int score, long nodes, long elapsedMs, int hashfull, String pvLine);
    }

    private static synchronized void ensureInit() {
        Nnue.initDefault();
        if (tt == null) {
            tt = new TranspositionTable(hashMb);
        }
        if (workers == null || workers.length != threadCount) {
            workers = new SearchWorker[threadCount];
            for (int i = 0; i < threadCount; i++) {
                workers[i] = new SearchWorker(i);
            }
        }
    }

    public static void setUseNnue(boolean enabled) {
        useNnue = enabled;
    }

    public static boolean isUseNnue() {
        return useNnue && Nnue.isLoaded();
    }

    public static void init() {
        ensureInit();
    }

    public static void requestStop() {
        stopRequested = true;
    }

    public static synchronized void resizeHash(int sizeMb) {
        hashMb = Math.max(1, Math.min(2048, sizeMb));
        if (tt != null) {
            tt.resize(hashMb);
        }
    }

    public static synchronized void setThreads(int threads) {
        threadCount = Math.max(1, Math.min(16, threads));
        workers = null;
    }

    public static synchronized void clearHash() {
        if (tt != null) {
            tt.clear();
        }
        if (workers != null) {
            for (SearchWorker w : workers) {
                w.clearHeuristics();
            }
        }
    }

    public static int findBestMove(Board board, int depth) {
        return findBestMove(board, depth, Long.MAX_VALUE / 4, Long.MAX_VALUE / 4, Long.MAX_VALUE / 4, false, null);
    }

    public static int findBestMove(
            Board board,
            int maxDepth,
            long softLimitMs,
            long hardLimitMs,
            long maxNodes,
            boolean infinite,
            SearchListener listener) {

        ensureInit();
        tt.newSearch();

        stopRequested = false;
        aborted = false;

        long startNanos = System.nanoTime();
        hardDeadlineNanos = (hardLimitMs >= Long.MAX_VALUE / 8)
                ? Long.MAX_VALUE
                : startNanos + hardLimitMs * 1_000_000L;
        nodeLimit = (maxNodes > 0 && maxNodes < Long.MAX_VALUE / 8) ? maxNodes : Long.MAX_VALUE;

        int clampedMaxDepth = Math.min(Math.max(1, maxDepth), MAX_DEPTH);

        SearchWorker mainWorker = workers[0];
        mainWorker.prepare(board);
        int rootCount = MoveGenerator.generateLegalMoves(mainWorker.board, mainWorker.moveBuffers[0], 0);
        if (rootCount == 0) {
            return Move.NONE;
        }

        Thread[] helperThreads = null;
        if (threadCount > 1) {
            helperThreads = new Thread[threadCount - 1];
            for (int t = 1; t < threadCount; t++) {
                final SearchWorker helper = workers[t];
                helper.prepare(board);
                final int startDepth = 1 + (t & 1);
                helperThreads[t - 1] = new Thread(
                        () -> helper.runHelper(clampedMaxDepth, startDepth),
                        "smp-worker-" + t);
                helperThreads[t - 1].start();
            }
        }

        int bestMove = mainWorker.runMain(
                clampedMaxDepth, rootCount, startNanos, softLimitMs, hardLimitMs, infinite, listener);

        aborted = true;
        if (helperThreads != null) {
            for (Thread ht : helperThreads) {
                try {
                    ht.join();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        return bestMove;
    }

    private static long totalNodes() {
        long total = 0L;
        for (SearchWorker w : workers) {
            total += w.nodes;
        }
        return total;
    }

    private static final class SearchWorker {
        final int id;
        Board board;
        long nodes;
        boolean allowAbort;

        final int[][] moveBuffers = new int[MAX_DEPTH + 4][256];
        final int[][] scoreBuffers = new int[MAX_DEPTH + 4][256];
        final int[][] badCapMoves = new int[MAX_DEPTH + 4][64];
        final int[][] badCapScores = new int[MAX_DEPTH + 4][64];
        final int[][] quietTried = new int[MAX_DEPTH + 4][256];
        final int[][] capTried = new int[MAX_DEPTH + 4][64];
        final long[] rootMoveNodes = new long[256];

        final int[] mpStage = new int[MAX_DEPTH + 4];
        final int[] mpCount = new int[MAX_DEPTH + 4];
        final int[] mpIdx = new int[MAX_DEPTH + 4];
        final int[] mpBadCount = new int[MAX_DEPTH + 4];
        final int[] mpBadIdx = new int[MAX_DEPTH + 4];
        final int[] mpTtMove = new int[MAX_DEPTH + 4];
        final int[] mpKiller1 = new int[MAX_DEPTH + 4];
        final int[] mpKiller2 = new int[MAX_DEPTH + 4];
        final int[] mpCm = new int[MAX_DEPTH + 4];
        final boolean[] mpCapsOnly = new boolean[MAX_DEPTH + 4];
        final boolean[] mpLastBadCap = new boolean[MAX_DEPTH + 4];

        final int[][] killers = new int[MAX_DEPTH + 4][2];
        final int[][][] history = new int[2][64][64];
        final int[][][] captHist = new int[13][64][7];
        final int[][][][] contHist = new int[13][64][13][64];
        final int[][] counterMoves = new int[13][64];

        final int[][] pawnCorr = new int[2][CORR_SIZE];
        final int[][][] nonPawnCorr = new int[2][2][CORR_SIZE];
        final int[][][] contCorr = new int[2][13][64];
        final int[][][] contCorr2 = new int[2][13][64];

        final int[] evalStack = new int[MAX_DEPTH + 4];
        final int[] moveStack = new int[MAX_DEPTH + 4];
        final int[] pieceStack = new int[MAX_DEPTH + 4];
        final int[] excludedStack = new int[MAX_DEPTH + 4];
        final int[] doubleExtStack = new int[MAX_DEPTH + 4];
        final int[] seeGain = new int[32];

        final int[][] pvTable = new int[MAX_DEPTH + 4][MAX_DEPTH + 4];
        final int[] pvLength = new int[MAX_DEPTH + 4];
        final int[] prevPv = new int[MAX_DEPTH + 4];
        int prevPvLength = 0;
        final Nnue.State nnue = new Nnue.State();

        SearchWorker(int id) {
            this.id = id;
        }

        void clearHeuristics() {
            for (int p = 0; p < killers.length; p++) {
                killers[p][0] = Move.NONE;
                killers[p][1] = Move.NONE;
            }
            for (int s = 0; s < 2; s++) {
                for (int f = 0; f < 64; f++) {
                    for (int t = 0; t < 64; t++) {
                        history[s][f][t] = 0;
                    }
                }
                for (int i = 0; i < CORR_SIZE; i++) {
                    pawnCorr[s][i] = 0;
                    nonPawnCorr[s][0][i] = 0;
                    nonPawnCorr[s][1][i] = 0;
                }
                for (int p = 0; p < 13; p++) {
                    for (int sq = 0; sq < 64; sq++) {
                        contCorr[s][p][sq] = 0;
                        contCorr2[s][p][sq] = 0;
                    }
                }
            }
            for (int a = 0; a < 13; a++) {
                for (int b = 0; b < 64; b++) {
                    counterMoves[a][b] = Move.NONE;
                    for (int t = 0; t < 7; t++) {
                        captHist[a][b][t] = 0;
                    }
                    for (int c = 0; c < 13; c++) {
                        for (int d = 0; d < 64; d++) {
                            contHist[a][b][c][d] = 0;
                        }
                    }
                }
            }
        }

        void prepare(Board src) {
            board = src.copy();
            if (useNnue && Nnue.isLoaded()) {
                nnue.reset(board);
            }
            nodes = 0L;
            prevPvLength = 0;
            allowAbort = false;

            for (int p = 0; p < killers.length; p++) {
                killers[p][0] = Move.NONE;
                killers[p][1] = Move.NONE;
                evalStack[p] = 0;
                moveStack[p] = Move.NONE;
                pieceStack[p] = 6;
                excludedStack[p] = Move.NONE;
                doubleExtStack[p] = 0;
            }
            for (int s = 0; s < 2; s++) {
                for (int f = 0; f < 64; f++) {
                    for (int t = 0; t < 64; t++) {
                        history[s][f][t] >>= 1;
                    }
                }
            }
            for (int a = 0; a < 13; a++) {
                for (int b = 0; b < 64; b++) {
                    for (int t = 0; t < 7; t++) {
                        captHist[a][b][t] >>= 1;
                    }
                }
            }
        }

        void runHelper(int maxDepth, int startDepth) {
            int rootCount = MoveGenerator.generateLegalMoves(board, moveBuffers[0], 0);
            if (rootCount == 0) return;
            allowAbort = true;
            int prevScore = 0;
            for (int d = startDepth; d <= maxDepth; d++) {
                if (stopRequested || aborted) break;
                int score = searchWithAspiration(d, rootCount, prevScore);
                if (stopRequested || aborted) break;
                prevScore = score;
            }
        }

        int runMain(
                int maxDepth,
                int rootCount,
                long startNanos,
                long softLimitMs,
                long hardLimitMs,
                boolean infinite,
                SearchListener listener) {

            int completedBestMove = moveBuffers[0][0];
            int completedBestScore = 0;
            int stabilityCount = 0;
            long effectiveSoftLimit = softLimitMs;
            boolean timed = !infinite && softLimitMs < hardLimitMs && softLimitMs < Long.MAX_VALUE / 8;

            for (int depth = 1; depth <= maxDepth; depth++) {
                if (depth > 1) {
                    long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
                    if (stopRequested || aborted || elapsedMs >= effectiveSoftLimit || totalNodes() >= nodeLimit) {
                        break;
                    }
                }

                allowAbort = (depth > 1);
                long nodesBeforeIter = nodes;
                int score = (depth < 4)
                        ? searchRoot(depth, rootCount, -INF, INF, completedBestMove)
                        : searchWithAspiration(depth, rootCount, completedBestScore);

                if (allowAbort && (stopRequested || aborted)) {
                    break;
                }

                int prevBestMove = completedBestMove;
                int prevBestScore = completedBestScore;

                if (pvLength[0] > 0) {
                    completedBestMove = pvTable[0][0];
                    prevPvLength = pvLength[0];
                    System.arraycopy(pvTable[0], 0, prevPv, 0, prevPvLength);
                } else {
                    prevPv[0] = completedBestMove;
                    prevPvLength = 1;
                }
                completedBestScore = score;

                if (timed && depth >= 5) {
                    long iterNodes = Math.max(1L, nodes - nodesBeforeIter);
                    long bestNodes = 0L;
                    int[] rootMoves = moveBuffers[0];
                    for (int i = 0; i < rootCount; i++) {
                        if (rootMoves[i] == completedBestMove) {
                            bestNodes = rootMoveNodes[i];
                            break;
                        }
                    }
                    double bestFrac = (double) bestNodes / (double) iterNodes;

                    if (completedBestMove == prevBestMove) {
                        stabilityCount++;
                    } else {
                        stabilityCount = 0;
                    }

                    double factor = 1.0;
                    if (completedBestMove != prevBestMove) {
                        factor *= 1.25;
                    } else if (stabilityCount >= 4 && bestFrac >= 0.82) {
                        factor *= 0.62;
                    } else if (stabilityCount >= 2 && bestFrac >= 0.70) {
                        factor *= 0.80;
                    }

                    if (completedBestScore <= prevBestScore - 25) {
                        factor *= 1.30;
                    } else if (completedBestScore >= prevBestScore + 40 && stabilityCount >= 2) {
                        factor *= 0.88;
                    }

                    effectiveSoftLimit = Math.min(hardLimitMs, Math.max(10L, (long) (softLimitMs * factor)));
                }

                if (listener != null) {
                    long elapsedMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
                    listener.onDepthCompleted(depth, completedBestScore, totalNodes(), elapsedMs, tt.hashfullPermill(), formatPv());
                }

                if (!infinite && Math.abs(completedBestScore) >= MATE_THRESHOLD) {
                    break;
                }
            }

            if (infinite && !stopRequested) {
                while (!stopRequested) {
                    try {
                        Thread.sleep(5L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }

            return completedBestMove;
        }

        private int searchWithAspiration(int depth, int rootCount, int prevScore) {
            int delta = tuneAspDelta + (id & 3) * 5;
            int alpha = Math.max(-INF, prevScore - delta);
            int beta = Math.min(INF, prevScore + delta);
            int hint = (prevPvLength > 0) ? prevPv[0] : moveBuffers[0][0];

            while (true) {
                int score = searchRoot(depth, rootCount, alpha, beta, hint);
                if (allowAbort && (stopRequested || aborted)) {
                    return 0;
                }
                if (score <= alpha) {
                    beta = (alpha + beta) / 2;
                    alpha = Math.max(-INF, alpha - delta);
                } else if (score >= beta) {
                    beta = Math.min(INF, beta + delta);
                } else {
                    return score;
                }
                delta += delta / 2;
                if (delta >= 400) {
                    alpha = -INF;
                    beta = INF;
                }
            }
        }

        private int searchRoot(int depth, int rootCount, int alpha, int beta, int bestHint) {
            int[] moves = moveBuffers[0];
            int[] scores = scoreBuffers[0];

            long ttData = tt.probe(board.zobristKey);
            int ttMove = (ttData != 0L) ? TranspositionTable.unpackMove(ttData) : bestHint;
            scoreRootMoves(moves, scores, rootCount, ttMove);

            for (int i = 0; i < rootCount; i++) {
                rootMoveNodes[i] = 0L;
            }

            pvLength[0] = 0;
            int bestScore = -INF;
            int bestMove = moves[0];
            int origAlpha = alpha;

            for (int i = 0; i < rootCount; i++) {
                int bestIdx = i;
                int bestOrderScore = scores[i];
                for (int j = i + 1; j < rootCount; j++) {
                    if (scores[j] > bestOrderScore) {
                        bestOrderScore = scores[j];
                        bestIdx = j;
                    }
                }
                if (bestIdx != i) {
                    int tmpM = moves[i]; moves[i] = moves[bestIdx]; moves[bestIdx] = tmpM;
                    int tmpS = scores[i]; scores[i] = scores[bestIdx]; scores[bestIdx] = tmpS;
                    long tmpN = rootMoveNodes[i]; rootMoveNodes[i] = rootMoveNodes[bestIdx]; rootMoveNodes[bestIdx] = tmpN;
                }

                int move = moves[i];
                moveStack[0] = move;
                pieceStack[0] = board.squares[Move.from(move)] + 6;

                long startNodes = nodes;
                if (useNnue && Nnue.isLoaded()) {
                    nnue.pushMove(board, move, 1);
                }
                MoveGenerator.makeMove(board, move);
                int score;
                if (i == 0) {
                    score = -negamax(depth - 1, -beta, -alpha, 1, true, false);
                } else {
                    score = -negamax(depth - 1, -alpha - 1, -alpha, 1, false, true);
                    if (!shouldReturnAborted() && score > alpha && score < beta) {
                        score = -negamax(depth - 1, -beta, -alpha, 1, true, false);
                    }
                }
                MoveGenerator.unmakeMove(board, move);
                rootMoveNodes[i] += (nodes - startNodes);

                if (shouldReturnAborted()) {
                    return 0;
                }

                if (score > bestScore) {
                    bestScore = score;
                    bestMove = move;
                    if (score > alpha) {
                        alpha = score;
                        updatePv(0, move);
                        if (alpha >= beta) {
                            break;
                        }
                    }
                }
            }

            int bound = (bestScore >= beta) ? TranspositionTable.BOUND_LOWER
                    : (bestScore > origAlpha ? TranspositionTable.BOUND_EXACT : TranspositionTable.BOUND_UPPER);
            tt.store(board.zobristKey, bestMove, bestScore, depth, bound, 0, true);
            return bestScore;
        }

        private void scoreRootMoves(int[] moves, int[] scores, int count, int ttMove) {
            int side = board.whiteToMove ? 1 : 0;
            for (int i = 0; i < count; i++) {
                int m = moves[i];
                if (m == ttMove) {
                    scores[i] = TT_MOVE_SCORE;
                } else if (Move.isCapture(m)) {
                    scores[i] = scoreCaptureMove(m);
                } else if (Move.promo(m) != 0) {
                    scores[i] = PROMO_BASE + Evaluator.pieceValue(Move.promo(m));
                } else {
                    scores[i] = history[side][Move.from(m)][Move.to(m)];
                }
            }
        }

        private int negamax(int depth, int alpha, int beta, int ply, boolean isPv, boolean cutNode) {
            if (ply < MAX_DEPTH) {
                pvLength[ply] = ply;
            }
            nodes++;
            if (checkStop()) {
                return 0;
            }

            if (ply >= MAX_DEPTH) {
                return correctStaticEval(board.whiteToMove ? 1 : 0, ply, evalStatic(ply));
            }

            if (board.isRepetition() || board.halfMoveClock >= 100) {
                return 0;
            }

            boolean inCheck = MoveGenerator.isKingInCheck(board, board.whiteToMove);
            if (depth <= 0 && !inCheck) {
                return quiescence(alpha, beta, ply, isPv);
            }

            int effectiveDepth = depth + (inCheck ? 1 : 0);
            if (effectiveDepth <= 0) {
                effectiveDepth = 1;
            }

            int excludedMove = excludedStack[ply];
            int origAlpha = alpha;
            int ttMove = Move.NONE;
            int ttScore = 0;
            int ttDepth = 0;
            int ttBound = TranspositionTable.BOUND_NONE;
            long ttData = (excludedMove == Move.NONE) ? tt.probe(board.zobristKey) : 0L;
            boolean ttPv = isPv;

            if (ttData != 0L) {
                ttMove = TranspositionTable.unpackMove(ttData);
                ttScore = TranspositionTable.unpackScore(ttData, ply);
                ttDepth = TranspositionTable.unpackDepth(ttData);
                ttBound = TranspositionTable.unpackBound(ttData);
                ttPv = ttPv || TranspositionTable.unpackPv(ttData);

                if (!isPv && ttDepth >= effectiveDepth) {
                    if (ttBound == TranspositionTable.BOUND_EXACT) {
                        return ttScore;
                    }
                    if (ttBound == TranspositionTable.BOUND_LOWER && ttScore >= beta) {
                        return ttScore;
                    }
                    if (ttBound == TranspositionTable.BOUND_UPPER && ttScore <= alpha) {
                        return ttScore;
                    }
                }
            }

            int sideIdx = board.whiteToMove ? 1 : 0;
            int rawEval = inCheck ? -INF : evalStatic(ply);
            int staticEval = inCheck ? -INF : correctStaticEval(sideIdx, ply, rawEval);
            evalStack[ply] = staticEval;
            int prevEval = (ply >= 2 && evalStack[ply - 2] != -INF) ? evalStack[ply - 2]
                    : ((ply >= 4 && evalStack[ply - 4] != -INF) ? evalStack[ply - 4] : -INF);
            boolean improving = !inCheck && prevEval != -INF && staticEval > prevEval;

            // 1. Reverse Futility Pruning (RFP)
            if (!isPv && !inCheck && excludedMove == Move.NONE && effectiveDepth <= 8) {
                int margin = tuneRfpMult * (effectiveDepth - (improving ? 1 : 0));
                if (staticEval - margin >= beta) {
                    return staticEval;
                }
            }

            // 2. Razoring
            if (!isPv && !inCheck && excludedMove == Move.NONE && effectiveDepth <= 2) {
                if (staticEval + tuneRazorMult * effectiveDepth <= alpha) {
                    int qScore = quiescence(alpha, beta, ply, false);
                    if (shouldReturnAborted()) return 0;
                    if (qScore <= alpha) {
                        return qScore;
                    }
                }
            }

            // 3. Null-Move Pruning (NMP)
            if (!isPv && !inCheck && excludedMove == Move.NONE
                    && effectiveDepth >= 3 && staticEval >= beta && board.nonPawnCount[sideIdx] > 0) {
                int r = tuneNmpBase + effectiveDepth / 5 + Math.min(3, (staticEval - beta) / tuneNmpDiv);
                int nDepth = Math.max(0, effectiveDepth - 1 - r);
                moveStack[ply] = Move.NONE;
                pieceStack[ply] = 6;
                doubleExtStack[ply + 1] = doubleExtStack[ply];
                if (useNnue && Nnue.isLoaded()) {
                    nnue.pushNull(ply + 1);
                }
                MoveGenerator.makeNullMove(board);
                int nullScore = -negamax(nDepth, -beta, -beta + 1, ply + 1, false, !cutNode);
                MoveGenerator.unmakeNullMove(board);
                if (shouldReturnAborted()) return 0;
                if (nullScore >= beta) {
                    if (effectiveDepth >= 14 && board.nonPawnCount[sideIdx] <= 2) {
                        int verScore = negamax(nDepth, beta - 1, beta, ply, false, false);
                        if (shouldReturnAborted()) return 0;
                        if (verScore >= beta) {
                            return (verScore >= MATE_THRESHOLD) ? beta : verScore;
                        }
                    } else {
                        return (nullScore >= MATE_THRESHOLD) ? beta : nullScore;
                    }
                }
            }

            // 4. ProbCut
            if (!isPv && !inCheck && excludedMove == Move.NONE
                    && effectiveDepth >= 5 && Math.abs(beta) < MATE_THRESHOLD - 100) {
                int probBeta = beta + tuneProbCutMargin - tuneProbCutImp * (improving ? 1 : 0);
                boolean skipProbCut = (ttData != 0L && ttDepth >= effectiveDepth - 3 && ttScore < probBeta
                        && (ttBound == TranspositionTable.BOUND_UPPER || ttBound == TranspositionTable.BOUND_EXACT));
                if (!skipProbCut) {
                    int[] pcMoves = moveBuffers[ply];
                    int[] pcScores = scoreBuffers[ply];
                    int pcCount = MoveGenerator.generatePseudoLegalCaptures(board, pcMoves, 0);
                    for (int i = 0; i < pcCount; i++) {
                        pcScores[i] = scoreCaptureMove(pcMoves[i]);
                    }
                    int pcSeeMin = Math.max(0, probBeta - staticEval);
                    boolean side = board.whiteToMove;
                    for (int i = 0; i < pcCount; i++) {
                        pickBestMove(pcMoves, pcScores, i, pcCount);
                        int m = pcMoves[i];
                        if (seeWorker(m) < pcSeeMin) {
                            continue;
                        }
                        int movedIdx = board.squares[Move.from(m)] + 6;
                        if (useNnue && Nnue.isLoaded()) {
                            nnue.pushMove(board, m, ply + 1);
                        }
                        MoveGenerator.makeMove(board, m);
                        if (MoveGenerator.isKingInCheck(board, side)) {
                            MoveGenerator.unmakeMove(board, m);
                            continue;
                        }
                        moveStack[ply] = m;
                        pieceStack[ply] = movedIdx;
                        doubleExtStack[ply + 1] = doubleExtStack[ply];
                        int pcScore = -quiescence(-probBeta, -probBeta + 1, ply + 1, false);
                        if (!shouldReturnAborted() && pcScore >= probBeta) {
                            pcScore = -negamax(effectiveDepth - 4, -probBeta, -probBeta + 1, ply + 1, false, !cutNode);
                        }
                        MoveGenerator.unmakeMove(board, m);
                        if (shouldReturnAborted()) return 0;
                        if (pcScore >= probBeta) {
                            tt.store(board.zobristKey, m, pcScore, effectiveDepth - 3, TranspositionTable.BOUND_LOWER, ply, ttPv);
                            return pcScore;
                        }
                    }
                }
            }

            // 5. Internal Iterative Reduction (IIR)
            if (effectiveDepth >= 4 && ttMove == Move.NONE && excludedMove == Move.NONE) {
                effectiveDepth--;
            }

            initMovePicker(ply, ttMove, false);

            int legalMoves = 0;
            int quietMovesSeen = 0;
            int quietTriedCount = 0;
            int capTriedCount = 0;
            int bestScore = -INF;
            int bestMove = Move.NONE;
            boolean side = board.whiteToMove;

            while (true) {
                int move = nextMove(ply, false);
                if (move == Move.NONE) {
                    break;
                }
                if (move == excludedMove) {
                    continue;
                }

                boolean isTactical = Move.isTactical(move);
                boolean isBadCap = mpLastBadCap[ply];

                // Pre-make pruning (LMP, Futility, History pruning, SEE pruning)
                if (!isPv && !inCheck && legalMoves > 0 && bestScore > -MATE_THRESHOLD) {
                    if (!isTactical) {
                        int lmpLimit = (3 + effectiveDepth * effectiveDepth) / (improving ? 1 : 2);
                        if (effectiveDepth <= 6 && quietMovesSeen >= lmpLimit) {
                            continue;
                        }
                        int qHist = getQuietHistory(sideIdx, ply, move);
                        if (effectiveDepth <= 5 && staticEval + tuneFutBase + tuneFutMult * effectiveDepth + qHist / 64 <= alpha) {
                            continue;
                        }
                        if (effectiveDepth <= 3 && qHist < -tuneHistPruneMult * effectiveDepth) {
                            continue;
                        }
                    }
                    if (effectiveDepth <= 6) {
                        int seeThresh = isTactical ? (-tuneSeeCapMult * effectiveDepth) : (-tuneSeeQuietMult * effectiveDepth);
                        if (seeWorker(move) < seeThresh) {
                            continue;
                        }
                    }
                }

                // Singular / Multi-Cut / Double / Negative Extension check for TT move
                int extension = 0;
                if (effectiveDepth >= 7
                        && ply > 0
                        && move == ttMove
                        && excludedMove == Move.NONE
                        && ttBound != TranspositionTable.BOUND_UPPER
                        && ttDepth >= effectiveDepth - 3
                        && Math.abs(ttScore) < MATE_THRESHOLD - 100) {
                    int sBeta = ttScore - 2 * effectiveDepth;
                    int sDepth = (effectiveDepth - 1) / 2;
                    excludedStack[ply] = move;
                    int sScore = negamax(sDepth, sBeta - 1, sBeta, ply, false, cutNode);
                    excludedStack[ply] = Move.NONE;
                    if (shouldReturnAborted()) return 0;

                    if (sScore < sBeta) {
                        extension = 1;
                        if (!isPv && doubleExtStack[ply] < 5 && sScore < sBeta - tuneDoubleExt && ply < MAX_DEPTH - 8) {
                            extension = 2;
                        }
                    } else if (sBeta >= beta) {
                        return sBeta; // Multi-Cut
                    } else if (ttScore >= beta) {
                        extension = -1; // Negative extension
                    }
                    // Singular sub-search shares moveBuffers[ply], so re-initialize staged picker after TT move
                    initMovePickerAfterTt(ply, ttMove);
                }

                int movedPieceIdx = board.squares[Move.from(move)] + 6;
                int capType = getCaptureType(move);
                if (useNnue && Nnue.isLoaded()) {
                    nnue.pushMove(board, move, ply + 1);
                }
                MoveGenerator.makeMove(board, move);
                if (MoveGenerator.isKingInCheck(board, side)) {
                    MoveGenerator.unmakeMove(board, move);
                    continue;
                }
                legalMoves++;
                if (!isTactical) {
                    quietMovesSeen++;
                }

                moveStack[ply] = move;
                pieceStack[ply] = movedPieceIdx;
                doubleExtStack[ply + 1] = doubleExtStack[ply] + (extension == 2 ? 1 : 0);

                int newDepth = Math.max(0, effectiveDepth - 1 + extension);
                int score;
                boolean givesCheck = MoveGenerator.isKingInCheck(board, !side);

                if (legalMoves == 1) {
                    score = -negamax(newDepth, -beta, -alpha, ply + 1, isPv, isPv ? false : !cutNode);
                } else {
                    int reduction = 0;
                    if (effectiveDepth >= 3 && legalMoves >= 3 && !inCheck) {
                        if (!isTactical) {
                            int r = LMR_TABLE[Math.min(63, effectiveDepth)][Math.min(63, legalMoves)];
                            if (!isPv) r += LMR_SCALE;
                            if (!improving) r += tuneLmrImp;
                            if (cutNode) r += tuneLmrCut;
                            if (ttPv) r -= tuneLmrTtpv;
                            if (givesCheck) r -= 800;
                            if (move == killers[ply][0] || move == killers[ply][1]) r -= 700;
                            r -= (getQuietHistory(sideIdx, ply, move) * LMR_SCALE) / tuneHistLmrDiv;
                            reduction = Math.max(0, Math.min(newDepth - 1, (r + (LMR_SCALE / 2)) >> 10));
                        } else if (isBadCap && !isPv && !givesCheck && effectiveDepth >= 4) {
                            reduction = 1;
                        }
                    }

                    score = -negamax(newDepth - reduction, -alpha - 1, -alpha, ply + 1, false, true);
                    if (!shouldReturnAborted() && reduction > 0 && score > alpha) {
                        int reDepth = newDepth + ((score > bestScore + tuneLmrDeeper && newDepth + 1 < MAX_DEPTH) ? 1 : 0);
                        score = -negamax(reDepth, -alpha - 1, -alpha, ply + 1, false, !cutNode);
                    }
                    if (isPv && !shouldReturnAborted() && score > alpha && score < beta) {
                        score = -negamax(newDepth, -beta, -alpha, ply + 1, true, false);
                    }
                }

                MoveGenerator.unmakeMove(board, move);

                if (shouldReturnAborted()) {
                    return 0;
                }

                if (score > bestScore) {
                    bestScore = score;
                    bestMove = move;
                    if (score > alpha) {
                        alpha = score;
                        if (isPv) {
                            updatePv(ply, move);
                        }
                        if (alpha >= beta) {
                            if (!isTactical) {
                                updateQuietHeuristics(sideIdx, ply, move, effectiveDepth, quietTriedCount);
                            } else {
                                updateCaptureHeuristics(ply, movedPieceIdx, Move.to(move), capType, effectiveDepth, capTriedCount);
                            }
                            break;
                        }
                    }
                }

                if (!isTactical) {
                    if (quietTriedCount < 256) {
                        quietTried[ply][quietTriedCount++] = move;
                    }
                } else {
                    if (capTriedCount < 64) {
                        capTried[ply][capTriedCount++] = move;
                    }
                }
            }

            if (legalMoves == 0) {
                if (excludedMove != Move.NONE) {
                    return alpha;
                }
                return inCheck ? (-MATE_SCORE + ply) : 0;
            }

            if (excludedMove == Move.NONE) {
                int bound = (bestScore >= beta) ? TranspositionTable.BOUND_LOWER
                        : (bestScore > origAlpha ? TranspositionTable.BOUND_EXACT : TranspositionTable.BOUND_UPPER);
                tt.store(board.zobristKey, bestMove, bestScore, effectiveDepth, bound, ply, ttPv);

                if (!inCheck
                        && Math.abs(bestScore) < MATE_THRESHOLD - 100
                        && (bestMove == Move.NONE || !Move.isTactical(bestMove))
                        && (bound == TranspositionTable.BOUND_EXACT
                                || (bound == TranspositionTable.BOUND_LOWER && bestScore > staticEval)
                                || (bound == TranspositionTable.BOUND_UPPER && bestScore < staticEval))) {
                    updateCorrHist(sideIdx, ply, effectiveDepth, bestScore - staticEval);
                }
            }
            return bestScore;
        }

        private int quiescence(int alpha, int beta, int ply, boolean isPv) {
            nodes++;
            if (checkStop()) {
                return 0;
            }

            if (board.isRepetition() || board.halfMoveClock >= 100) {
                return 0;
            }

            if (ply >= MAX_DEPTH) {
                return correctStaticEval(board.whiteToMove ? 1 : 0, ply, evalStatic(ply));
            }

            boolean inCheck = MoveGenerator.isKingInCheck(board, board.whiteToMove);
            long ttData = tt.probe(board.zobristKey);
            int ttMove = Move.NONE;
            boolean ttPv = isPv;
            if (ttData != 0L) {
                ttMove = TranspositionTable.unpackMove(ttData);
                int ttScore = TranspositionTable.unpackScore(ttData, ply);
                int ttBound = TranspositionTable.unpackBound(ttData);
                ttPv = ttPv || TranspositionTable.unpackPv(ttData);
                if (!isPv) {
                    if (ttBound == TranspositionTable.BOUND_EXACT) {
                        return ttScore;
                    }
                    if (ttBound == TranspositionTable.BOUND_LOWER && ttScore >= beta) {
                        return ttScore;
                    }
                    if (ttBound == TranspositionTable.BOUND_UPPER && ttScore <= alpha) {
                        return ttScore;
                    }
                }
            }

            int sideIdx = board.whiteToMove ? 1 : 0;
            int standPat = 0;
            int bestScore;
            int origAlpha = alpha;

            if (inCheck) {
                bestScore = -INF;
            } else {
                standPat = correctStaticEval(sideIdx, ply, evalStatic(ply));
                if (standPat >= beta) {
                    return standPat;
                }
                if (standPat > alpha) {
                    alpha = standPat;
                }
                bestScore = standPat;
            }

            initMovePicker(ply, ttMove, !inCheck);

            boolean side = board.whiteToMove;
            int legalMoves = 0;
            int bestMove = Move.NONE;

            while (true) {
                int move = nextMove(ply, !inCheck);
                if (move == Move.NONE) {
                    break;
                }

                if (!inCheck && Move.promo(move) == 0) {
                    int victim = board.squares[Move.to(move)];
                    int gain = (victim != Board.EMPTY) ? Evaluator.pieceValue(victim) : Evaluator.PAWN;
                    if (standPat + gain + 200 < alpha) {
                        continue;
                    }
                    if (seeWorker(move) < 0) {
                        continue;
                    }
                }

                if (useNnue && Nnue.isLoaded()) {
                    nnue.pushMove(board, move, ply + 1);
                }
                MoveGenerator.makeMove(board, move);
                if (MoveGenerator.isKingInCheck(board, side)) {
                    MoveGenerator.unmakeMove(board, move);
                    continue;
                }
                legalMoves++;
                moveStack[ply] = move;
                pieceStack[ply] = board.squares[Move.from(move)] + 6;

                int score = -quiescence(-beta, -alpha, ply + 1, isPv);
                MoveGenerator.unmakeMove(board, move);

                if (shouldReturnAborted()) {
                    return 0;
                }

                if (score > bestScore) {
                    bestScore = score;
                    bestMove = move;
                    if (score > alpha) {
                        alpha = score;
                        if (alpha >= beta) {
                            break;
                        }
                    }
                }
            }

            if (inCheck && legalMoves == 0) {
                return -MATE_SCORE + ply;
            }
            int bound = (bestScore >= beta) ? TranspositionTable.BOUND_LOWER
                    : (bestScore > origAlpha ? TranspositionTable.BOUND_EXACT : TranspositionTable.BOUND_UPPER);
            tt.store(board.zobristKey, bestMove, bestScore, 0, bound, ply, ttPv);
            return bestScore;
        }

        private void initMovePicker(int ply, int ttMove, boolean capturesOnly) {
            mpTtMove[ply] = ttMove;
            mpCapsOnly[ply] = capturesOnly;
            mpCount[ply] = 0;
            mpIdx[ply] = 0;
            mpBadCount[ply] = 0;
            mpBadIdx[ply] = 0;

            if (!capturesOnly) {
                mpKiller1[ply] = killers[ply][0];
                mpKiller2[ply] = killers[ply][1];
                mpCm[ply] = (ply > 0 && moveStack[ply - 1] != Move.NONE)
                        ? counterMoves[pieceStack[ply - 1]][Move.to(moveStack[ply - 1])]
                        : Move.NONE;
            } else {
                mpKiller1[ply] = Move.NONE;
                mpKiller2[ply] = Move.NONE;
                mpCm[ply] = Move.NONE;
            }
            mpStage[ply] = MP_TT;
            mpLastBadCap[ply] = false;
        }

        private void initMovePickerAfterTt(int ply, int ttMove) {
            mpTtMove[ply] = ttMove;
            mpCapsOnly[ply] = false;
            mpCount[ply] = 0;
            mpIdx[ply] = 0;
            mpBadCount[ply] = 0;
            mpBadIdx[ply] = 0;
            mpStage[ply] = MP_CAP_INIT;
        }

        private int nextMove(int ply, boolean capturesOnly) {
            int[] moves = moveBuffers[ply];
            int[] scores = scoreBuffers[ply];
            mpLastBadCap[ply] = false;

            while (true) {
                switch (mpStage[ply]) {
                    case MP_TT -> {
                        mpStage[ply] = MP_CAP_INIT;
                        int ttM = mpTtMove[ply];
                        if (ttM != Move.NONE
                                && (!capturesOnly || Move.isTactical(ttM))
                                && MoveGenerator.isPseudoLegal(board, ttM)) {
                            return ttM;
                        }
                        mpTtMove[ply] = Move.NONE;
                    }
                    case MP_CAP_INIT -> {
                        int rawCount = MoveGenerator.generatePseudoLegalCaptures(board, moves, 0);
                        int goodCount = 0;
                        int badCount = 0;
                        int ttM = mpTtMove[ply];
                        for (int i = 0; i < rawCount; i++) {
                            int m = moves[i];
                            if (m == ttM) {
                                continue;
                            }
                            int capScore = scoreCaptureMove(m);
                            if (Move.promo(m) != 0 || seeWorker(m) >= 0) {
                                moves[goodCount] = m;
                                scores[goodCount] = GOOD_CAP_BASE + capScore;
                                goodCount++;
                            } else if (!capturesOnly && badCount < 64) {
                                badCapMoves[ply][badCount] = m;
                                badCapScores[ply][badCount] = BAD_CAP_BASE + capScore;
                                badCount++;
                            }
                        }
                        mpCount[ply] = goodCount;
                        mpIdx[ply] = 0;
                        mpBadCount[ply] = badCount;
                        mpBadIdx[ply] = 0;
                        mpStage[ply] = MP_GOOD_CAP;
                    }
                    case MP_GOOD_CAP -> {
                        if (mpIdx[ply] < mpCount[ply]) {
                            int idx = mpIdx[ply]++;
                            pickBestMove(moves, scores, idx, mpCount[ply]);
                            return moves[idx];
                        }
                        mpStage[ply] = capturesOnly ? MP_DONE : MP_KILLER1;
                    }
                    case MP_KILLER1 -> {
                        mpStage[ply] = MP_KILLER2;
                        int k1 = mpKiller1[ply];
                        if (k1 != Move.NONE && k1 != mpTtMove[ply] && !Move.isTactical(k1)
                                && MoveGenerator.isPseudoLegal(board, k1)) {
                            return k1;
                        }
                        mpKiller1[ply] = Move.NONE;
                    }
                    case MP_KILLER2 -> {
                        mpStage[ply] = MP_CM;
                        int k2 = mpKiller2[ply];
                        if (k2 != Move.NONE && k2 != mpTtMove[ply] && k2 != mpKiller1[ply] && !Move.isTactical(k2)
                                && MoveGenerator.isPseudoLegal(board, k2)) {
                            return k2;
                        }
                        mpKiller2[ply] = Move.NONE;
                    }
                    case MP_CM -> {
                        mpStage[ply] = MP_QUIET_INIT;
                        int cm = mpCm[ply];
                        if (cm != Move.NONE && cm != mpTtMove[ply] && cm != mpKiller1[ply] && cm != mpKiller2[ply]
                                && !Move.isTactical(cm) && MoveGenerator.isPseudoLegal(board, cm)) {
                            return cm;
                        }
                        mpCm[ply] = Move.NONE;
                    }
                    case MP_QUIET_INIT -> {
                        int rawQ = MoveGenerator.generatePseudoLegalQuiets(board, moves, 0);
                        int side = board.whiteToMove ? 1 : 0;
                        int ttM = mpTtMove[ply];
                        int k1 = mpKiller1[ply];
                        int k2 = mpKiller2[ply];
                        int cm = mpCm[ply];
                        int qCount = 0;
                        for (int i = 0; i < rawQ; i++) {
                            int m = moves[i];
                            if (m == ttM || m == k1 || m == k2 || m == cm) {
                                continue;
                            }
                            moves[qCount] = m;
                            scores[qCount] = getQuietHistory(side, ply, m);
                            qCount++;
                        }
                        mpCount[ply] = qCount;
                        mpIdx[ply] = 0;
                        mpStage[ply] = MP_QUIET;
                    }
                    case MP_QUIET -> {
                        if (mpIdx[ply] < mpCount[ply]) {
                            int idx = mpIdx[ply]++;
                            pickBestMove(moves, scores, idx, mpCount[ply]);
                            return moves[idx];
                        }
                        mpStage[ply] = MP_BAD_CAP;
                    }
                    case MP_BAD_CAP -> {
                        if (mpBadIdx[ply] < mpBadCount[ply]) {
                            int idx = mpBadIdx[ply]++;
                            pickBestMove(badCapMoves[ply], badCapScores[ply], idx, mpBadCount[ply]);
                            mpLastBadCap[ply] = true;
                            return badCapMoves[ply][idx];
                        }
                        mpStage[ply] = MP_DONE;
                    }
                    default -> {
                        return Move.NONE;
                    }
                }
            }
        }

        private int scoreCaptureMove(int move) {
            int from = Move.from(move);
            int to = Move.to(move);
            int attacker = board.squares[from];
            int capType = getCaptureType(move);
            int victimVal = (capType != 0) ? SEE_VALUES[capType] : 0;
            int mvvLva = 10 * victimVal - SEE_VALUES[Math.abs(attacker)];
            int ch = captHist[attacker + 6][to][capType];
            int promoBonus = (Move.promo(move) != 0) ? (PROMO_BASE + Evaluator.pieceValue(Move.promo(move))) : 0;
            return mvvLva + ch / 4 + promoBonus;
        }

        private int getCaptureType(int move) {
            if (Move.isEnPassant(move)) {
                return Board.WP;
            }
            return Math.abs(board.squares[Move.to(move)]);
        }

        private int getQuietHistory(int side, int ply, int move) {
            int from = Move.from(move);
            int to = Move.to(move);
            int curPieceIdx = board.squares[from] + 6;
            int h = history[side][from][to];
            if (ply > 0 && moveStack[ply - 1] != Move.NONE) {
                h += contHist[pieceStack[ply - 1]][Move.to(moveStack[ply - 1])][curPieceIdx][to];
            }
            if (ply > 1 && moveStack[ply - 2] != Move.NONE) {
                h += contHist[pieceStack[ply - 2]][Move.to(moveStack[ply - 2])][curPieceIdx][to];
            }
            if (ply > 2 && moveStack[ply - 3] != Move.NONE) {
                h += contHist[pieceStack[ply - 3]][Move.to(moveStack[ply - 3])][curPieceIdx][to] / 2;
            }
            if (ply > 3 && moveStack[ply - 4] != Move.NONE) {
                h += contHist[pieceStack[ply - 4]][Move.to(moveStack[ply - 4])][curPieceIdx][to] / 2;
            }
            return h;
        }

        private void updateQuietHeuristics(int side, int ply, int move, int depth, int triedCount) {
            if (killers[ply][0] != move) {
                killers[ply][1] = killers[ply][0];
                killers[ply][0] = move;
            }
            if (ply > 0 && moveStack[ply - 1] != Move.NONE) {
                counterMoves[pieceStack[ply - 1]][Move.to(moveStack[ply - 1])] = move;
            }
            int bonus = Math.min(depth * depth * 16 + depth * 32, 2048);
            applyQuietStat(side, ply, move, bonus);

            int malus = -bonus;
            for (int i = 0; i < triedCount; i++) {
                int m = quietTried[ply][i];
                if (m != move) {
                    applyQuietStat(side, ply, m, malus);
                }
            }
        }

        private void applyQuietStat(int side, int ply, int move, int delta) {
            int from = Move.from(move);
            int to = Move.to(move);
            int curPieceIdx = board.squares[from] + 6;

            int h = history[side][from][to];
            history[side][from][to] = h + delta - h * Math.abs(delta) / MAX_HISTORY;

            if (ply > 0 && moveStack[ply - 1] != Move.NONE) {
                int p1 = pieceStack[ply - 1];
                int t1 = Move.to(moveStack[ply - 1]);
                int ch1 = contHist[p1][t1][curPieceIdx][to];
                contHist[p1][t1][curPieceIdx][to] = ch1 + delta - ch1 * Math.abs(delta) / MAX_HISTORY;
            }
            if (ply > 1 && moveStack[ply - 2] != Move.NONE) {
                int p2 = pieceStack[ply - 2];
                int t2 = Move.to(moveStack[ply - 2]);
                int ch2 = contHist[p2][t2][curPieceIdx][to];
                contHist[p2][t2][curPieceIdx][to] = ch2 + delta - ch2 * Math.abs(delta) / MAX_HISTORY;
            }
            if (ply > 2 && moveStack[ply - 3] != Move.NONE) {
                int p3 = pieceStack[ply - 3];
                int t3 = Move.to(moveStack[ply - 3]);
                int ch3 = contHist[p3][t3][curPieceIdx][to];
                contHist[p3][t3][curPieceIdx][to] = ch3 + delta / 2 - ch3 * Math.abs(delta / 2) / MAX_HISTORY;
            }
            if (ply > 3 && moveStack[ply - 4] != Move.NONE) {
                int p4 = pieceStack[ply - 4];
                int t4 = Move.to(moveStack[ply - 4]);
                int ch4 = contHist[p4][t4][curPieceIdx][to];
                contHist[p4][t4][curPieceIdx][to] = ch4 + delta / 2 - ch4 * Math.abs(delta / 2) / MAX_HISTORY;
            }
        }

        private void updateCaptureHeuristics(int ply, int movedPieceIdx, int to, int capType, int depth, int triedCount) {
            int bonus = Math.min(depth * depth * 16 + depth * 32, 2048);
            int ch = captHist[movedPieceIdx][to][capType];
            captHist[movedPieceIdx][to][capType] = ch + bonus - ch * bonus / MAX_HISTORY;

            for (int i = 0; i < triedCount; i++) {
                int m = capTried[ply][i];
                int pIdx = board.squares[Move.from(m)] + 6;
                int mTo = Move.to(m);
                int cType = getCaptureType(m);
                if (pIdx != movedPieceIdx || mTo != to || cType != capType) {
                    int prev = captHist[pIdx][mTo][cType];
                    captHist[pIdx][mTo][cType] = prev - bonus - prev * bonus / MAX_HISTORY;
                }
            }
        }

        private int evalStatic(int ply) {
            if (useNnue && Nnue.isLoaded()) {
                int val = nnue.evaluate(board, ply);
                int npm = Long.bitCount(board.pieceBB[Board.WN + 6] | board.pieceBB[Board.BN + 6]) * 320
                        + Long.bitCount(board.pieceBB[Board.WB + 6] | board.pieceBB[Board.BB + 6]) * 330
                        + Long.bitCount(board.pieceBB[Board.WR + 6] | board.pieceBB[Board.BR + 6]) * 500
                        + Long.bitCount(board.pieceBB[Board.WQ + 6] | board.pieceBB[Board.BQ + 6]) * 900;
                int matScale = tuneMatBase + (Math.min(6400, npm) * tuneMatRange) / 6400;
                val = (val * matScale) >> 10;
                if (board.halfMoveClock >= 20) {
                    val = (val * (200 - board.halfMoveClock)) / 200;
                }
                return val;
            }
            return Evaluator.evaluate(board);
        }

        private int correctStaticEval(int side, int ply, int rawEval) {
            int corr = pawnCorr[side][(int) (board.pawnKey & CORR_MASK)]
                    + nonPawnCorr[side][0][(int) (board.nonPawnKey[0] & CORR_MASK)]
                    + nonPawnCorr[side][1][(int) (board.nonPawnKey[1] & CORR_MASK)];
            if (ply > 0 && moveStack[ply - 1] != Move.NONE) {
                corr += contCorr[side][pieceStack[ply - 1]][Move.to(moveStack[ply - 1])];
            }
            if (ply > 1 && moveStack[ply - 2] != Move.NONE) {
                corr += contCorr2[side][pieceStack[ply - 2]][Move.to(moveStack[ply - 2])] / 2;
            }
            int adjusted = rawEval + (corr >> 8);
            if (adjusted >= MATE_THRESHOLD) return MATE_THRESHOLD - 1;
            if (adjusted <= -MATE_THRESHOLD) return -MATE_THRESHOLD + 1;
            return adjusted;
        }

        private void updateCorrHist(int side, int ply, int depth, int diff) {
            int scaled = Math.max(-256, Math.min(256, diff)) * 64;
            int weight = Math.min(depth + 1, 16);

            int pIdx = (int) (board.pawnKey & CORR_MASK);
            pawnCorr[side][pIdx] = clampCorr((pawnCorr[side][pIdx] * (256 - weight) + scaled * weight) / 256);

            int np0 = (int) (board.nonPawnKey[0] & CORR_MASK);
            nonPawnCorr[side][0][np0] = clampCorr((nonPawnCorr[side][0][np0] * (256 - weight) + scaled * weight) / 256);

            int np1 = (int) (board.nonPawnKey[1] & CORR_MASK);
            nonPawnCorr[side][1][np1] = clampCorr((nonPawnCorr[side][1][np1] * (256 - weight) + scaled * weight) / 256);

            if (ply > 0 && moveStack[ply - 1] != Move.NONE) {
                int pp = pieceStack[ply - 1];
                int pt = Move.to(moveStack[ply - 1]);
                contCorr[side][pp][pt] = clampCorr((contCorr[side][pp][pt] * (256 - weight) + scaled * weight) / 256);
            }
            if (ply > 1 && moveStack[ply - 2] != Move.NONE) {
                int pp2 = pieceStack[ply - 2];
                int pt2 = Move.to(moveStack[ply - 2]);
                contCorr2[side][pp2][pt2] = clampCorr((contCorr2[side][pp2][pt2] * (256 - weight) + scaled * weight) / 256);
            }
        }

        private int seeWorker(int move) {
            return seeWithBuf(board, move, seeGain);
        }

        private static int clampCorr(int v) {
            if (v > CORR_LIMIT) return CORR_LIMIT;
            if (v < -CORR_LIMIT) return -CORR_LIMIT;
            return v;
        }

        private void pickBestMove(int[] moves, int[] scores, int index, int count) {
            int bestIdx = index;
            int bestScore = scores[index];
            for (int j = index + 1; j < count; j++) {
                if (scores[j] > bestScore) {
                    bestScore = scores[j];
                    bestIdx = j;
                }
            }
            if (bestIdx != index) {
                int tmpMove = moves[index];
                moves[index] = moves[bestIdx];
                moves[bestIdx] = tmpMove;

                int tmpScore = scores[index];
                scores[index] = scores[bestIdx];
                scores[bestIdx] = tmpScore;
            }
        }

        private void updatePv(int ply, int bestMove) {
            pvTable[ply][ply] = bestMove;
            int childLen = (ply + 1 < MAX_DEPTH) ? pvLength[ply + 1] : ply + 1;
            for (int nextPly = ply + 1; nextPly < childLen; nextPly++) {
                pvTable[ply][nextPly] = pvTable[ply + 1][nextPly];
            }
            pvLength[ply] = Math.max(ply + 1, childLen);
        }

        private String formatPv() {
            int len = Math.max(1, prevPvLength);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < len; i++) {
                if (i > 0) sb.append(' ');
                sb.append(Move.toUci(prevPv[i]));
            }
            return sb.toString();
        }

        private boolean checkStop() {
            if (!allowAbort) {
                return false;
            }
            if (stopRequested || aborted) {
                return true;
            }
            if (id == 0 && (nodes & 1023L) == 0L) {
                if (totalNodes() >= nodeLimit || System.nanoTime() >= hardDeadlineNanos) {
                    aborted = true;
                    return true;
                }
            }
            return false;
        }

        private boolean shouldReturnAborted() {
            return allowAbort && (stopRequested || aborted);
        }
    }

    public static int see(Board board, int move) {
        return seeWithBuf(board, move, new int[32]);
    }

    private static int seeWithBuf(Board board, int move, int[] gain) {
        int from = Move.from(move);
        int to = Move.to(move);
        int promo = Move.promo(move);
        boolean isEp = Move.isEnPassant(move);

        int d = 0;

        int nextVictim = promo != 0 ? promo : Math.abs(board.squares[from]);
        int captured = board.squares[to];
        gain[0] = isEp ? SEE_VALUES[Board.WP] : SEE_VALUES[Math.abs(captured)];
        if (promo != 0) {
            gain[0] += SEE_VALUES[promo] - SEE_VALUES[Board.WP];
        }

        long occ = board.occ[2] ^ (1L << from);
        if (isEp) {
            int epCapSq = board.whiteToMove ? (to + 8) : (to - 8);
            occ ^= (1L << epCapSq);
        }
        occ |= (1L << to);

        long queens = board.pieceBB[Board.WQ + 6] | board.pieceBB[Board.BQ + 6];
        long diagSliders = board.pieceBB[Board.WB + 6] | board.pieceBB[Board.BB + 6] | queens;
        long orthSliders = board.pieceBB[Board.WR + 6] | board.pieceBB[Board.BR + 6] | queens;

        long attackers = Attacks.attackersTo(board, to, occ) & occ;
        boolean sideToMove = !board.whiteToMove;

        while (true) {
            d++;
            gain[d] = SEE_VALUES[nextVictim] - gain[d - 1];
            if (Math.max(-gain[d - 1], gain[d]) < 0) {
                break;
            }

            long sideOcc = board.occ[sideToMove ? 1 : 0];
            long stmAttackers = attackers & sideOcc;
            if (stmAttackers == 0L) {
                break;
            }

            int lvaType = 0;
            long lvaBB = 0L;
            int sign = sideToMove ? 1 : -1;
            for (int type = Board.WP; type <= Board.WK; type++) {
                long bb = stmAttackers & board.pieceBB[(type * sign) + 6];
                if (bb != 0L) {
                    lvaType = type;
                    lvaBB = bb & -bb;
                    break;
                }
            }
            if (lvaBB == 0L) {
                break;
            }

            nextVictim = lvaType;
            occ ^= lvaBB;
            attackers ^= lvaBB;

            if (lvaType == Board.WP || lvaType == Board.WB || lvaType == Board.WQ) {
                attackers |= Attacks.bishopAttacks(to, occ) & diagSliders;
            }
            if (lvaType == Board.WR || lvaType == Board.WQ) {
                attackers |= Attacks.rookAttacks(to, occ) & orthSliders;
            }
            attackers &= occ;
            sideToMove = !sideToMove;
        }

        while (--d > 0) {
            gain[d - 1] = -Math.max(-gain[d - 1], gain[d]);
        }
        return gain[0];
    }
}
