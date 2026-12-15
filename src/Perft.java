public class Perft {
    private static final int MAX_PERFT_DEPTH = 32;
    private static final int[][] MOVE_BUFFERS = new int[MAX_PERFT_DEPTH][256];

    public static long countNodes(Board board, int depth) {
        if (depth == 0) {
            return 1L;
        }

        int[] moves = MOVE_BUFFERS[depth];
        int count = MoveGenerator.generatePseudoLegalMoves(board, moves, 0);
        boolean side = board.whiteToMove;
        long nodes = 0L;

        for (int i = 0; i < count; i++) {
            int m = moves[i];
            MoveGenerator.makeMove(board, m);
            if (!MoveGenerator.isKingInCheck(board, side)) {
                if (depth == 1) {
                    nodes++;
                } else {
                    nodes += countNodes(board, depth - 1);
                }
            }
            MoveGenerator.unmakeMove(board, m);
        }
        return nodes;
    }

    public static long divide(Board board, int depth) {
        long startTime = System.nanoTime();
        int[] moves = new int[256];
        int count = MoveGenerator.generateLegalMoves(board, moves, 0);
        long total = 0L;

        for (int i = 0; i < count; i++) {
            int m = moves[i];
            long nodes;
            if (depth <= 1) {
                nodes = 1L;
            } else {
                MoveGenerator.makeMove(board, m);
                nodes = countNodes(board, depth - 1);
                MoveGenerator.unmakeMove(board, m);
            }
            System.out.println(Move.toUci(m) + ": " + nodes);
            total += nodes;
        }

        long elapsedMs = Math.max(1L, (System.nanoTime() - startTime) / 1_000_000L);
        System.out.printf("Total nodes: %d (%d ms)%n%n", total, elapsedMs);
        return total;
    }

    public static boolean runTest(String name, String fen, int depth, long expected) {
        Board board = new Board();
        board.loadFen(fen);

        long startTime = System.nanoTime();
        long actual = countNodes(board, depth);
        long elapsedMs = Math.max(1L, (System.nanoTime() - startTime) / 1_000_000L);
        long nps = (actual * 1000L) / elapsedMs;

        boolean hashOk = (board.zobristKey == Zobrist.computeHash(board)) && (board.historyPly == 0);
        boolean pass = (actual == expected) && hashOk;
        System.out.printf("[%s] %-22s | Depth %d | Expected: %10d | Actual: %10d | %4d ms | %d nps | HashOK: %b%n",
                pass ? "PASS" : "FAIL", name, depth, expected, actual, elapsedMs, nps, hashOk);
        return pass;
    }
}
