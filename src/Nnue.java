import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

public final class Nnue {
    public static final int KB = 16;
    public static volatile int HL = 1024;
    public static final int OB = 8;
    public static final int INPUT_SIZE = KB * 768; // 12288
    public static final int QA = 255;
    public static final int QB = 64;
    public static final int SCALE = 400;
    public static final long PAIRWISE_DENOM = (long) QA * QA * QB; // 4,161,600

    private static final NnueKernel KERNEL = createKernel();

    private static NnueKernel createKernel() {
        try {
            if (ModuleLayer.boot().findModule("jdk.incubator.vector").isPresent()) {
                return (NnueKernel) Class.forName("NnueVector").getDeclaredConstructor().newInstance();
            }
        } catch (Throwable ignored) {
        }
        return new ScalarKernel();
    }

    private static final class ScalarKernel implements NnueKernel {
        @Override
        public void addRow(short[] acc, short[] ftw, int base, int len) {
            for (int i = 0; i < len; i++) {
                acc[i] += ftw[base + i];
            }
        }

        @Override
        public void subRow(short[] acc, short[] ftw, int base, int len) {
            for (int i = 0; i < len; i++) {
                acc[i] -= ftw[base + i];
            }
        }

        @Override
        public void subAdd(short[] src, short[] dst, short[] ftw, int rOff, int aOff, int len) {
            for (int i = 0; i < len; i++) {
                dst[i] = (short) (src[i] - ftw[rOff + i] + ftw[aOff + i]);
            }
        }

        @Override
        public void subSubAdd(short[] src, short[] dst, short[] ftw, int r0Off, int r1Off, int aOff, int len) {
            for (int i = 0; i < len; i++) {
                dst[i] = (short) (src[i] - ftw[r0Off + i] - ftw[r1Off + i] + ftw[aOff + i]);
            }
        }

        @Override
        public int forwardScrelu(short[] stm, short[] nstm, short[] ow, int wOff, int len) {
            int s0 = 0, s1 = 0, s2 = 0, s3 = 0;
            for (int i = 0; i < len; i += 4) {
                int c0 = clampQa(stm[i]), d0 = clampQa(nstm[i]);
                int c1 = clampQa(stm[i + 1]), d1 = clampQa(nstm[i + 1]);
                int c2 = clampQa(stm[i + 2]), d2 = clampQa(nstm[i + 2]);
                int c3 = clampQa(stm[i + 3]), d3 = clampQa(nstm[i + 3]);
                s0 += ((c0 * c0) >> 4) * ow[wOff + i] + ((d0 * d0) >> 4) * ow[wOff + len + i];
                s1 += ((c1 * c1) >> 4) * ow[wOff + i + 1] + ((d1 * d1) >> 4) * ow[wOff + len + i + 1];
                s2 += ((c2 * c2) >> 4) * ow[wOff + i + 2] + ((d2 * d2) >> 4) * ow[wOff + len + i + 2];
                s3 += ((c3 * c3) >> 4) * ow[wOff + i + 3] + ((d3 * d3) >> 4) * ow[wOff + len + i + 3];
            }
            return s0 + s1 + s2 + s3;
        }

        private static int clampQa(short x) {
            return x <= 0 ? 0 : (x >= QA ? QA : x);
        }

        @Override
        public int forwardPairwise(short[] stm, short[] nstm, short[] ow, int wOff, int half) {
            int s0 = 0, s1 = 0, s2 = 0, s3 = 0;
            for (int i = 0; i < half; i += 4) {
                s0 += clampQa(stm[i]) * clampQa(stm[half + i]) * ow[wOff + i]
                        + clampQa(nstm[i]) * clampQa(nstm[half + i]) * ow[wOff + half + i];
                s1 += clampQa(stm[i + 1]) * clampQa(stm[half + i + 1]) * ow[wOff + i + 1]
                        + clampQa(nstm[i + 1]) * clampQa(nstm[half + i + 1]) * ow[wOff + half + i + 1];
                s2 += clampQa(stm[i + 2]) * clampQa(stm[half + i + 2]) * ow[wOff + i + 2]
                        + clampQa(nstm[i + 2]) * clampQa(nstm[half + i + 2]) * ow[wOff + half + i + 2];
                s3 += clampQa(stm[i + 3]) * clampQa(stm[half + i + 3]) * ow[wOff + i + 3]
                        + clampQa(nstm[i + 3]) * clampQa(nstm[half + i + 3]) * ow[wOff + half + i + 3];
            }
            return s0 + s1 + s2 + s3;
        }

