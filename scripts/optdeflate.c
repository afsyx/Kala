/*
 * optdeflate.c - Optimal-parse RFC 1951 raw DEFLATE sıkıştırıcı (Zopfli prensibi, build-time APK aracı).
 *
 * Viterbi en kısa yol LZ77 + Zopfli RLE-dostu Huffman optimizasyonu + deterministik frekans pertürbasyonu +
 * özyinelemeli dinamik blok bölme.
 * Kullanım: optdeflate <girdi> <çıktı> [iterasyon=40]
 */
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <math.h>

#define WIN_SIZE 32768
#define MAX_MATCH 258
#define MIN_MATCH 3
#define HASH_BITS 16
#define HASH_SIZE (1 << HASH_BITS)
#define HASH_MASK (HASH_SIZE - 1)
#define MAX_CHAIN 8192

static const uint16_t LEN_BASE[29] = {
    3,4,5,6,7,8,9,10,11,13,15,17,19,23,27,31,
    35,43,51,59,67,83,99,115,131,163,195,227,258
};
static const uint8_t LEN_EXTRA[29] = {
    0,0,0,0,0,0,0,0,1,1,1,1,2,2,2,2,
    3,3,3,3,4,4,4,4,5,5,5,5,0
};
static const uint16_t DIST_BASE[30] = {
    1,2,3,4,5,7,9,13,17,25,33,49,65,97,129,193,
    257,385,513,769,1025,1537,2049,3073,4097,6145,8193,12289,16385,24577
};
static const uint8_t DIST_EXTRA[30] = {
    0,0,0,0,1,1,2,2,3,3,4,4,5,5,6,6,
    7,7,8,8,9,9,10,10,11,11,12,12,13,13
};
static const uint8_t CL_ORDER[19] = {
    16,17,18,0,8,7,9,6,10,5,11,4,12,3,13,2,14,1,15
};

static uint8_t len_to_sym[259];
static uint8_t dist_to_sym[32769];

static void init_tables(void) {
    for (int s = 0; s < 29; s++) {
        int lo = LEN_BASE[s];
        int hi = (s == 28) ? 258 : LEN_BASE[s + 1] - 1;
        for (int l = lo; l <= hi; l++) len_to_sym[l] = (uint8_t)s;
    }
    for (int s = 0; s < 30; s++) {
        int lo = DIST_BASE[s];
        int hi = (s == 29) ? 32768 : DIST_BASE[s + 1] - 1;
        for (int d = lo; d <= hi; d++) dist_to_sym[d] = (uint8_t)s;
    }
}

typedef struct {
    uint64_t weight;
    int sym;
    int left, right;
} PMNode;

static void build_huffman_lengths(const uint32_t *freqs, int n, int max_bits, uint8_t *lens) {
    memset(lens, 0, (size_t)n);
    int syms[300], cnt = 0;
    for (int i = 0; i < n; i++) {
        if (freqs[i] > 0) syms[cnt++] = i;
    }
    if (cnt == 0) return;
    if (cnt == 1) { lens[syms[0]] = 1; return; }
    if (cnt == 2) { lens[syms[0]] = 1; lens[syms[1]] = 1; return; }
    for (int i = 1; i < cnt; i++) {
        int s = syms[i], j = i - 1;
        while (j >= 0 && (freqs[syms[j]] > freqs[s] || (freqs[syms[j]] == freqs[s] && syms[j] > s))) {
            syms[j + 1] = syms[j];
            j--;
        }
        syms[j + 1] = s;
    }

    int max_nodes = (max_bits + 1) * (2 * cnt + 4);
    PMNode *pool = (PMNode *)malloc((size_t)max_nodes * sizeof(PMNode));
    int *cur = (int *)malloc((size_t)(2 * cnt + 4) * sizeof(int));
    int *nxt = (int *)malloc((size_t)(2 * cnt + 4) * sizeof(int));
    int *leaves = (int *)malloc((size_t)cnt * sizeof(int));
    int pool_n = 0;

    for (int i = 0; i < cnt; i++) {
        leaves[i] = pool_n;
        pool[pool_n].weight = freqs[syms[i]];
        pool[pool_n].sym = syms[i];
        pool[pool_n].left = pool[pool_n].right = -1;
        pool_n++;
        cur[i] = leaves[i];
    }
    int cur_n = cnt;

    for (int b = 1; b < max_bits; b++) {
        int pairs = cur_n / 2;
        int li = 0, pi = 0, nn = 0;
        while (li < cnt || pi < pairs) {
            uint64_t lw = (li < cnt) ? pool[leaves[li]].weight : UINT64_MAX;
            uint64_t pw = (pi < pairs) ? (pool[cur[2 * pi]].weight + pool[cur[2 * pi + 1]].weight) : UINT64_MAX;
            if (lw <= pw) {
                nxt[nn++] = leaves[li++];
            } else {
                int id = pool_n++;
                pool[id].weight = pw;
                pool[id].sym = -1;
                pool[id].left = cur[2 * pi];
                pool[id].right = cur[2 * pi + 1];
                nxt[nn++] = id;
                pi++;
            }
        }
        memcpy(cur, nxt, (size_t)nn * sizeof(int));
        cur_n = nn;
    }

    int *stack = (int *)malloc((size_t)max_nodes * sizeof(int));
    int sp = 0;
    int take = 2 * (cnt - 1);
    if (take > cur_n) take = cur_n;
    for (int i = 0; i < take; i++) stack[sp++] = cur[i];
    while (sp > 0) {
        int id = stack[--sp];
        if (pool[id].sym >= 0) lens[pool[id].sym]++;
        else { stack[sp++] = pool[id].left; stack[sp++] = pool[id].right; }
    }
    free(stack); free(leaves); free(nxt); free(cur); free(pool);
}

