import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.IntVector;
import jdk.incubator.vector.ShortVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

public final class NnueVector implements NnueKernel {
    private static final VectorSpecies<Short> SS = ShortVector.SPECIES_PREFERRED;
    private static final int S_STEP = SS.length();
    private static final VectorSpecies<Integer> IS = IntVector.SPECIES_PREFERRED;
    private static final int I_STEP = IS.length();
    private static final VectorSpecies<Short> SS256 = ShortVector.SPECIES_256;
    private static final VectorSpecies<Integer> IS256 = IntVector.SPECIES_256;
    private static final VectorSpecies<Float> FS256 = FloatVector.SPECIES_256;
    private static final VectorSpecies<Short> SS512 = ShortVector.SPECIES_512;
    private static final VectorSpecies<Integer> IS512 = IntVector.SPECIES_512;
    private static final VectorSpecies<Float> FS512 = FloatVector.SPECIES_512;
    private static final VectorSpecies<Float> FS = FloatVector.SPECIES_PREFERRED;
    private static final int F_STEP = FS.length();
    private static final VectorSpecies<Short> SS_HALF =
            (I_STEP == 16) ? ShortVector.SPECIES_256
            : (I_STEP == 8) ? ShortVector.SPECIES_128
            : ShortVector.SPECIES_64;

    private static final ShortVector ZERO_S = ShortVector.zero(SS_HALF);
    private static final ShortVector QA_S = ShortVector.broadcast(SS_HALF, (short) Nnue.QA);
    private static final ShortVector ZERO_S_FULL = ShortVector.zero(SS);
    private static final ShortVector QA_S_FULL = ShortVector.broadcast(SS, (short) Nnue.QA);
    private static final FloatVector ZERO_F = FloatVector.zero(FS256);
    private static final FloatVector ONE_F = FloatVector.broadcast(FS256, 1.0f);
    private static final FloatVector ZERO_F512 = FloatVector.zero(FS512);
    private static final FloatVector ONE_F512 = FloatVector.broadcast(FS512, 1.0f);
    private static final boolean FAST_AVX512_CV4N = (S_STEP == 32 && I_STEP >= 16 && F_STEP >= 16);
    private static final boolean FAST_AVX2_CV4N = (S_STEP >= 16 && I_STEP >= 8 && F_STEP >= 8);

    public NnueVector() {
    }

    public static String info() {
        return SS + " / " + IS;
    }

    @Override
    public void addRow(short[] acc, short[] ftw, int base, int len) {
        for (int i = 0; i < len; i += S_STEP) {
            ShortVector.fromArray(SS, acc, i)
                    .add(ShortVector.fromArray(SS, ftw, base + i))
                    .intoArray(acc, i);
        }
    }

    @Override
    public void subRow(short[] acc, short[] ftw, int base, int len) {
        for (int i = 0; i < len; i += S_STEP) {
            ShortVector.fromArray(SS, acc, i)
                    .sub(ShortVector.fromArray(SS, ftw, base + i))
                    .intoArray(acc, i);
        }
    }

    @Override
    public void subAdd(short[] src, short[] dst, short[] ftw, int rOff, int aOff, int len) {
        for (int i = 0; i < len; i += S_STEP) {
            ShortVector.fromArray(SS, src, i)
                    .sub(ShortVector.fromArray(SS, ftw, rOff + i))
                    .add(ShortVector.fromArray(SS, ftw, aOff + i))
                    .intoArray(dst, i);
        }
    }

    @Override
    public void subSubAdd(short[] src, short[] dst, short[] ftw, int r0Off, int r1Off, int aOff, int len) {
        for (int i = 0; i < len; i += S_STEP) {
            ShortVector.fromArray(SS, src, i)
                    .sub(ShortVector.fromArray(SS, ftw, r0Off + i))
                    .sub(ShortVector.fromArray(SS, ftw, r1Off + i))
                    .add(ShortVector.fromArray(SS, ftw, aOff + i))
                    .intoArray(dst, i);
        }
    }