        @Override
        public int forwardCv4n(
                short[] stm, short[] nstm,
                short[] w1Row, float[] b1,
                float[] w2Trans, float[] b2,
                float[] w3, float[] b3,
                int bucket,
                short[] xBuf, float[] l1Out, float[] l2h) {
            int half = HL >>> 1;
            for (int i = 0; i < half; i++) {
                int s0 = clampQa(stm[i]);
                int s1 = clampQa(stm[half + i]);
                xBuf[i] = (short) ((s0 * (s1 >>> 1)) >>> 8);

                int n0 = clampQa(nstm[i]);
                int n1 = clampQa(nstm[half + i]);
                xBuf[half + i] = (short) ((n0 * (n1 >>> 1)) >>> 8);
            }

            float invQ = 512.0f / ((float) QB * QA * QA);
            int w1Base = bucket * L2 * HL;
            int b1Base = bucket * L2;
            for (int j = 0; j < L2; j++) {
                int rOff = w1Base + j * HL;
                int sum = 0;
                for (int k = 0; k < HL; k++) {
                    sum += xBuf[k] * w1Row[rOff + k];
                }
                float act = sum * invQ + b1[b1Base + j];
                float c = act <= 0.0f ? 0.0f : (act >= 1.0f ? 1.0f : act);
                l2h[j] = c * c;
            }

            int b2Base = bucket * L3;
            for (int k = 0; k < L3; k++) {
                l1Out[k] = b2[b2Base + k];
            }
            int w2Base = bucket * L2 * L3;
            for (int j = 0; j < L2; j++) {
                float x = l2h[j];
                if (x != 0.0f) {
                    int rOff = w2Base + j * L3;
                    for (int k = 0; k < L3; k++) {
                        l1Out[k] += x * w2Trans[rOff + k];
                    }
                }
            }

            float outSum = b3[bucket];
            int w3Base = bucket * L3;
            for (int k = 0; k < L3; k++) {
                float v = l1Out[k];
                float c = v <= 0.0f ? 0.0f : (v >= 1.0f ? 1.0f : v);
                outSum += (c * c) * w3[w3Base + k];
            }
            return Math.round(outSum * SCALE);
        }
    }

    public static final int L2 = 16;
    public static final int L3 = 32;

    private static volatile boolean loaded = false;
    private static volatile String loadedName = "";
    private static volatile int netGeneration = 0;
    private static volatile int netVersion = 3;

    static short[] ftWeight = null;   // [INPUT_SIZE * HL]
    static short[] ftBias = null;     // [HL]
    static short[] outWeight = null;  // [OB * HL] (v3 pairwise: 2 * (HL/2) per bucket)
    static int[] outBias = null;      // [OB]

    static short[] cv4nW1Row = null;   // [OB * L2 * HL]
    static float[] cv4nB1 = null;      // [OB * L2]
    static float[] cv4nW2Trans = null; // [OB * L2 * L3]
    static float[] cv4nB2 = null;      // [OB * L3]
    static float[] cv4nW3 = null;      // [OB * L3]
    static float[] cv4nB3 = null;      // [OB]

    private static final int[] KING_BUCKET = {
         0,  1,  2,  3,  3,  2,  1,  0,
         4,  5,  6,  7,  7,  6,  5,  4,
         8,  8,  9,  9,  9,  9,  8,  8,
        10, 10, 11, 11, 11, 11, 10, 10,
        12, 12, 13, 13, 13, 13, 12, 12,
        12, 12, 13, 13, 13, 13, 12, 12,
        14, 14, 15, 15, 15, 15, 14, 14,
        14, 14, 15, 15, 15, 15, 14, 14
    };

    private Nnue() {
    }

    public static boolean isLoaded() {
        return loaded;
    }

    public static String getLoadedName() {
        return loadedName;
    }

    public static int getNetGeneration() {
        return netGeneration;
    }

    public static synchronized boolean initDefault() {
        if (loaded) {
            return true;
        }
        String[] candidates = {"anvyrx.nnue", "nnue/anvyrx.nnue", "chess_v3.nnue", "nnue/chess_v3.nnue"};
        for (String path : candidates) {
            if (loadFromFile(path)) {
                return true;
            }
        }
        String[] resources = {"/anvyrx.nnue", "/chess_v3.nnue"};
        for (String resPath : resources) {
            try (InputStream res = Nnue.class.getResourceAsStream(resPath)) {
                if (res != null && loadFromStream(res, "classpath:" + resPath)) {
                    return true;
                }
            } catch (IOException ignored) {
            }
        }
        return false;
    }