/* Zopfli tarzı RLE-dostu frekans düzleştirme: ardışık benzer frekansları ortalayarak daha kısa RLE ağaç başlığı üretir. */
static void optimize_freqs_for_rle(const uint32_t *in_f, int n, uint32_t *out_f) {
    memcpy(out_f, in_f, (size_t)n * sizeof(uint32_t));
    while (n > 0 && out_f[n - 1] == 0) n--;
    if (n <= 4) return;
    uint8_t good[300] = {0};
    uint32_t sym = out_f[0];
    int stride = 0;
    for (int i = 0; i <= n; i++) {
        if (i == n || out_f[i] != sym) {
            if ((sym == 0 && stride >= 5) || (sym != 0 && stride >= 7)) {
                for (int k = 0; k < stride; k++) good[i - k - 1] = 1;
            }
            stride = 1;
            if (i < n) sym = out_f[i];
        } else {
            stride++;
        }
    }
    stride = 0;
    uint32_t limit = out_f[0];
    uint64_t sum = 0;
    for (int i = 0; i <= n; i++) {
        if (i == n || good[i] || (i > 0 && good[i - 1]) ||
            (out_f[i] == 0) != (limit == 0) ||
            (limit > 0 && (out_f[i] * 5 < limit * 4 || out_f[i] * 4 > limit * 5))) {
            if (stride >= 4 || (stride >= 3 && sum == 0)) {
                uint32_t avg = (uint32_t)((sum + (uint64_t)stride / 2) / (uint64_t)stride);
                if (avg < 1 && sum > 0) avg = 1;
                for (int k = 0; k < stride; k++) out_f[i - k - 1] = avg;
            }
            stride = 0;
            sum = 0;
            if (i < n) {
                limit = out_f[i];
                if (i + 3 < n) limit = (out_f[i] + out_f[i + 1] + out_f[i + 2] + out_f[i + 3] + 2) / 4;
            }
        }
        if (i < n) {
            stride++;
            sum += out_f[i];
        }
    }
}

static void build_canonical_codes(const uint8_t *lens, int n, uint16_t *codes) {
    uint16_t bl_count[16] = {0};
    for (int i = 0; i < n; i++) bl_count[lens[i]]++;
    bl_count[0] = 0;
    uint16_t next_code[16] = {0};
    uint16_t code = 0;
    for (int b = 1; b <= 15; b++) {
        code = (uint16_t)((code + bl_count[b - 1]) << 1);
        next_code[b] = code;
    }
    for (int i = 0; i < n; i++) {
        int l = lens[i];
        if (l == 0) { codes[i] = 0; continue; }
        uint16_t c = next_code[l]++;
        uint16_t rev = 0;
        for (int b = 0; b < l; b++) rev = (uint16_t)((rev << 1) | ((c >> b) & 1));
        codes[i] = rev;
    }
}

typedef struct {
    uint8_t *buf;
    size_t cap, len;
    uint32_t acc;
    int bits;
} BitWriter;

static void bw_init(BitWriter *w, size_t cap) {
    w->buf = (uint8_t *)malloc(cap);
    w->cap = cap; w->len = 0; w->acc = 0; w->bits = 0;
}
static void bw_put(BitWriter *w, uint32_t val, int n) {
    w->acc |= (val << w->bits);
    w->bits += n;
    while (w->bits >= 8) {
        if (w->len >= w->cap) { w->cap *= 2; w->buf = (uint8_t *)realloc(w->buf, w->cap); }
        w->buf[w->len++] = (uint8_t)(w->acc & 0xFF);
        w->acc >>= 8;
        w->bits -= 8;
    }
}
static void bw_flush(BitWriter *w) {
    if (w->bits > 0) {
        if (w->len >= w->cap) { w->cap *= 2; w->buf = (uint8_t *)realloc(w->buf, w->cap); }
        w->buf[w->len++] = (uint8_t)(w->acc & 0xFF);
        w->acc = 0; w->bits = 0;
    }
}

typedef struct { uint16_t litlen, dist; } Tok;
typedef struct { Tok *d; size_t n, cap; } TokList;

static void tl_push(TokList *t, uint16_t ll, uint16_t dist) {
    if (t->n >= t->cap) {
        t->cap = t->cap ? t->cap * 2 : 4096;
        t->d = (Tok *)realloc(t->d, t->cap * sizeof(Tok));
    }
    t->d[t->n].litlen = ll;
    t->d[t->n].dist = dist;
    t->n++;
}

