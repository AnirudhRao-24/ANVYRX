public interface NnueKernel {
    void addRow(short[] acc, short[] ftw, int base, int len);

    void subRow(short[] acc, short[] ftw, int base, int len);

    void subAdd(short[] src, short[] dst, short[] ftw, int rOff, int aOff, int len);

    void subSubAdd(short[] src, short[] dst, short[] ftw, int r0Off, int r1Off, int aOff, int len);

    int forwardScrelu(short[] stm, short[] nstm, short[] ow, int wOff, int len);

    int forwardPairwise(short[] stm, short[] nstm, short[] ow, int wOff, int half);
}