    @Override
    public int forwardScrelu(short[] stm, short[] nstm, short[] ow, int wOff, int len) {
        IntVector acc0 = IntVector.zero(IS);
        IntVector acc1 = IntVector.zero(IS);
        for (int i = 0; i < len; i += I_STEP) {
            ShortVector s = ShortVector.fromArray(SS_HALF, stm, i).max(ZERO_S).min(QA_S);
            ShortVector n = ShortVector.fromArray(SS_HALF, nstm, i).max(ZERO_S).min(QA_S);

            IntVector si = (IntVector) s.convertShape(VectorOperators.S2I, IS, 0);
            IntVector ni = (IntVector) n.convertShape(VectorOperators.S2I, IS, 0);
            IntVector sw = (IntVector) ShortVector.fromArray(SS_HALF, ow, wOff + i).convertShape(VectorOperators.S2I, IS, 0);
            IntVector nw = (IntVector) ShortVector.fromArray(SS_HALF, ow, wOff + len + i).convertShape(VectorOperators.S2I, IS, 0);

            acc0 = acc0.add(si.mul(si).lanewise(VectorOperators.LSHR, 4).mul(sw));
            acc1 = acc1.add(ni.mul(ni).lanewise(VectorOperators.LSHR, 4).mul(nw));
        }
        return acc0.add(acc1).reduceLanes(VectorOperators.ADD);
    }

    @Override
    public int forwardPairwise(short[] stm, short[] nstm, short[] ow, int wOff, int half) {
        IntVector acc0 = IntVector.zero(IS);
        IntVector acc1 = IntVector.zero(IS);
        for (int i = 0; i < half; i += I_STEP) {
            ShortVector s0 = ShortVector.fromArray(SS_HALF, stm, i).max(ZERO_S).min(QA_S);
            ShortVector s1 = ShortVector.fromArray(SS_HALF, stm, half + i).max(ZERO_S).min(QA_S);
            ShortVector n0 = ShortVector.fromArray(SS_HALF, nstm, i).max(ZERO_S).min(QA_S);
            ShortVector n1 = ShortVector.fromArray(SS_HALF, nstm, half + i).max(ZERO_S).min(QA_S);

            IntVector s0i = (IntVector) s0.convertShape(VectorOperators.S2I, IS, 0);
            IntVector s1i = (IntVector) s1.convertShape(VectorOperators.S2I, IS, 0);
            IntVector n0i = (IntVector) n0.convertShape(VectorOperators.S2I, IS, 0);
            IntVector n1i = (IntVector) n1.convertShape(VectorOperators.S2I, IS, 0);

            IntVector sw = (IntVector) ShortVector.fromArray(SS_HALF, ow, wOff + i).convertShape(VectorOperators.S2I, IS, 0);
            IntVector nw = (IntVector) ShortVector.fromArray(SS_HALF, ow, wOff + half + i).convertShape(VectorOperators.S2I, IS, 0);

            acc0 = acc0.add(s0i.mul(s1i).mul(sw));
            acc1 = acc1.add(n0i.mul(n1i).mul(nw));
        }
        return acc0.add(acc1).reduceLanes(VectorOperators.ADD);
    }

    @Override
    public int forwardCv4n(
            short[] stm, short[] nstm,
            short[] w1Row, float[] b1,
            float[] w2Trans, float[] b2,
            float[] w3, float[] b3,
            int bucket,
            short[] xBuf, float[] l1Out, float[] l2h) {
        quantizePairwise(stm, nstm, xBuf);

        int wBase = bucket * Nnue.L2 * Nnue.HL;
        int b1Base = bucket * Nnue.L2;
        float invQ = 512.0f / ((float) Nnue.QB * Nnue.QA * Nnue.QA);

        if (FAST_AVX512_CV4N) {
            forwardL1Avx512(xBuf, w1Row, wBase, b1, b1Base, invQ, l1Out);
            return forwardL2L3Avx512(l1Out, w2Trans, b2, w3, b3, bucket, l2h);
        }
        if (FAST_AVX2_CV4N) {
            forwardL1Avx2(xBuf, w1Row, wBase, b1, b1Base, invQ, l1Out);
            return forwardL2L3Avx2(l1Out, w2Trans, b2, w3, b3, bucket, l2h);
        }
        return forwardL1L2L3Scalar(xBuf, w1Row, wBase, b1, b1Base, invQ, w2Trans, b2, w3, b3, bucket, l1Out, l2h);
    }