    public static synchronized boolean loadFromFile(String path) {
        if (path == null || path.trim().isEmpty()) {
            return false;
        }
        String trimmed = path.trim();
        try (InputStream in = new BufferedInputStream(new FileInputStream(trimmed))) {
            return loadFromStream(in, trimmed);
        } catch (IOException e) {
            if ("anvyrx.nnue".equals(trimmed) || "chess_v3.nnue".equals(trimmed)) {
                if (loaded && ("classpath:/anvyrx.nnue".equals(loadedName) || "classpath:/chess_v3.nnue".equals(loadedName))) {
                    return true;
                }
                for (String resPath : new String[]{"/anvyrx.nnue", "/chess_v3.nnue"}) {
                    try (InputStream res = Nnue.class.getResourceAsStream(resPath)) {
                        if (res != null) {
                            return loadFromStream(res, "classpath:" + resPath);
                        }
                    } catch (IOException ignored) {
                    }
                }
            }
            return false;
        }
    }

    public static synchronized boolean loadFromStream(InputStream rawIn, String name) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(rawIn, 65536));
        byte[] magic = new byte[4];
        in.readFully(magic);
        if (magic[0] == 'C' && magic[1] == 'V' && magic[2] == '4' && magic[3] == 'N') {
            return loadCv4nStream(in, name);
        }
        if (magic[0] != 'C' || magic[1] != 'V' || magic[2] != '3' || magic[3] != 'N') {
            return false;
        }
        int version = readIntLE(in);
        int kb = readIntLE(in);
        int hl = readIntLE(in);
        int ob = readIntLE(in);
        int qa = readIntLE(in);
        int qb = readIntLE(in);
        int scale = readIntLE(in);
        int pairwise = readIntLE(in);
        int hmGe4 = readIntLE(in);
        int denomMode = readIntLE(in);

        if (version != 3 || kb != KB || (hl != 1024 && hl != 1536 && hl != 2048) || ob != OB || qa != QA || qb != QB
                || scale != SCALE || pairwise != 1 || hmGe4 != 1 || denomMode != 1) {
            return false;
        }

        int[] newBuckets = new int[64];
        for (int i = 0; i < 64; i++) {
            int b = readIntLE(in);
            if (b < 0 || b >= KB) return false;
            newBuckets[i] = b;
        }

        short[] newFtW = new short[INPUT_SIZE * hl];
        short[] newFtB = new short[hl];
        short[] newOutW = new short[OB * hl];
        int[] newOutB = new int[OB];

        for (int i = 0; i < newFtW.length; i++) newFtW[i] = readShortLE(in);
        for (int i = 0; i < newFtB.length; i++) newFtB[i] = readShortLE(in);
        for (int i = 0; i < newOutW.length; i++) newOutW[i] = readShortLE(in);
        for (int i = 0; i < newOutB.length; i++) newOutB[i] = readIntLE(in);

        System.arraycopy(newBuckets, 0, KING_BUCKET, 0, 64);
        HL = hl;
        ftWeight = newFtW;
        ftBias = newFtB;
        outWeight = newOutW;
        outBias = newOutB;
        netVersion = 3;
        loadedName = name;
        netGeneration++;
        loaded = true;
        warmup();
        return true;
    }

    private static boolean loadCv4nStream(DataInputStream in, String name) throws IOException {
        int version = readIntLE(in);
        int kb = readIntLE(in);
        int hl = readIntLE(in);
        int l2 = readIntLE(in);
        int l3 = readIntLE(in);
        int ob = readIntLE(in);
        int qa = readIntLE(in);
        int qbL1 = readIntLE(in);
        int scale = readIntLE(in);
        int pairwise = readIntLE(in);
        int hmGe4 = readIntLE(in);

        if (version != 4 || kb != KB || (hl != 1024 && hl != 1536 && hl != 2048) || l2 != L2 || l3 != L3 || ob != OB
                || qa != QA || qbL1 != QB || scale != SCALE || pairwise != 1 || hmGe4 != 1) {
            return false;
        }

        int[] newBuckets = new int[64];
        for (int i = 0; i < 64; i++) {
            int b = readIntLE(in);
            if (b < 0 || b >= KB) return false;
            newBuckets[i] = b;
        }

        short[] newFtW = new short[INPUT_SIZE * hl];
        short[] newFtB = new short[hl];
        byte[] rawW1 = new byte[OB * L2 * hl];
        short[] newW1Row = new short[OB * L2 * hl];
        float[] newB1 = new float[OB * L2];
        float[] newW2Trans = new float[OB * L2 * L3];
        float[] newB2 = new float[OB * L3];
        float[] newW3 = new float[OB * L3];
        float[] newB3 = new float[OB];

        for (int i = 0; i < newFtW.length; i++) newFtW[i] = readShortLE(in);
        for (int i = 0; i < newFtB.length; i++) newFtB[i] = readShortLE(in);
        in.readFully(rawW1);
        for (int i = 0; i < newW1Row.length; i++) newW1Row[i] = rawW1[i];
        for (int i = 0; i < newB1.length; i++) newB1[i] = readFloatLE(in);
        for (int b = 0; b < OB; b++) {
            for (int k = 0; k < L3; k++) {
                for (int j = 0; j < L2; j++) {
                    newW2Trans[(b * L2 + j) * L3 + k] = readFloatLE(in);
                }
            }
        }
        for (int i = 0; i < newB2.length; i++) newB2[i] = readFloatLE(in);
        for (int i = 0; i < newW3.length; i++) newW3[i] = readFloatLE(in);
        for (int i = 0; i < newB3.length; i++) newB3[i] = readFloatLE(in);

        System.arraycopy(newBuckets, 0, KING_BUCKET, 0, 64);
        HL = hl;
        ftWeight = newFtW;
        ftBias = newFtB;
        cv4nW1Row = newW1Row;
        cv4nB1 = newB1;
        cv4nW2Trans = newW2Trans;
        cv4nB2 = newB2;
        cv4nW3 = newW3;
        cv4nB3 = newB3;
        netVersion = 4;
        loadedName = name;
        netGeneration++;
        loaded = true;
        warmup();
        return true;
    }

    private static float readFloatLE(DataInputStream in) throws IOException {
        return Float.intBitsToFloat(readIntLE(in));
    }

    public static void warmup() {
        if (!loaded) return;
        Board b = new Board();
        State st = new State();
        st.reset(b);
        int mQuiet = Move.pack(52, 36); // e2e4 (dc=2)
        int mCap = Move.pack(52, 12);   // dummy capture/move pattern
        int sink = 0;
        for (int i = 0; i < 45000; i++) {
            st.pushMove(b, (i & 1) == 0 ? mQuiet : mCap, 1);
            sink += st.evaluate(b, 1);
        }
        if (sink == 123456789) {
            System.out.print("");
        }
    }

    public static synchronized void installTestNet(short[] wFt, short[] bFt, short[] wOut, int[] bOut) {
        HL = bFt.length;
        ftWeight = wFt;
        ftBias = bFt;
        outWeight = wOut;
        outBias = bOut;
        netVersion = 3;
        loadedName = "test-net";
        netGeneration++;
        loaded = true;
    }

    private static int readIntLE(DataInputStream in) throws IOException {
        int b0 = in.readUnsignedByte();
        int b1 = in.readUnsignedByte();
        int b2 = in.readUnsignedByte();
        int b3 = in.readUnsignedByte();
        return b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
    }

    private static short readShortLE(DataInputStream in) throws IOException {
        int b0 = in.read();
        int b1 = in.read();
        if ((b0 | b1) < 0) throw new EOFException();
        return (short) (b0 | (b1 << 8));
    }

    public static int featureIndex(int persp, int bucketHmCode, int piece, int sq) {
        int bucket = bucketHmCode >>> 1;
        int hm = ((bucketHmCode & 1) != 0) ? 7 : 0;
        int vf = (persp == 1) ? 56 : 0;
        int relSq = (sq ^ vf) ^ hm;
        int pType = Math.abs(piece) - 1;
        int isEnemy = ((piece > 0) != (persp == 1)) ? 1 : 0;
        return ((bucket * 12 + isEnemy * 6 + pType) << 6) | relSq;
    }

    public static int bucketHmCode(Board board, int persp) {
        int kSq = board.kingSq[persp];
        if (kSq < 0) return 0;
        int hmBit = ((kSq & 7) >= 4) ? 1 : 0;
        int hm = (hmBit != 0) ? 7 : 0;
        int vf = (persp == 1) ? 56 : 0;
        int kMirSq = (kSq ^ vf) ^ hm;
        return (KING_BUCKET[kMirSq] << 1) | hmBit;
    }

    public static int evaluateDirect(Board board) {
        if (!loaded) {
            return Evaluator.evaluate(board);
        }
        short[] accW = new short[HL];
        short[] accB = new short[HL];
        computeFresh(board, 1, bucketHmCode(board, 1), accW);
        computeFresh(board, 0, bucketHmCode(board, 0), accB);
        return forwardOutput(board, accW, accB, new short[HL], new float[L3], new float[L2]);
    }

    private static void computeFresh(Board board, int persp, int bHm, short[] dst) {
        System.arraycopy(ftBias, 0, dst, 0, HL);
        for (int p = -6; p <= 6; p++) {
            if (p == 0) continue;
            long bb = board.pieceBB[p + 6];
            while (bb != 0L) {
                int sq = Long.numberOfTrailingZeros(bb);
                int base = featureIndex(persp, bHm, p, sq) * HL;
                KERNEL.addRow(dst, ftWeight, base, HL);
                bb &= bb - 1;
            }
        }
    }

    private static int forwardOutput(Board board, short[] accW, short[] accB, short[] xBuf, float[] scratchOut, float[] l2h) {
        int pieceCount = Long.bitCount(board.occ[2]);
        int bucket = Math.min(OB - 1, Math.max(0, (pieceCount - 2) / 4));

        short[] stm = board.whiteToMove ? accW : accB;
        short[] nstm = board.whiteToMove ? accB : accW;

        if (netVersion == 4) {
            return KERNEL.forwardCv4n(
                    stm, nstm,
                    cv4nW1Row, cv4nB1, cv4nW2Trans, cv4nB2, cv4nW3, cv4nB3,
                    bucket, xBuf, scratchOut, l2h);
        }

        int wOff = bucket * HL;
        short[] ow = outWeight;

        int sum = KERNEL.forwardPairwise(stm, nstm, ow, wOff, HL >>> 1);
        long scaled = (long) sum + outBias[bucket];
        return (int) ((scaled * SCALE) / PAIRWISE_DENOM);
    }

    public static final class State {
        private static final int MAX_PLY = Search.MAX_DEPTH + 10;

        private short[][][] accPool = new short[MAX_PLY][2][0];
        private short[][][] acc = new short[MAX_PLY][2][0];
        private final boolean[][] valid = new boolean[MAX_PLY][2];
        private final int[][] bHmCode = new int[MAX_PLY][2];

        private final int[] dirtyCount = new int[MAX_PLY];
        private final int[][] dirtyPiece = new int[MAX_PLY][4];
        private final int[][] dirtySq = new int[MAX_PLY][4];
        private final boolean[][] dirtyAdd = new boolean[MAX_PLY][4];

        private short[][][][] finnyAcc = new short[2][KB][2][0];
        private final long[][][][] finnyBB = new long[2][KB][2][12];
        private final int[] finnySubOffs = new int[32];
        private final int[] finnyAddOffs = new int[32];
        private short[] cv4nXBuf = new short[0];
        private final float[] cv4nScratchOut = new float[L3];
        private final float[] cv4nL2h = new float[L2];
        private int allocHl = 0;
        private int lastNetGen = -1;

        private void ensureAlloc() {
            int hl = HL;
            if (allocHl != hl) {
                accPool = new short[MAX_PLY][2][hl];
                acc = new short[MAX_PLY][2][];
                for (int p = 0; p < MAX_PLY; p++) {
                    acc[p][0] = accPool[p][0];
                    acc[p][1] = accPool[p][1];
                }
                finnyAcc = new short[2][KB][2][hl];
                cv4nXBuf = new short[hl];
                allocHl = hl;
                lastNetGen = -1;
            }
        }

        public void reset(Board board) {
            if (!loaded) {
                return;
            }
            if (lastNetGen != netGeneration) {
                initFinny();
            }
            valid[0][0] = false;
            valid[0][1] = false;
            bHmCode[0][0] = bucketHmCode(board, 0);
            bHmCode[0][1] = bucketHmCode(board, 1);
            dirtyCount[0] = 0;
            materialize(board, 0, 0);
            materialize(board, 0, 1);
        }

        public void initFinny() {
            if (!loaded) return;
            ensureAlloc();
            for (int p = 0; p < 2; p++) {
                for (int b = 0; b < KB; b++) {
                    for (int h = 0; h < 2; h++) {
                        System.arraycopy(ftBias, 0, finnyAcc[p][b][h], 0, HL);
                        Arrays.fill(finnyBB[p][b][h], 0L);
                    }
                }
            }
            lastNetGen = netGeneration;
        }

        public void pushNull(int nextPly) {
            if (!loaded) return;
            int prev = nextPly - 1;
            bHmCode[nextPly][0] = bHmCode[prev][0];
            bHmCode[nextPly][1] = bHmCode[prev][1];
            dirtyCount[nextPly] = 0;
            valid[nextPly][0] = false;
            valid[nextPly][1] = false;
        }

        public void pushMove(Board boardBefore, int move, int nextPly) {
            if (!loaded) return;
            int from = Move.from(move);
            int to = Move.to(move);
            int promo = Move.promo(move);
            boolean isEp = Move.isEnPassant(move);
            boolean isCastle = Move.isCastling(move);

            int piece = boardBefore.squares[from];
            int captured = boardBefore.squares[to];
            boolean white = boardBefore.whiteToMove;
            int placed = (promo != 0) ? (white ? promo : -promo) : piece;

            int dc = 0;
            dirtyPiece[nextPly][dc] = piece;
            dirtySq[nextPly][dc] = from;
            dirtyAdd[nextPly][dc] = false;
            dc++;

            if (captured != Board.EMPTY) {
                dirtyPiece[nextPly][dc] = captured;
                dirtySq[nextPly][dc] = to;
                dirtyAdd[nextPly][dc] = false;
                dc++;
            }

            dirtyPiece[nextPly][dc] = placed;
            dirtySq[nextPly][dc] = to;
            dirtyAdd[nextPly][dc] = true;
            dc++;

            if (isEp) {
                int capSq = white ? (to + 8) : (to - 8);
                dirtyPiece[nextPly][dc] = white ? Board.BP : Board.WP;
                dirtySq[nextPly][dc] = capSq;
                dirtyAdd[nextPly][dc] = false;
                dc++;
            } else if (isCastle) {
                int rookFrom = ((to & 7) == 6) ? (to + 1) : (to - 2);
                int rookTo = ((to & 7) == 6) ? (to - 1) : (to + 1);
                int rook = white ? Board.WR : Board.BR;
                dirtyPiece[nextPly][dc] = rook;
                dirtySq[nextPly][dc] = rookFrom;
                dirtyAdd[nextPly][dc] = false;
                dc++;

                dirtyPiece[nextPly][dc] = rook;
                dirtySq[nextPly][dc] = rookTo;
                dirtyAdd[nextPly][dc] = true;
                dc++;
            }

            dirtyCount[nextPly] = dc;
            int prev = nextPly - 1;
            bHmCode[nextPly][0] = bHmCode[prev][0];
            bHmCode[nextPly][1] = bHmCode[prev][1];
            if (piece == Board.WK) {
                int hmBit = ((to & 7) >= 4) ? 1 : 0;
                int kMirSq = (to ^ 56) ^ ((hmBit != 0) ? 7 : 0);
                bHmCode[nextPly][1] = (KING_BUCKET[kMirSq] << 1) | hmBit;
            } else if (piece == Board.BK) {
                int hmBit = ((to & 7) >= 4) ? 1 : 0;
                int kMirSq = to ^ ((hmBit != 0) ? 7 : 0);
                bHmCode[nextPly][0] = (KING_BUCKET[kMirSq] << 1) | hmBit;
            }
            valid[nextPly][0] = false;
            valid[nextPly][1] = false;
        }

        public int evaluate(Board board, int ply) {
            if (!loaded) {
                return Evaluator.evaluate(board);
            }
            if (lastNetGen != netGeneration) {
                initFinny();
            }
            materialize(board, ply, 1);
            materialize(board, ply, 0);
            return forwardOutput(board, acc[ply][1], acc[ply][0], cv4nXBuf, cv4nScratchOut, cv4nL2h);
        }

        private void materialize(Board board, int ply, int persp) {
            if (valid[ply][persp]) {
                return;
            }
            int targetBhm = bHmCode[ply][persp];

            int anc = ply - 1;
            while (anc >= 0 && bHmCode[anc][persp] == targetBhm && !valid[anc][persp]) {
                anc--;
            }

            if (anc >= 0 && bHmCode[anc][persp] == targetBhm && valid[anc][persp]) {
                short[] ftw = ftWeight;
                for (int p = anc + 1; p <= ply; p++) {
                    short[] srcAcc = acc[p - 1][persp];
                    int dc = dirtyCount[p];
                    if (dc == 0) {
                        acc[p][persp] = srcAcc;
                        valid[p][persp] = true;
                        continue;
                    }
                    short[] dstAcc = accPool[p][persp];
                    acc[p][persp] = dstAcc;
                    int[] dp = dirtyPiece[p];
                    int[] ds = dirtySq[p];
                    boolean[] da = dirtyAdd[p];

                    if (dc == 2 && !da[0] && da[1]) {
                        int rOff = featureIndex(persp, targetBhm, dp[0], ds[0]) * HL;
                        int aOff = featureIndex(persp, targetBhm, dp[1], ds[1]) * HL;
                        KERNEL.subAdd(srcAcc, dstAcc, ftw, rOff, aOff, HL);
                    } else if (dc == 3 && !da[0] && !da[1] && da[2]) {
                        int r0Off = featureIndex(persp, targetBhm, dp[0], ds[0]) * HL;
                        int r1Off = featureIndex(persp, targetBhm, dp[1], ds[1]) * HL;
                        int aOff = featureIndex(persp, targetBhm, dp[2], ds[2]) * HL;
                        KERNEL.subSubAdd(srcAcc, dstAcc, ftw, r0Off, r1Off, aOff, HL);
                    } else {
                        System.arraycopy(srcAcc, 0, dstAcc, 0, HL);
                        for (int d = 0; d < dc; d++) {
                            int base = featureIndex(persp, targetBhm, dp[d], ds[d]) * HL;
                            if (da[d]) {
                                KERNEL.addRow(dstAcc, ftw, base, HL);
                            } else {
                                KERNEL.subRow(dstAcc, ftw, base, HL);
                            }
                        }
                    }
                    valid[p][persp] = true;
                }
                return;
            }

            int bucket = targetBhm >>> 1;
            int hmBit = targetBhm & 1;
            short[] fAcc = finnyAcc[persp][bucket][hmBit];
            long[] fBB = finnyBB[persp][bucket][hmBit];
            short[] ftw = ftWeight;

            int subCount = 0;
            int addCount = 0;
            int idx = 0;
            for (int piece = -6; piece <= 6; piece++) {
                if (piece == 0) continue;
                long curBB = board.pieceBB[piece + 6];
                long prevBB = fBB[idx];
                if (curBB != prevBB) {
                    long rem = prevBB & ~curBB;
                    while (rem != 0L) {
                        int sq = Long.numberOfTrailingZeros(rem);
                        finnySubOffs[subCount++] = featureIndex(persp, targetBhm, piece, sq) * HL;
                        rem &= rem - 1;
                    }
                    long add = curBB & ~prevBB;
                    while (add != 0L) {
                        int sq = Long.numberOfTrailingZeros(add);
                        finnyAddOffs[addCount++] = featureIndex(persp, targetBhm, piece, sq) * HL;
                        add &= add - 1;
                    }
                    fBB[idx] = curBB;
                }
                idx++;
            }

            int si = 0;
            int ai = 0;
            while (si + 2 <= subCount && ai < addCount) {
                KERNEL.subSubAdd(fAcc, fAcc, ftw, finnySubOffs[si], finnySubOffs[si + 1], finnyAddOffs[ai], HL);
                si += 2;
                ai++;
            }
            while (si < subCount && ai < addCount) {
                KERNEL.subAdd(fAcc, fAcc, ftw, finnySubOffs[si], finnyAddOffs[ai], HL);
                si++;
                ai++;
            }
            while (si < subCount) {
                KERNEL.subRow(fAcc, ftw, finnySubOffs[si++], HL);
            }
            while (ai < addCount) {
                KERNEL.addRow(fAcc, ftw, finnyAddOffs[ai++], HL);
            }

            short[] dstAcc = accPool[ply][persp];
            acc[ply][persp] = dstAcc;
            System.arraycopy(fAcc, 0, dstAcc, 0, HL);
            valid[ply][persp] = true;
        }
    }
}