static int rle_encode_trees(const uint8_t *ll_len, int hlit, const uint8_t *d_len, int hdist,
                            int use_16, int use_17,
                            uint8_t *rle_sym, uint8_t *rle_ext, uint32_t *cl_freq) {
    uint8_t comb[320];
    int tot = hlit + hdist;
    memcpy(comb, ll_len, (size_t)hlit);
    memcpy(comb + hlit, d_len, (size_t)hdist);
    memset(cl_freq, 0, 19 * sizeof(uint32_t));
    int rn = 0;
    for (int i = 0; i < tot; ) {
        uint8_t v = comb[i];
        int run = 1;
        while (i + run < tot && comb[i + run] == v) run++;
        i += run;
        if (v == 0 && use_17) {
            while (run >= 11) {
                int c = run > 138 ? 138 : run;
                rle_sym[rn] = 18; rle_ext[rn] = (uint8_t)(c - 11); cl_freq[18]++; rn++;
                run -= c;
            }
            while (run >= 3) {
                int c = run > 10 ? 10 : run;
                rle_sym[rn] = 17; rle_ext[rn] = (uint8_t)(c - 3); cl_freq[17]++; rn++;
                run -= c;
            }
            while (run-- > 0) { rle_sym[rn] = 0; rle_ext[rn] = 0; cl_freq[0]++; rn++; }
        } else if (v != 0 && use_16) {
            rle_sym[rn] = v; rle_ext[rn] = 0; cl_freq[v]++; rn++; run--;
            while (run >= 3) {
                int c = run > 6 ? 6 : run;
                rle_sym[rn] = 16; rle_ext[rn] = (uint8_t)(c - 3); cl_freq[16]++; rn++;
                run -= c;
            }
            while (run-- > 0) { rle_sym[rn] = v; rle_ext[rn] = 0; cl_freq[v]++; rn++; }
        } else {
            while (run-- > 0) { rle_sym[rn] = v; rle_ext[rn] = 0; cl_freq[v]++; rn++; }
        }
    }
    return rn;
}

static size_t eval_dyn_tree(const uint32_t *ll_f, const uint32_t *d_f, size_t extra_bits,
                            const uint8_t *ll_len, const uint8_t *d_len, int *best_flags) {
    int hlit = 286;
    while (hlit > 257 && ll_len[hlit - 1] == 0) hlit--;
    int hdist = 30;
    while (hdist > 1 && d_len[hdist - 1] == 0) hdist--;

    size_t best_hdr = SIZE_MAX;
    int bf = 3;
    uint8_t rle_sym[320], rle_ext[320];
    uint32_t cl_f[19];
    uint8_t cl_len[19];
    for (int flags = 0; flags < 4; flags++) {
        int rn = rle_encode_trees(ll_len, hlit, d_len, hdist, flags & 1, (flags >> 1) & 1, rle_sym, rle_ext, cl_f);
        build_huffman_lengths(cl_f, 19, 7, cl_len);
        int hclen = 19;
        while (hclen > 4 && cl_len[CL_ORDER[hclen - 1]] == 0) hclen--;
        size_t hdr = 3 + 5 + 5 + 4 + (size_t)hclen * 3;
        for (int i = 0; i < rn; i++) {
            uint8_t s = rle_sym[i];
            hdr += cl_len[s];
            if (s == 16) hdr += 2;
            else if (s == 17) hdr += 3;
            else if (s == 18) hdr += 7;
        }
        if (hdr < best_hdr) { best_hdr = hdr; bf = flags; }
    }
    size_t body = extra_bits;
    for (int i = 0; i < 286; i++) body += (size_t)ll_f[i] * ll_len[i];
    for (int i = 0; i < 30; i++) body += (size_t)d_f[i] * d_len[i];
    if (best_flags) *best_flags = bf;
    return best_hdr + body;
}