    private static void forwardL1Avx512(
            short[] xBuf, short[] w1Row, int wBase, float[] b1, int b1Base, float invQ, float[] l1Out) {
        for (int j = 0; j < Nnue.L2; j += 4) {
            int r0 = wBase + j * Nnue.HL;
            int r1 = r0 + Nnue.HL;
            int r2 = r1 + Nnue.HL;
            int r3 = r2 + Nnue.HL;
            IntVector a0 = IntVector.zero(IS512);
            IntVector a1 = IntVector.zero(IS512);
            IntVector a2 = IntVector.zero(IS512);
            IntVector a3 = IntVector.zero(IS512);
            for (int k = 0; k < Nnue.HL; k += 64) {
                ShortVector x0 = ShortVector.fromArray(SS512, xBuf, k);
                ShortVector x1 = ShortVector.fromArray(SS512, xBuf, k + 32);
                ShortVector p0 = x0.mul(ShortVector.fromArray(SS512, w1Row, r0 + k))
                        .add(x1.mul(ShortVector.fromArray(SS512, w1Row, r0 + k + 32)));
                ShortVector p1 = x0.mul(ShortVector.fromArray(SS512, w1Row, r1 + k))
                        .add(x1.mul(ShortVector.fromArray(SS512, w1Row, r1 + k + 32)));
                ShortVector p2 = x0.mul(ShortVector.fromArray(SS512, w1Row, r2 + k))
                        .add(x1.mul(ShortVector.fromArray(SS512, w1Row, r2 + k + 32)));
                ShortVector p3 = x0.mul(ShortVector.fromArray(SS512, w1Row, r3 + k))
                        .add(x1.mul(ShortVector.fromArray(SS512, w1Row, r3 + k + 32)));
                a0 = a0.add((IntVector) p0.convertShape(VectorOperators.S2I, IS512, 0))
                       .add((IntVector) p0.convertShape(VectorOperators.S2I, IS512, 1));
                a1 = a1.add((IntVector) p1.convertShape(VectorOperators.S2I, IS512, 0))
                       .add((IntVector) p1.convertShape(VectorOperators.S2I, IS512, 1));
                a2 = a2.add((IntVector) p2.convertShape(VectorOperators.S2I, IS512, 0))
                       .add((IntVector) p2.convertShape(VectorOperators.S2I, IS512, 1));
                a3 = a3.add((IntVector) p3.convertShape(VectorOperators.S2I, IS512, 0))
                       .add((IntVector) p3.convertShape(VectorOperators.S2I, IS512, 1));
            }
            l1Out[j] = a0.reduceLanes(VectorOperators.ADD) * invQ + b1[b1Base + j];
            l1Out[j + 1] = a1.reduceLanes(VectorOperators.ADD) * invQ + b1[b1Base + j + 1];
            l1Out[j + 2] = a2.reduceLanes(VectorOperators.ADD) * invQ + b1[b1Base + j + 2];
            l1Out[j + 3] = a3.reduceLanes(VectorOperators.ADD) * invQ + b1[b1Base + j + 3];
        }
    }

