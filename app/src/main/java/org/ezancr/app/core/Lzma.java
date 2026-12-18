package org.ezancr.app.core;

import java.util.Arrays;

/**
 * Sıfır bağımlılıklı saf Java LZMA1 ({@code .lzma} / {@code FORMAT_ALONE}) çözücü.
 * 13 baytlık başlık: {@code props[1] + dictSize[4 LE] + outSize[8 LE]}.
 */
public final class Lzma {
    private static final int PROB_INIT = 1024;
    private static final int LEN_STRIDE = 16 * 8; // 16 posState * 8 sembol (low + mid), ardından 256 high, sonra 2 choice

    private final byte[] in;
    private int pos, range = -1, code;

    private Lzma(byte[] in, int off) {
        this.in = in;
        this.pos = off;
        for (int i = 0; i < 5; i++) code = (code << 8) | (in[pos++] & 0xFF);
    }

    private void norm() {
        if ((range & 0xFF000000) == 0) {
            range <<= 8;
            code = (code << 8) | (pos < in.length ? (in[pos++] & 0xFF) : 0);
        }
    }

    private int bit(short[] probs, int idx) {
        int prob = probs[idx];
        int bound = (range >>> 11) * prob;
        if ((code ^ 0x80000000) < (bound ^ 0x80000000)) {
            range = bound;
            probs[idx] = (short) (prob + ((2048 - prob) >>> 5));
            norm();
            return 0;
        }
        range -= bound;
        code -= bound;
        probs[idx] = (short) (prob - (prob >>> 5));
        norm();
        return 1;
    }

    private int tree(short[] probs, int off, int bits) {
        int m = 1;
        for (int i = 0; i < bits; i++) m = (m << 1) | bit(probs, off + m);
        return m - (1 << bits);
    }

    private int revTree(short[] probs, int off, int bits) {
        int m = 1, sym = 0;
        for (int i = 0; i < bits; i++) {
            int b = bit(probs, off + m);
            m = (m << 1) | b;
            sym |= b << i;
        }
        return sym;
    }

    private int direct(int bits) {
        int res = 0;
        for (int i = bits; i > 0; i--) {
            range >>>= 1;
            int t = (code - range) >>> 31;
            code -= range & (t - 1);
            res = (res << 1) | (1 - t);
            norm();
        }
        return res;
    }

    /** Tek düz short dizisinde [0..127]=low, [128..255]=mid, [256..511]=high, [512..513]=choice. */
    private int decodeLen(short[] p, int posState) {
        if (bit(p, 512) == 0) return tree(p, posState << 3, 3);
        if (bit(p, 513) == 0) return 8 + tree(p, LEN_STRIDE + (posState << 3), 3);
        return 16 + tree(p, LEN_STRIDE * 2, 8);
    }

    private static short[] probDizisi(int n) {
        short[] a = new short[n];
        Arrays.fill(a, (short) PROB_INIT);
        return a;
    }

    public static byte[] ac(byte[] veri) {
        if (veri == null || veri.length < 18) throw new IllegalArgumentException("Gecersiz LZMA basligi");
        int props = veri[0] & 0xFF;
        if (props >= 225) throw new IllegalArgumentException("Gecersiz LZMA props: " + props);
        int lc = props % 9, rem = props / 9, lp = rem % 5, pb = rem / 5;

        long outSize = 0;
        for (int i = 0; i < 8; i++) outSize |= ((long) (veri[5 + i] & 0xFF)) << (8 * i);
        if (outSize < 0 || outSize > 32 * 1024 * 1024) {
            throw new IllegalArgumentException("Desteklenmeyen LZMA boyutu: " + outSize);
        }
        int outLen = (int) outSize;
        byte[] out = new byte[outLen];
        if (outLen == 0) return out;

        Lzma rc = new Lzma(veri, 13);
        int posMask = (1 << pb) - 1, lpMask = (1 << lp) - 1;

        short[] isMatch = probDizisi(12 << 4);
        short[] isRep = probDizisi(12);
        short[] isRepG0 = probDizisi(12);
        short[] isRepG1 = probDizisi(12);
        short[] isRepG2 = probDizisi(12);
        short[] isRep0Long = probDizisi(12 << 4);
        short[] posSlot = probDizisi(4 << 6);
        short[] posDecoders = probDizisi(114);
        short[] posAlign = probDizisi(16);
        short[] litProbs = probDizisi(0x300 << (lc + lp));
        short[] lenP = probDizisi(514);
        short[] repLenP = probDizisi(514);

        int state = 0, rep0 = 0, rep1 = 0, rep2 = 0, rep3 = 0, nowPos = 0;
        byte prevByte = 0;

        while (nowPos < outLen) {
            int posState = nowPos & posMask;
            if (rc.bit(isMatch, (state << 4) + posState) == 0) {
                int litOff = (((nowPos & lpMask) << lc) + ((prevByte & 0xFF) >>> (8 - lc))) * 0x300;
                int sym = 1;
                if (state >= 7) {
                    int matchByte = out[nowPos - rep0 - 1] & 0xFF;
                    do {
                        int matchBit = (matchByte >>> 7) & 1;
                        matchByte <<= 1;
                        int bit = rc.bit(litProbs, litOff + ((1 + matchBit) << 8) + sym);
                        sym = (sym << 1) | bit;
                        if (matchBit != bit) break;
                    } while (sym < 0x100);
                }
                while (sym < 0x100) sym = (sym << 1) | rc.bit(litProbs, litOff + sym);
                prevByte = (byte) sym;
                out[nowPos++] = prevByte;
                state = state < 4 ? 0 : (state < 10 ? state - 3 : state - 6);
            } else {
                int len;
                if (rc.bit(isRep, state) == 1) {
                    len = 0;
                    if (rc.bit(isRepG0, state) == 0) {
                        if (rc.bit(isRep0Long, (state << 4) + posState) == 0) {
                            state = state < 7 ? 9 : 11;
                            len = 1;
                        }
                    } else {
                        int dist;
                        if (rc.bit(isRepG1, state) == 0) dist = rep1;
                        else {
                            if (rc.bit(isRepG2, state) == 0) dist = rep2;
                            else { dist = rep3; rep3 = rep2; }
                            rep2 = rep1;
                        }
                        rep1 = rep0;
                        rep0 = dist;
                    }
                    if (len == 0) {
                        len = rc.decodeLen(repLenP, posState) + 2;
                        state = state < 7 ? 8 : 11;
                    }
                } else {
                    rep3 = rep2; rep2 = rep1; rep1 = rep0;
                    len = 2 + rc.decodeLen(lenP, posState);
                    state = state < 7 ? 7 : 10;
                    int slot = rc.tree(posSlot, Math.min(len - 2, 3) << 6, 6);
                    if (slot >= 4) {
                        int numDirect = (slot >> 1) - 1;
                        rep0 = (2 | (slot & 1)) << numDirect;
                        if (slot < 14) {
                            rep0 += rc.revTree(posDecoders, rep0 - slot - 1, numDirect);
                        } else {
                            rep0 += rc.direct(numDirect - 4) << 4;
                            rep0 += rc.revTree(posAlign, 0, 4);
                        }
                    } else {
                        rep0 = slot;
                    }
                }
                if (rep0 >= nowPos || rep0 < 0) throw new IllegalArgumentException("Bozuk LZMA mesafesi");
                for (int i = 0; i < len && nowPos < outLen; i++) {
                    prevByte = out[nowPos - rep0 - 1];
                    out[nowPos++] = prevByte;
                }
            }
        }
        return out;
    }
}