static size_t calc_block_bits(const Tok *toks, size_t n, uint8_t *out_ll_len, uint8_t *out_d_len,
                              int *out_use_fixed, int *out_rle_flags) {
    uint32_t ll_f[286] = {0}, d_f[30] = {0};
    size_t extra_bits = 0;
    for (size_t i = 0; i < n; i++) {
        if (toks[i].dist == 0) {
            ll_f[toks[i].litlen]++;
        } else {
            int l = toks[i].litlen - 256;
            int ls = len_to_sym[l], ds = dist_to_sym[toks[i].dist];
            ll_f[257 + ls]++; d_f[ds]++;
            extra_bits += LEN_EXTRA[ls] + DIST_EXTRA[ds];
        }
    }
    ll_f[256] = 1;
    int d_nonzero = 0;
    for (int i = 0; i < 30; i++) if (d_f[i]) d_nonzero++;
    if (d_nonzero == 0) d_f[0] = 1;

    /* 1..4) ll ve d için RLE-dostu optimizasyonu bağımsız (4 kombinasyon) dene -> en küçüğünü seç */
    uint8_t ll_cands[2][286], d_cands[2][30];
    build_huffman_lengths(ll_f, 286, 15, ll_cands[0]);
    build_huffman_lengths(d_f, 30, 15, d_cands[0]);

    uint32_t ll_rle[286], d_rle[30];
    optimize_freqs_for_rle(ll_f, 286, ll_rle);
    optimize_freqs_for_rle(d_f, 30, d_rle);
    build_huffman_lengths(ll_rle, 286, 15, ll_cands[1]);
    build_huffman_lengths(d_rle, 30, 15, d_cands[1]);

    const uint8_t *best_ll = ll_cands[0], *best_d = d_cands[0];
    size_t dyn_bits = SIZE_MAX;
    int best_f = 3;
    for (int li = 0; li < 2; li++) {
        for (int di = 0; di < 2; di++) {
            int f = 3;
            size_t b = eval_dyn_tree(ll_f, d_f, extra_bits, ll_cands[li], d_cands[di], &f);
            if (b < dyn_bits) {
                dyn_bits = b;
                best_ll = ll_cands[li];
                best_d = d_cands[di];
                best_f = f;
            }
        }
    }

    size_t fix_bits = 3 + extra_bits;
    for (int i = 0; i <= 143; i++) fix_bits += (size_t)ll_f[i] * 8;
    for (int i = 144; i <= 255; i++) fix_bits += (size_t)ll_f[i] * 9;
    for (int i = 256; i <= 279; i++) fix_bits += (size_t)ll_f[i] * 7;
    for (int i = 280; i <= 285; i++) fix_bits += (size_t)ll_f[i] * 8;
    for (int i = 0; i < 30; i++) fix_bits += (size_t)d_f[i] * 5;

    if (out_ll_len) memcpy(out_ll_len, best_ll, 286);
    if (out_d_len) memcpy(out_d_len, best_d, 30);
    if (out_use_fixed) *out_use_fixed = (fix_bits < dyn_bits);
    if (out_rle_flags) *out_rle_flags = best_f;
    return fix_bits < dyn_bits ? fix_bits : dyn_bits;
}

static void write_block(BitWriter *w, const Tok *toks, size_t n, int is_final) {
    uint8_t ll_len[286], d_len[30];
    int use_fixed = 0, rle_flags = 3;
    calc_block_bits(toks, n, ll_len, d_len, &use_fixed, &rle_flags);

    bw_put(w, (uint32_t)is_final, 1);
    if (use_fixed) {
        bw_put(w, 1, 2);
        uint8_t fll[288], fd[30];
        for (int i = 0; i <= 143; i++) fll[i] = 8;
        for (int i = 144; i <= 255; i++) fll[i] = 9;
        for (int i = 256; i <= 279; i++) fll[i] = 7;
        for (int i = 280; i <= 287; i++) fll[i] = 8;
        for (int i = 0; i < 30; i++) fd[i] = 5;
        uint16_t ll_c[288], d_c[30];
        build_canonical_codes(fll, 288, ll_c);
        build_canonical_codes(fd, 30, d_c);
        for (size_t i = 0; i < n; i++) {
            if (toks[i].dist == 0) {
                uint16_t s = toks[i].litlen;
                bw_put(w, ll_c[s], fll[s]);
            } else {
                int l = toks[i].litlen - 256;
                int ls = len_to_sym[l], ds = dist_to_sym[toks[i].dist];
                bw_put(w, ll_c[257 + ls], fll[257 + ls]);
                if (LEN_EXTRA[ls]) bw_put(w, (uint32_t)(l - LEN_BASE[ls]), LEN_EXTRA[ls]);
                bw_put(w, d_c[ds], fd[ds]);
                if (DIST_EXTRA[ds]) bw_put(w, (uint32_t)(toks[i].dist - DIST_BASE[ds]), DIST_EXTRA[ds]);
            }
        }
        bw_put(w, ll_c[256], fll[256]);
        return;
    }

    bw_put(w, 2, 2);
    int hlit = 286;
    while (hlit > 257 && ll_len[hlit - 1] == 0) hlit--;
    int hdist = 30;
    while (hdist > 1 && d_len[hdist - 1] == 0) hdist--;

    uint8_t rle_sym[320], rle_ext[320];
    uint32_t cl_f[19];
    int rn = rle_encode_trees(ll_len, hlit, d_len, hdist, rle_flags & 1, (rle_flags >> 1) & 1, rle_sym, rle_ext, cl_f);
    uint8_t cl_len[19];
    build_huffman_lengths(cl_f, 19, 7, cl_len);
    uint16_t cl_c[19];
    build_canonical_codes(cl_len, 19, cl_c);
    int hclen = 19;
    while (hclen > 4 && cl_len[CL_ORDER[hclen - 1]] == 0) hclen--;

    bw_put(w, (uint32_t)(hlit - 257), 5);
    bw_put(w, (uint32_t)(hdist - 1), 5);
    bw_put(w, (uint32_t)(hclen - 4), 4);
    for (int i = 0; i < hclen; i++) bw_put(w, cl_len[CL_ORDER[i]], 3);
    for (int i = 0; i < rn; i++) {
        uint8_t s = rle_sym[i];
        bw_put(w, cl_c[s], cl_len[s]);
        if (s == 16) bw_put(w, rle_ext[i], 2);
        else if (s == 17) bw_put(w, rle_ext[i], 3);
        else if (s == 18) bw_put(w, rle_ext[i], 7);
    }
    uint16_t ll_c[286], d_c[30];
    build_canonical_codes(ll_len, 286, ll_c);
    build_canonical_codes(d_len, 30, d_c);
    for (size_t i = 0; i < n; i++) {
        if (toks[i].dist == 0) {
            uint16_t s = toks[i].litlen;
            bw_put(w, ll_c[s], ll_len[s]);
        } else {
            int l = toks[i].litlen - 256;
            int ls = len_to_sym[l], ds = dist_to_sym[toks[i].dist];
            bw_put(w, ll_c[257 + ls], ll_len[257 + ls]);
            if (LEN_EXTRA[ls]) bw_put(w, (uint32_t)(l - LEN_BASE[ls]), LEN_EXTRA[ls]);
            bw_put(w, d_c[ds], d_len[ds]);
            if (DIST_EXTRA[ds]) bw_put(w, (uint32_t)(toks[i].dist - DIST_BASE[ds]), DIST_EXTRA[ds]);
        }
    }
    bw_put(w, ll_c[256], ll_len[256]);
}

