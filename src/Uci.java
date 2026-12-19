import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Uci {
    private static final String ENGINE_NAME = "ANVYRX v3.4.1";
    private static final String ENGINE_AUTHOR = "Anirudh";
    private static final int DEFAULT_DEPTH = 6;
    private static final long MOVE_OVERHEAD_MS = 50L;

    private Board board = new Board();
    private Thread searchThread;

    public void loop() throws IOException {
        Search.init();
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        String line;

        while ((line = reader.readLine()) != null) {
            if (!line.isEmpty() && line.charAt(0) == '\uFEFF') {
                line = line.substring(1);
            }
            line = line.trim();
            if (line.isEmpty()) {
                continue;
            }

            if (line.equals("uci")) {
                System.out.println("id name " + ENGINE_NAME);
                System.out.println("id author " + ENGINE_AUTHOR);
                System.out.println("option name Hash type spin default 64 min 1 max 2048");
                System.out.println("option name Threads type spin default 1 min 1 max 16");
                System.out.println("option name EvalFile type string default anvyrx.nnue");
                System.out.println("option name UseNNUE type check default true");
                System.out.println("option name OwnBook type check default false");
                System.out.println("option name BookFile type string default ");
                System.out.println("option name Clear Hash type button");
                System.out.println("uciok");
                System.out.flush();
            } else if (line.equals("isready")) {
                System.out.println("readyok");
                System.out.flush();
            } else if (line.equals("ucinewgame")) {
                stopSearchAndWait();
                Search.clearHash();
                board = new Board();
            } else if (line.startsWith("setoption")) {
                stopSearchAndWait();
                handleSetOption(line);
            } else if (line.startsWith("position")) {
                stopSearchAndWait();
                handlePosition(line);
            } else if (line.startsWith("go")) {
                stopSearchAndWait();
                handleGo(line);
            } else if (line.equals("stop")) {
                Search.requestStop();
            } else if (line.equals("quit")) {
                stopSearchAndWait();
                break;
            }
        }
    }

    private void stopSearchAndWait() {
        if (searchThread != null && searchThread.isAlive()) {
            Search.requestStop();
            try {
                searchThread.join();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void handleSetOption(String line) {
        String lower = line.toLowerCase();
        if (lower.contains("name clear hash")) {
            Search.clearHash();
            return;
        }
        int valIdx = lower.lastIndexOf("value");
        if (valIdx < 0) {
            return;
        }
        String valStr = line.substring(valIdx + 5).trim();
        if (lower.contains("name evalfile")) {
            if (!Nnue.loadFromFile(valStr)) {
                System.out.println("info string Failed to load EvalFile: " + valStr);
                System.out.flush();
            }
            return;
        } else if (lower.contains("name usennue")) {
            Search.setUseNnue(valStr.equalsIgnoreCase("true"));
            return;
        } else if (lower.contains("name ownbook")) {
            OpeningBook.setEnabled(valStr.equalsIgnoreCase("true"));
            return;
        } else if (lower.contains("name bookfile")) {
            OpeningBook.setBookPath(valStr);
            return;
        }
        try {
            int val = Integer.parseInt(valStr);
            if (lower.contains("name hash")) {
                Search.resizeHash(val);
            } else if (lower.contains("name threads")) {
                Search.setThreads(val);
            } else {
                int nameIdx = lower.indexOf("name ");
                if (nameIdx >= 0 && valIdx > nameIdx + 5) {
                    String optName = lower.substring(nameIdx + 5, valIdx).trim();
                    if (optName.startsWith("tune")) {
                        Search.setTuneParam(optName, val);
                    }
                }
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private void handlePosition(String line) {
        String[] tokens = line.split("\\s+");
        int idx = 1;
        if (idx >= tokens.length) {
            return;
        }

        if (tokens[idx].equals("startpos")) {
            board.loadFen(Board.START_FEN);
            idx++;
        } else if (tokens[idx].equals("fen")) {
            idx++;
            StringBuilder fen = new StringBuilder();
            while (idx < tokens.length && !tokens[idx].equals("moves")) {
                if (fen.length() > 0) {
                    fen.append(' ');
                }
                fen.append(tokens[idx]);
                idx++;
            }
            board.loadFen(fen.toString());
        }

        if (idx < tokens.length && tokens[idx].equals("moves")) {
            idx++;
            while (idx < tokens.length) {
                applyUciMove(tokens[idx]);
                idx++;
            }
        }
    }

    private void applyUciMove(String uciMove) {
        int[] moves = new int[256];
        int count = MoveGenerator.generateLegalMoves(board, moves, 0);
        for (int i = 0; i < count; i++) {
            int m = moves[i];
            if (Move.toUci(m).equals(uciMove)) {
                MoveGenerator.makeMove(board, m);
                return;
            }
        }
    }

    private void handleGo(String line) {
        String[] tokens = line.split("\\s+");

        for (int i = 1; i < tokens.length; i++) {
            if (tokens[i].equals("perft") && i + 1 < tokens.length) {
                try {
                    int perftDepth = Math.max(1, Integer.parseInt(tokens[i + 1]));
                    Perft.divide(board, perftDepth);
                } catch (NumberFormatException ignored) {
                }
                return;
            }
        }

        int depth = -1;
        long wtime = -1;
        long btime = -1;
        long winc = 0;
        long binc = 0;
        long movetime = -1;
        int movestogo = -1;
        long nodes = -1;
        boolean infinite = false;

        for (int i = 1; i < tokens.length; i++) {
            String tok = tokens[i];
            if (tok.equals("infinite")) {
                infinite = true;
            } else if (i + 1 < tokens.length) {
                try {
                    switch (tok) {
                        case "depth" -> depth = Math.max(1, Integer.parseInt(tokens[++i]));
                        case "wtime" -> wtime = Math.max(0L, Long.parseLong(tokens[++i]));
                        case "btime" -> btime = Math.max(0L, Long.parseLong(tokens[++i]));
                        case "winc" -> winc = Math.max(0L, Long.parseLong(tokens[++i]));
                        case "binc" -> binc = Math.max(0L, Long.parseLong(tokens[++i]));
                        case "movetime" -> movetime = Math.max(1L, Long.parseLong(tokens[++i]));
                        case "movestogo" -> movestogo = Math.max(1, Integer.parseInt(tokens[++i]));
                        case "nodes" -> nodes = Math.max(1L, Long.parseLong(tokens[++i]));
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }

        int maxDepth;
        long softLimitMs;
        long hardLimitMs;
        long maxNodes = (nodes > 0) ? nodes : Long.MAX_VALUE / 4;

        if (infinite) {
            maxDepth = Search.MAX_DEPTH;
            softLimitMs = Long.MAX_VALUE / 4;
            hardLimitMs = Long.MAX_VALUE / 4;
        } else if (movetime > 0) {
            maxDepth = (depth > 0) ? depth : Search.MAX_DEPTH;
            hardLimitMs = Math.max(10L, movetime - MOVE_OVERHEAD_MS);
            softLimitMs = hardLimitMs;
        } else if (wtime >= 0 || btime >= 0) {
            maxDepth = (depth > 0) ? depth : Search.MAX_DEPTH;
            long remaining = board.whiteToMove ? wtime : btime;
            long inc = board.whiteToMove ? winc : binc;
            if (remaining < 0) {
                remaining = 1000L;
            }

            long usable = Math.max(10L, remaining - MOVE_OVERHEAD_MS);
            int divisor = (movestogo > 0) ? Math.min(movestogo, 30) : 20;
            long base = remaining / divisor + (inc * 3L) / 4L;
            if (base < 15L) {
                base = Math.min(usable, Math.max(10L, remaining / 2L));
            }

            hardLimitMs = Math.min(usable, Math.max(15L, Math.min(remaining / 3L + inc, (base * 22L) / 10L)));
            softLimitMs = Math.min(hardLimitMs, Math.max(10L, (base * 80L) / 100L));
        } else if (nodes > 0) {
            maxDepth = (depth > 0) ? depth : Search.MAX_DEPTH;
            softLimitMs = Long.MAX_VALUE / 4;
            hardLimitMs = Long.MAX_VALUE / 4;
        } else {
            maxDepth = (depth > 0) ? depth : DEFAULT_DEPTH;
            softLimitMs = Long.MAX_VALUE / 4;
            hardLimitMs = Long.MAX_VALUE / 4;
        }

        final Board searchBoard = board.copy();
        final int fMaxDepth = maxDepth;
        final long fSoft = softLimitMs;
        final long fHard = hardLimitMs;
        final long fNodes = maxNodes;
        final boolean fInf = infinite;

        final boolean fBookEligible = !infinite && depth < 0;
        Search.beginUciSearch();
        searchThread = new Thread(() -> runSearch(searchBoard, fMaxDepth, fSoft, fHard, fNodes, fInf, fBookEligible), "uci-search");
        searchThread.start();
    }

    private static void runSearch(Board searchBoard, int maxDepth, long softLimitMs, long hardLimitMs, long maxNodes, boolean infinite, boolean bookEligible) {
        if (bookEligible && OpeningBook.isEnabled()) {
            int bookMove = OpeningBook.probe(searchBoard);
            if (bookMove != Move.NONE) {
                Search.clearUciManaged();
                System.out.println("info string book move");
                System.out.println("bestmove " + Move.toUci(bookMove));
                System.out.flush();
                return;
            }
        }
        try {
            int best = Search.findBestMove(searchBoard, maxDepth, softLimitMs, hardLimitMs, maxNodes, infinite,
                    Uci::printInfo);
            System.out.println("bestmove " + Move.toUci(best));
            System.out.flush();
        } finally {
            Search.clearUciManaged();
        }
    }

    private static void printInfo(int depth, int score, long nodes, long elapsedMs, int hashfull, String pvLine) {
        String scoreStr;
        if (Math.abs(score) >= Search.MATE_THRESHOLD) {
            int plies = Search.MATE_SCORE - Math.abs(score);
            int mateIn = (plies + 1) / 2;
            scoreStr = "mate " + (score > 0 ? mateIn : -mateIn);
        } else {
            scoreStr = "cp " + score;
        }
        long nps = (nodes * 1000L) / Math.max(1L, elapsedMs);
        System.out.printf("info depth %d score %s nodes %d nps %d hashfull %d time %d pv %s%n",
                depth, scoreStr, nodes, nps, hashfull, elapsedMs, pvLine);
        System.out.flush();
    }
}