    private static int forwardL2L3Avx512(
            float[] l1Out, float[] w2Trans, float[] b2, float[] w3, float[] b3, int bucket, float[] l2h) {
        FloatVector o = FloatVector.fromArray(FS512, l1Out, 0).max(ZERO_F512).min(ONE_F512);
        o.mul(o).intoArray(l2h, 0);

        int b2Base = bucket * Nnue.L3;
        FloatVector h0 = FloatVector.fromArray(FS512, b2, b2Base);
        FloatVector h1 = FloatVector.fromArray(FS512, b2, b2Base + 16);
        int w2Base = bucket * Nnue.L2 * Nnue.L3;
        for (int j = 0; j < Nnue.L2; j++) {
            float x = l2h[j];
            if (x != 0.0f) {
                FloatVector xv = FloatVector.broadcast(FS512, x);
                int rOff = w2Base + j * Nnue.L3;
                h0 = FloatVector.fromArray(FS512, w2Trans, rOff).fma(xv, h0);
                h1 = FloatVector.fromArray(FS512, w2Trans, rOff + 16).fma(xv, h1);
            }
        }
        h0 = h0.max(ZERO_F512).min(ONE_F512); h0 = h0.mul(h0);
        h1 = h1.max(ZERO_F512).min(ONE_F512); h1 = h1.mul(h1);

        int w3Base = bucket * Nnue.L3;
        FloatVector sum = h0.mul(FloatVector.fromArray(FS512, w3, w3Base));
        sum = h1.fma(FloatVector.fromArray(FS512, w3, w3Base + 16), sum);
        return Math.round((sum.reduceLanes(VectorOperators.ADD) + b3[bucket]) * Nnue.SCALE);
    }

    private static void quantizePairwise(short[] stm, short[] nstm, short[] xBuf) {
        int half = Nnue.HL >>> 1;
        for (int i = 0; i < half; i += S_STEP) {
            ShortVector s0 = ShortVector.fromArray(SS, stm, i).max(ZERO_S_FULL).min(QA_S_FULL);
            ShortVector s1 = ShortVector.fromArray(SS, stm, half + i).max(ZERO_S_FULL).min(QA_S_FULL)
                    .lanewise(VectorOperators.LSHR, 1);
            s0.mul(s1).lanewise(VectorOperators.LSHR, 8).intoArray(xBuf, i);

            ShortVector n0 = ShortVector.fromArray(SS, nstm, i).max(ZERO_S_FULL).min(QA_S_FULL);
            ShortVector n1 = ShortVector.fromArray(SS, nstm, half + i).max(ZERO_S_FULL).min(QA_S_FULL)
                    .lanewise(VectorOperators.LSHR, 1);
            n0.mul(n1).lanewise(VectorOperators.LSHR, 8).intoArray(xBuf, half + i);
        }
    }

    private static void forwardL1Avx2(
            short[] xBuf, short[] w1Row, int wBase, float[] b1, int b1Base, float invQ, float[] l1Out) {
        for (int j = 0; j < Nnue.L2; j += 2) {
            int r0 = wBase + j * Nnue.HL;
            int r1 = r0 + Nnue.HL;
            IntVector a0 = IntVector.zero(IS256);
            IntVector a1 = IntVector.zero(IS256);
            for (int k = 0; k < Nnue.HL; k += 32) {
                ShortVector x0 = ShortVector.fromArray(SS256, xBuf, k);
                ShortVector x1 = ShortVector.fromArray(SS256, xBuf, k + 16);
                ShortVector p0 = x0.mul(ShortVector.fromArray(SS256, w1Row, r0 + k))
                        .add(x1.mul(ShortVector.fromArray(SS256, w1Row, r0 + k + 16)));
                ShortVector p1 = x0.mul(ShortVector.fromArray(SS256, w1Row, r1 + k))
                        .add(x1.mul(ShortVector.fromArray(SS256, w1Row, r1 + k + 16)));
                a0 = a0.add((IntVector) p0.convertShape(VectorOperators.S2I, IS256, 0))
                       .add((IntVector) p0.convertShape(VectorOperators.S2I, IS256, 1));
                a1 = a1.add((IntVector) p1.convertShape(VectorOperators.S2I, IS256, 0))
                       .add((IntVector) p1.convertShape(VectorOperators.S2I, IS256, 1));
            }
            l1Out[j] = a0.reduceLanes(VectorOperators.ADD) * invQ + b1[b1Base + j];
            l1Out[j + 1] = a1.reduceLanes(VectorOperators.ADD) * invQ + b1[b1Base + j + 1];
        }
    }