typedef struct { uint16_t len, dist; } Match;
typedef struct { uint32_t *off; Match *m; size_t m_n, m_cap; } MatchCache;

static inline uint32_t hash3(const uint8_t *p) {
    return (((uint32_t)p[0] << 10) ^ ((uint32_t)p[1] << 5) ^ p[2]) & HASH_MASK;
}

static void build_matches(const uint8_t *in, size_t n, MatchCache *mc) {
    mc->off = (uint32_t *)malloc((n + 1) * sizeof(uint32_t));
    mc->m_cap = n * 4 + 1024;
    mc->m = (Match *)malloc(mc->m_cap * sizeof(Match));
    mc->m_n = 0;

    int32_t *head = (int32_t *)malloc(HASH_SIZE * sizeof(int32_t));
    int32_t *prev = (int32_t *)malloc(n * sizeof(int32_t));
    memset(head, -1, HASH_SIZE * sizeof(int32_t));
    uint16_t best_dist[MAX_MATCH + 1];

    for (size_t i = 0; i < n; i++) {
        mc->off[i] = (uint32_t)mc->m_n;
        if (i + MIN_MATCH > n) continue;
        uint32_t h = hash3(in + i);
        int32_t cur = head[h];
        prev[i] = cur;
        head[h] = (int32_t)i;

        int max_l = (int)(n - i);
        if (max_l > MAX_MATCH) max_l = MAX_MATCH;
        int best_l = 2, steps = 0;
        while (cur >= 0 && (size_t)(i - (size_t)cur) <= WIN_SIZE && steps++ < MAX_CHAIN) {
            if (in[cur + best_l] == in[i + best_l] && in[cur] == in[i] && in[cur + 1] == in[i + 1] && in[cur + 2] == in[i + 2]) {
                int l = 3;
                while (l < max_l && in[cur + l] == in[i + l]) l++;
                if (l > best_l) {
                    uint16_t d = (uint16_t)(i - (size_t)cur);
                    for (int k = best_l + 1; k <= l; k++) best_dist[k] = d;
                    best_l = l;
                    if (best_l == max_l) break;
                }
            }
            cur = prev[cur];
        }
        if (best_l >= MIN_MATCH) {
            if (mc->m_n + (size_t)best_l >= mc->m_cap) {
                mc->m_cap = mc->m_cap * 2 + (size_t)best_l;
                mc->m = (Match *)realloc(mc->m, mc->m_cap * sizeof(Match));
            }
            for (int k = MIN_MATCH; k <= best_l; k++) {
                mc->m[mc->m_n].len = (uint16_t)k;
                mc->m[mc->m_n].dist = best_dist[k];
                mc->m_n++;
            }
        }
    }
    mc->off[n] = (uint32_t)mc->m_n;
    free(head); free(prev);
}

static void optimal_parse_range(const uint8_t *in, size_t start, size_t end, const MatchCache *mc,
                                const float *ll_cost, const float *d_cost, TokList *out) {
    size_t len = end - start;
    float *dp = (float *)malloc((len + 1) * sizeof(float));
    uint16_t *p_len = (uint16_t *)malloc((len + 1) * sizeof(uint16_t));
    uint16_t *p_dist = (uint16_t *)malloc((len + 1) * sizeof(uint16_t));
    for (size_t i = 0; i <= len; i++) dp[i] = 1e30f;
    dp[0] = 0.0f;

    for (size_t i = 0; i < len; i++) {
        float base = dp[i];
        size_t pos = start + i;
        float lc = base + ll_cost[in[pos]];
        if (lc < dp[i + 1]) { dp[i + 1] = lc; p_len[i + 1] = 1; p_dist[i + 1] = 0; }
        uint32_t s = mc->off[pos], e = mc->off[pos + 1];
        size_t rem = end - pos;
        for (uint32_t k = s; k < e; k++) {
            uint16_t ml = mc->m[k].len;
            if (ml > rem) break;
            uint16_t md = mc->m[k].dist;
            int ls = len_to_sym[ml], ds = dist_to_sym[md];
            float mcst = base + ll_cost[257 + ls] + LEN_EXTRA[ls] + d_cost[ds] + DIST_EXTRA[ds];
            if (mcst < dp[i + ml]) { dp[i + ml] = mcst; p_len[i + ml] = ml; p_dist[i + ml] = md; }
        }
    }

    Tok *rev = (Tok *)malloc(len * sizeof(Tok));
    size_t rn = 0, cur = len;
    while (cur > 0) {
        uint16_t l = p_len[cur], d = p_dist[cur];
        cur -= l;
        rev[rn].litlen = (d == 0) ? in[start + cur] : (uint16_t)(256 + l);
        rev[rn].dist = d;
        rn++;
    }
    out->n = 0;
    for (size_t i = rn; i > 0; i--) tl_push(out, rev[i - 1].litlen, rev[i - 1].dist);
    free(rev); free(p_dist); free(p_len); free(dp);
}

