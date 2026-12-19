public interface NnueKernel {
    void addRow(short[] acc, short[] ftw, int base, int len);

    void subRow(short[] acc, short[] ftw, int base, int len);

    void subAdd(short[] src, short[] dst, short[] ftw, int rOff, int aOff, int len);

    void subSubAdd(short[] src, short[] dst, short[] ftw, int r0Off, int r1Off, int aOff, int len);

    int forwardScrelu(short[] stm, short[] nstm, short[] ow, int wOff, int len);

    int forwardPairwise(short[] stm, short[] nstm, short[] ow, int wOff, int half);

    int forwardCv4n(
            short[] stm, short[] nstm,
            short[] w1Row, float[] b1,
            float[] w2Trans, float[] b2,
            float[] w3, float[] b3,
            int bucket,
            short[] xBuf, float[] l1Out, float[] l2h);
}
