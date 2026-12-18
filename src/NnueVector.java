import jdk.incubator.vector.IntVector;
import jdk.incubator.vector.ShortVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

public final class NnueVector implements NnueKernel {
    private static final VectorSpecies<Short> SS = ShortVector.SPECIES_PREFERRED;
    private static final int S_STEP = SS.length();
    private static final VectorSpecies<Integer> IS = IntVector.SPECIES_PREFERRED;
    private static final int I_STEP = IS.length();
    private static final VectorSpecies<Short> SS_HALF =
            (I_STEP == 16) ? ShortVector.SPECIES_256
            : (I_STEP == 8) ? ShortVector.SPECIES_128
            : ShortVector.SPECIES_64;

    private static final ShortVector ZERO_S = ShortVector.zero(SS_HALF);
    private static final ShortVector QA_S = ShortVector.broadcast(SS_HALF, (short) Nnue.QA);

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
}