static uint32_t xorshift32(uint32_t *st) {
    uint32_t x = *st;
    x ^= x << 13; x ^= x >> 17; x ^= x << 5;
    *st = x;
    return x;
}

static size_t optimize_block(const uint8_t *in, size_t start, size_t end, const MatchCache *mc,
                             int iters, TokList *best_out) {
    float ll_cost[286], d_cost[30];
    for (int i = 0; i <= 143; i++) ll_cost[i] = 8.0f;
    for (int i = 144; i <= 255; i++) ll_cost[i] = 9.0f;
    for (int i = 256; i <= 279; i++) ll_cost[i] = 7.0f;
    for (int i = 280; i <= 285; i++) ll_cost[i] = 8.0f;
    for (int i = 0; i < 30; i++) d_cost[i] = 5.0f;

    TokList cur = {0};
    size_t best_bits = SIZE_MAX;
    uint32_t best_ll_f[286] = {0}, best_d_f[30] = {0};
    uint32_t prev_ll_f[286] = {0}, prev_d_f[30] = {0};
    uint32_t rng = 0x12345678u ^ (uint32_t)(end - start);
    int stale = 0;

    for (int it = 0; it < iters; it++) {
        optimal_parse_range(in, start, end, mc, ll_cost, d_cost, &cur);
        uint8_t cur_ll_len[286], cur_d_len[30];
        size_t bits = calc_block_bits(cur.d, cur.n, cur_ll_len, cur_d_len, NULL, NULL);
        uint32_t ll_f[286] = {0}, d_f[30] = {0};
        ll_f[256] = 1;
        for (size_t i = 0; i < cur.n; i++) {
            if (cur.d[i].dist == 0) ll_f[cur.d[i].litlen]++;
            else { ll_f[257 + len_to_sym[cur.d[i].litlen - 256]]++; d_f[dist_to_sym[cur.d[i].dist]]++; }
        }
        if (bits < best_bits) {
            best_bits = bits;
            best_out->n = 0;
            for (size_t i = 0; i < cur.n; i++) tl_push(best_out, cur.d[i].litlen, cur.d[i].dist);
            memcpy(best_ll_f, ll_f, sizeof(ll_f));
            memcpy(best_d_f, d_f, sizeof(d_f));
            stale = 0;
        } else {
            stale++;
        }

        /* Gerçek tamsayı Huffman kod uzunlukları ile de doğrudan Viterbi dene (her 4. turda veya son 6 turda) */
        if ((it >= iters - 6 || (it > 2 && (it & 3) == 3)) && stale < 3) {
            for (int i = 0; i < 286; i++) ll_cost[i] = cur_ll_len[i] ? (float)cur_ll_len[i] : 16.0f;
            for (int i = 0; i < 30; i++)  d_cost[i]  = cur_d_len[i]  ? (float)cur_d_len[i]  : 16.0f;
            memcpy(prev_ll_f, ll_f, sizeof(ll_f));
            memcpy(prev_d_f, d_f, sizeof(d_f));
            continue;
        }

        /* Zopfli tarzı ağırlıklı frekans karışımı + takılınca deterministik pertürbasyon */
        uint32_t uf_ll[286], uf_d[30];
        if (stale >= 3 && it >= 5) {
            for (int i = 0; i < 286; i++) {
                uint32_t base = best_ll_f[i];
                if ((xorshift32(&rng) & 15) == 0) base = best_ll_f[xorshift32(&rng) % 286];
                uf_ll[i] = base;
            }
            for (int i = 0; i < 30; i++) {
                uint32_t base = best_d_f[i];
                if ((xorshift32(&rng) & 15) == 0) base = best_d_f[xorshift32(&rng) % 30];
                uf_d[i] = base;
            }
            stale = 0;
        } else if (it > 0) {
            for (int i = 0; i < 286; i++) uf_ll[i] = (ll_f[i] * 2 + prev_ll_f[i] + 1) / 3;
            for (int i = 0; i < 30; i++)  uf_d[i]  = (d_f[i] * 2 + prev_d_f[i] + 1) / 3;
        } else {
            memcpy(uf_ll, ll_f, sizeof(ll_f));
            memcpy(uf_d, d_f, sizeof(d_f));
        }
        memcpy(prev_ll_f, ll_f, sizeof(ll_f));
        memcpy(prev_d_f, d_f, sizeof(d_f));

        double t_ll = 0, t_d = 0;
        for (int i = 0; i < 286; i++) t_ll += uf_ll[i];
        for (int i = 0; i < 30; i++) t_d += uf_d[i];
        if (t_d < 1.0) t_d = 1.0;

        float max_ll = (float)(log2(t_ll) + 1.5);
        float max_d  = (float)(log2(t_d) + 1.5);
        for (int i = 0; i < 286; i++)
            ll_cost[i] = uf_ll[i] ? (float)log2(t_ll / uf_ll[i]) : max_ll;
        for (int i = 0; i < 30; i++)
            d_cost[i] = uf_d[i] ? (float)log2(t_d / uf_d[i]) : max_d;
    }
    free(cur.d);
    return best_bits;
}