    private static int forwardL2L3Avx2(
            float[] l1Out, float[] w2Trans, float[] b2, float[] w3, float[] b3, int bucket, float[] l2h) {
        FloatVector o0 = FloatVector.fromArray(FS256, l1Out, 0).max(ZERO_F).min(ONE_F);
        FloatVector o1 = FloatVector.fromArray(FS256, l1Out, 8).max(ZERO_F).min(ONE_F);
        o0.mul(o0).intoArray(l2h, 0);
        o1.mul(o1).intoArray(l2h, 8);

        int b2Base = bucket * Nnue.L3;
        FloatVector h0 = FloatVector.fromArray(FS256, b2, b2Base);
        FloatVector h1 = FloatVector.fromArray(FS256, b2, b2Base + 8);
        FloatVector h2 = FloatVector.fromArray(FS256, b2, b2Base + 16);
        FloatVector h3 = FloatVector.fromArray(FS256, b2, b2Base + 24);
        int w2Base = bucket * Nnue.L2 * Nnue.L3;
        for (int j = 0; j < Nnue.L2; j++) {
            float x = l2h[j];
            if (x != 0.0f) {
                FloatVector xv = FloatVector.broadcast(FS256, x);
                int rOff = w2Base + j * Nnue.L3;
                h0 = FloatVector.fromArray(FS256, w2Trans, rOff).fma(xv, h0);
                h1 = FloatVector.fromArray(FS256, w2Trans, rOff + 8).fma(xv, h1);
                h2 = FloatVector.fromArray(FS256, w2Trans, rOff + 16).fma(xv, h2);
                h3 = FloatVector.fromArray(FS256, w2Trans, rOff + 24).fma(xv, h3);
            }
        }
        h0 = h0.max(ZERO_F).min(ONE_F); h0 = h0.mul(h0);
        h1 = h1.max(ZERO_F).min(ONE_F); h1 = h1.mul(h1);
        h2 = h2.max(ZERO_F).min(ONE_F); h2 = h2.mul(h2);
        h3 = h3.max(ZERO_F).min(ONE_F); h3 = h3.mul(h3);

        int w3Base = bucket * Nnue.L3;
        FloatVector sum = h0.mul(FloatVector.fromArray(FS256, w3, w3Base));
        sum = h1.fma(FloatVector.fromArray(FS256, w3, w3Base + 8), sum);
        sum = h2.fma(FloatVector.fromArray(FS256, w3, w3Base + 16), sum);
        sum = h3.fma(FloatVector.fromArray(FS256, w3, w3Base + 24), sum);
        return Math.round((sum.reduceLanes(VectorOperators.ADD) + b3[bucket]) * Nnue.SCALE);
    }

    private static int forwardL1L2L3Scalar(
            short[] xBuf, short[] w1Row, int wBase, float[] b1, int b1Base, float invQ,
            float[] w2Trans, float[] b2, float[] w3, float[] b3, int bucket, float[] l1Out, float[] l2h) {
        for (int j = 0; j < Nnue.L2; j++) {
            int rOff = wBase + j * Nnue.HL;
            int sum = 0;
            for (int k = 0; k < Nnue.HL; k++) {
                sum += xBuf[k] * w1Row[rOff + k];
            }
            float act = sum * invQ + b1[b1Base + j];
            float c = act <= 0.0f ? 0.0f : (act >= 1.0f ? 1.0f : act);
            l2h[j] = c * c;
        }
        int b2Base = bucket * Nnue.L3;
        for (int k = 0; k < Nnue.L3; k++) {
            l1Out[k] = b2[b2Base + k];
        }
        int w2Base = bucket * Nnue.L2 * Nnue.L3;
        for (int j = 0; j < Nnue.L2; j++) {
            float x = l2h[j];
            if (x != 0.0f) {
                int rOff = w2Base + j * Nnue.L3;
                for (int k = 0; k < Nnue.L3; k++) {
                    l1Out[k] += x * w2Trans[rOff + k];
                }
            }
        }
        float outSum = b3[bucket];
        int w3Base = bucket * Nnue.L3;
        for (int k = 0; k < Nnue.L3; k++) {
            float v = l1Out[k];
            float c = v <= 0.0f ? 0.0f : (v >= 1.0f ? 1.0f : v);
            outSum += (c * c) * w3[w3Base + k];
        }
        return Math.round(outSum * Nnue.SCALE);
    }
}