static size_t find_best_split(const Tok *toks, size_t lo, size_t hi, size_t *out_gain) {
    *out_gain = 0;
    if (hi - lo < 512) return lo;
    size_t whole = calc_block_bits(toks + lo, hi - lo, NULL, NULL, NULL, NULL);
    size_t best_p = lo, best_cost = whole;
    size_t a = lo + 128, b = hi - 128;
    for (int round = 0; round < 6 && b - a > 16; round++) {
        size_t step = (b - a) / 12;
        if (step < 1) step = 1;
        size_t local_best = a, local_cost = SIZE_MAX;
        for (size_t p = a; p <= b; p += step) {
            size_t c = calc_block_bits(toks + lo, p - lo, NULL, NULL, NULL, NULL)
                     + calc_block_bits(toks + p, hi - p, NULL, NULL, NULL, NULL);
            if (c < local_cost) { local_cost = c; local_best = p; }
        }
        if (local_cost < best_cost) { best_cost = local_cost; best_p = local_best; }
        a = (local_best > lo + 128 + step) ? local_best - step : lo + 128;
        b = (local_best + step < hi - 128) ? local_best + step : hi - 128;
    }
    if (best_cost + 16 < whole) { *out_gain = whole - best_cost; return best_p; }
    return lo;
}

static size_t refine_and_encode(const uint8_t *in, size_t n, const MatchCache *mc,
                                const size_t *init_b, int init_nb, int iters, BitWriter *out_bw) {
    size_t b_byte[32];
    TokList blks[32] = {0};
    size_t bbits[32] = {0};
    int n_blocks = init_nb;
    memcpy(b_byte, init_b, (size_t)(n_blocks + 1) * sizeof(size_t));

    int base_it = iters / 2 + 12;
    for (int k = 0; k < n_blocks; k++) {
        bbits[k] = optimize_block(in, b_byte[k], b_byte[k + 1], mc, base_it, &blks[k]);
    }

    /* Komşu blokları birleştirme kontrolü (en kazançlı çifti önce birleştir) */
    int merged = 1;
    while (merged && n_blocks > 1) {
        merged = 0;
        for (int k = 0; k + 1 < n_blocks; k++) {
            TokList tmp = {0};
            size_t mb = optimize_block(in, b_byte[k], b_byte[k + 2], mc, base_it, &tmp);
            if (mb <= bbits[k] + bbits[k + 1]) {
                free(blks[k].d); free(blks[k + 1].d);
                blks[k] = tmp;
                bbits[k] = mb;
                for (int j = k + 1; j < n_blocks - 1; j++) {
                    blks[j] = blks[j + 1];
                    bbits[j] = bbits[j + 1];
                    b_byte[j] = b_byte[j + 1];
                }
                b_byte[n_blocks - 1] = b_byte[n_blocks];
                n_blocks--;
                merged = 1;
                break;
            } else {
                free(tmp.d);
            }
        }
    }

    /* Blok sınırlarını çok adımlı ince ayarlama (boundary slide) */
    int steps[5] = {1024, 256, 64, 16, 4};
    int ref_it = iters / 4 + 8;
    for (int si = 0; si < 5; si++) {
        int st = steps[si];
        for (int k = 1; k < n_blocks; k++) {
            int guard = 0;
            while (guard++ < 8) {
                int moved = 0;
                for (int dir = -1; dir <= 1; dir += 2) {
                    if (dir < 0 && b_byte[k] <= b_byte[k - 1] + (size_t)st + 64) continue;
                    if (dir > 0 && b_byte[k] + (size_t)st + 64 >= b_byte[k + 1]) continue;
                    size_t cand = (size_t)((ptrdiff_t)b_byte[k] + dir * st);
                    TokList t1 = {0}, t2 = {0};
                    size_t c1 = optimize_block(in, b_byte[k - 1], cand, mc, ref_it, &t1);
                    size_t c2 = optimize_block(in, cand, b_byte[k + 1], mc, ref_it, &t2);
                    if (c1 + c2 < bbits[k - 1] + bbits[k]) {
                        b_byte[k] = cand;
                        free(blks[k - 1].d); free(blks[k].d);
                        blks[k - 1] = t1; blks[k] = t2;
                        bbits[k - 1] = c1; bbits[k] = c2;
                        moved = 1;
                        break;
                    } else {
                        free(t1.d); free(t2.d);
                    }
                }
                if (!moved) break;
            }
        }
    }

    /* Son tam iterasyonla blokları yaz */
    bw_init(out_bw, n + 1024);
    for (int k = 0; k < n_blocks; k++) {
        TokList fin = {0};
        size_t fb = optimize_block(in, b_byte[k], b_byte[k + 1], mc, iters, &fin);
        if (fb < bbits[k]) { free(blks[k].d); blks[k] = fin; }
        else { free(fin.d); }
        write_block(out_bw, blks[k].d, blks[k].n, k == n_blocks - 1);
        free(blks[k].d);
    }
    bw_flush(out_bw);
    return out_bw->len;
}

static uint32_t read_u32_le(const uint8_t *p) {
    return (uint32_t)p[0] | ((uint32_t)p[1] << 8) | ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24);
}

static int collect_dex_splits(const uint8_t *in, size_t n, size_t *b_byte) {
    if (n < 112 || memcmp(in, "dex\n", 4) != 0) return 0;
    uint32_t map_off = read_u32_le(in + 52);
    if (map_off < 112 || (size_t)map_off + 4 > n) return 0;
    uint32_t cnt = read_u32_le(in + map_off);
    if (cnt == 0 || cnt > 64 || (size_t)map_off + 4 + (size_t)cnt * 12 > n) return 0;
    size_t pts[32];
    int np = 0;
    pts[np++] = 0;
    for (uint32_t i = 0; i < cnt && np < 28; i++) {
        const uint8_t *e = in + map_off + 4 + i * 12;
        uint32_t off = read_u32_le(e + 8);
        if (off > pts[np - 1] + 512 && (size_t)off + 512 < n) {
            pts[np++] = off;
        }
    }
    pts[np++] = n;
    if (np <= 2) return 0;
    memcpy(b_byte, pts, (size_t)np * sizeof(size_t));
    return np - 1;
}

int main(int argc, char **argv) {
    if (argc < 3) return 1;
    int iters = (argc >= 4) ? atoi(argv[3]) : 40;
    if (iters < 1) iters = 1;

    FILE *fi = fopen(argv[1], "rb");
    if (!fi) { perror("girdi"); return 1; }
    fseek(fi, 0, SEEK_END);
    size_t n = (size_t)ftell(fi);
    fseek(fi, 0, SEEK_SET);
    uint8_t *in = (uint8_t *)malloc(n ? n : 1);
    if (n && fread(in, 1, n, fi) != n) { perror("fread"); return 1; }
    fclose(fi);

    init_tables();
    BitWriter bw;
    bw_init(&bw, n + 1024);

    if (n == 0) {
        bw_put(&bw, 1, 1); bw_put(&bw, 1, 2); bw_put(&bw, 0, 7);
        bw_flush(&bw);
    } else {
        MatchCache mc;
        build_matches(in, n, &mc);

        TokList full = {0};
        optimize_block(in, 0, n, &mc, iters, &full);
        write_block(&bw, full.d, full.n, 1);
        bw_flush(&bw);

        size_t splits[32], b_byte[32];
        int n_blocks = 1;
        splits[0] = 0; splits[1] = full.n;
        while (n_blocks < 24) {
            size_t best_gain = 0, best_p = 0;
            int best_bi = -1;
            for (int bi = 0; bi < n_blocks; bi++) {
                size_t g = 0;
                size_t p = find_best_split(full.d, splits[bi], splits[bi + 1], &g);
                if (g > best_gain) { best_gain = g; best_p = p; best_bi = bi; }
            }
            if (best_bi < 0 || best_gain < 32) break;
            for (int j = n_blocks + 1; j > best_bi + 1; j--) splits[j] = splits[j - 1];
            splits[best_bi + 1] = best_p;
            n_blocks++;
        }

        b_byte[0] = 0;
        size_t pos = 0;
        int bi = 0;
        for (size_t ti = 0; ti < full.n; ti++) {
            while (bi + 1 < n_blocks && ti == splits[bi + 1]) b_byte[++bi] = pos;
            pos += (full.d[ti].dist == 0) ? 1 : (size_t)(full.d[ti].litlen - 256);
        }
        b_byte[n_blocks] = n;

        if (n_blocks > 1) {
            BitWriter bw_auto;
            refine_and_encode(in, n, &mc, b_byte, n_blocks, iters, &bw_auto);
            if (bw_auto.len < bw.len) { free(bw.buf); bw = bw_auto; }
            else { free(bw_auto.buf); }
        }

        /* DEX dosyalarında gerçek bölüm (map_list) sınırlarından başlayan ikinci aday */
        size_t dex_b[32];
        int dex_nb = collect_dex_splits(in, n, dex_b);
        if (dex_nb > 1) {
            BitWriter bw_dex;
            refine_and_encode(in, n, &mc, dex_b, dex_nb, iters, &bw_dex);
            if (bw_dex.len < bw.len) { free(bw.buf); bw = bw_dex; }
            else { free(bw_dex.buf); }
        }

        free(full.d); free(mc.m); free(mc.off);
    }

    FILE *fo = fopen(argv[2], "wb");
    if (!fo) { perror("cikti"); return 1; }
    if (bw.len && fwrite(bw.buf, 1, bw.len, fo) != bw.len) { perror("fwrite"); return 1; }
    fclose(fo);
    free(bw.buf); free(in);
    return 0;
}
