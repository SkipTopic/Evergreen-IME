package com.skiptopic.evergreen;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Compact read-only pinyin dictionary index loaded into one byte[] (pure Java, no SQLite).
 * Generated offline by tools/build_index.js into assets/pinyin.idx.
 * All sections stay in the loaded byte[]; values are read little-endian on demand.
 */
public final class PinyinIndex {

  public static final int MAX_RESULTS = 100;
  private static final int HEADER_SIZE = 36;
  private static final String INITIAL_LETTERS = "bpmfdtnlgkhjqxrzcsyw";

  private byte[] d;
  private int n;
  private int sampleCount;
  private int pyPoolOff, pyLenOff, pySampleOff, pyRankOff;
  private int hzPoolOff, hzLenOff, hzSampleOff;
  private int bucketKeysOff, bucketOffsOff, bucketIdsOff;
  private int bucketCount;
  private int sylCount;
  private int[] sylPos;
  private final char[] hzTmp = new char[16];

  private PinyinIndex() { }

  public static PinyinIndex load(InputStream raw) throws IOException {
    ByteArrayOutputStream bos = new ByteArrayOutputStream(1500000);
    byte[] buf = new byte[65536];
    int r;
    while ((r = raw.read(buf)) > 0) bos.write(buf, 0, r);
    byte[] data = bos.toByteArray();
    bos = null;
    raw.close();
    return fromBytes(data);
  }

  public static PinyinIndex fromBytes(byte[] data) throws IOException {
    if (data.length < HEADER_SIZE || data[0] != 'E' || data[1] != 'V' || data[2] != 'P' || data[3] != 'I') {
      throw new IOException("bad index magic");
    }
    PinyinIndex idx = new PinyinIndex();
    idx.d = data;
    int version = idx.i32(4);
    if (version != 1) throw new IOException("bad index version " + version);
    idx.n = idx.i32(8);
    int pyTotal = idx.i32(12);
    int hzTotal = idx.i32(16);
    idx.bucketCount = idx.i32(20);
    int bucketIdsTotal = idx.i32(24);
    int sylCount = idx.i32(28);
    idx.sampleCount = (idx.n + 15) / 16 + 1;

    // syllables (sorted lexicographically in the file) - positions recorded for binary-search checks
    idx.sylCount = sylCount;
    idx.sylPos = new int[sylCount];
    int o = HEADER_SIZE;
    for (int i = 0; i < sylCount; i++) {
      idx.sylPos[i] = o;
      int len = data[o] & 0xff;
      o += 1 + len;
    }
    idx.pyPoolOff = o;
    idx.pyLenOff = idx.pyPoolOff + pyTotal;
    idx.pySampleOff = idx.pyLenOff + idx.n;
    idx.pyRankOff = idx.pySampleOff + idx.sampleCount * 4;
    idx.hzPoolOff = idx.pyRankOff + idx.n * 2;
    idx.hzLenOff = idx.hzPoolOff + hzTotal * 2;
    idx.hzSampleOff = idx.hzLenOff + idx.n;
    idx.bucketKeysOff = idx.hzSampleOff + idx.sampleCount * 4;
    idx.bucketOffsOff = idx.bucketKeysOff + idx.bucketCount * 4;
    idx.bucketIdsOff = idx.bucketOffsOff + (idx.bucketCount + 1) * 4;
    int expectEnd = idx.bucketIdsOff + bucketIdsTotal * 2;
    if (expectEnd != data.length) throw new IOException("index size mismatch " + expectEnd + " vs " + data.length);
    return idx;
  }

  private int u8(int off) { return d[off] & 0xff; }

  private int u16(int off) {
    return (d[off] & 0xff) | ((d[off + 1] & 0xff) << 8);
  }

  private int i32(int off) {
    return (d[off] & 0xff) | ((d[off + 1] & 0xff) << 8)
        | ((d[off + 2] & 0xff) << 16) | ((d[off + 3] & 0xff) << 24);
  }

  // compares entry syllable at data position pos (len byte + ascii) with string s
  private int cmpSyl(int pos, String s) {
    int len = d[pos] & 0xff;
    int sl = s.length();
    int m = len < sl ? len : sl;
    for (int i = 0; i < m; i++) {
      int c = d[pos + 1 + i] & 0xff;
      int sc = s.charAt(i);
      if (c < sc) return -1;
      if (c > sc) return 1;
    }
    if (len == sl) return 0;
    return len < sl ? -1 : 1;
  }

  private boolean hasSyllable(String s) {
    int lo = 0, hi = sylCount;
    while (lo < hi) {
      int m = (lo + hi) >>> 1;
      int c = cmpSyl(sylPos[m], s);
      if (c < 0) lo = m + 1; else if (c > 0) hi = m; else return true;
    }
    return false;
  }

  private boolean isSyllablePrefix(String s) {
    int lo = 0, hi = sylCount;
    while (lo < hi) {
      int m = (lo + hi) >>> 1;
      if (cmpSyl(sylPos[m], s) < 0) lo = m + 1; else hi = m;
    }
    if (lo >= sylCount) return false;
    int pos = sylPos[lo];
    int len = d[pos] & 0xff;
    int sl = s.length();
    if (len < sl) return false;
    for (int i = 0; i < sl; i++) {
      if ((d[pos + 1 + i] & 0xff) != s.charAt(i)) return false;
    }
    return true;
  }

  public int size() {
    return n;
  }

  private int pyOffset(int idx) {
    int base = (idx >> 4) << 4;
    int off = i32(pySampleOff + (idx >> 4) * 4);
    for (int i = base; i < idx; i++) off += u8(pyLenOff + i);
    return pyPoolOff + off;
  }

  // -1 if entry < p, 0 if entry starts with p, 1 if entry > p and does not start with p
  private int cmpEntryPrefix(int idx, String p) {
    int len = u8(pyLenOff + idx);
    int off = pyOffset(idx);
    int plen = p.length();
    int m = len < plen ? len : plen;
    for (int i = 0; i < m; i++) {
      int c = d[off + i] & 0xff;
      int pc = p.charAt(i);
      if (c < pc) return -1;
      if (c > pc) return 1;
    }
    if (plen <= len) return 0;
    return -1;
  }

  private int lowerBound(String p) {
    int lo = 0, hi = n;
    while (lo < hi) {
      int m = (lo + hi) >>> 1;
      if (cmpEntryPrefix(m, p) < 0) lo = m + 1; else hi = m;
    }
    return lo;
  }

  private int upperBoundPrefix(String p) {
    int lo = 0, hi = n;
    while (lo < hi) {
      int m = (lo + hi) >>> 1;
      if (cmpEntryPrefix(m, p) <= 0) lo = m + 1; else hi = m;
    }
    return lo;
  }

  /** Returns the hanzi word for a frequency rank (0-based, smaller = more frequent). */
  public String hanzi(int rank) {
    int base = (rank >> 4) << 4;
    int off = i32(hzSampleOff + (rank >> 4) * 4);
    for (int i = base; i < rank; i++) off += u8(hzLenOff + i);
    int len = u8(hzLenOff + rank);
    int start = hzPoolOff + off * 2;
    for (int i = 0; i < len; i++) hzTmp[i] = (char) u16(start + i * 2);
    return new String(hzTmp, 0, len);
  }

  private int pyRankAt(int i) {
    return u16(pyRankOff + i * 2);
  }

  private static int encodeKey(String s) {
    int len = s.length();
    int k = len << 20;
    for (int i = 0; i < 4; i++) {
      int c;
      if (i < len) {
        int ch = s.charAt(i);
        if (ch < 'a' || ch > 'z') return -1;
        c = ch - 96;
      } else {
        c = 0;
      }
      k |= (c & 31) << (15 - i * 5);
    }
    return k;
  }

  /**
   * Looks up candidates for an input string (lowercase pinyin letters, no delimiter).
   * Fills outRanks (length >= MAX_RESULTS) with frequency ranks in display order
   * (exact-syllable matches first, then prefix matches, each by frequency rank ascending).
   */
  public int query(String input, int[] outRanks) {
    if (input == null) return 0;
    int len = input.length();
    if (len == 0) return 0;
    if (len <= 4) {
      int key = encodeKey(input);
      if (key >= 0) {
        int lo = 0, hi = bucketCount;
        while (lo < hi) {
          int m = (lo + hi) >>> 1;
          int v = i32(bucketKeysOff + m * 4);
          if (v < key) lo = m + 1; else hi = m;
        }
        if (lo < bucketCount && i32(bucketKeysOff + lo * 4) == key) {
          int from = i32(bucketOffsOff + lo * 4);
          int to = i32(bucketOffsOff + (lo + 1) * 4);
          int cnt = to - from;
          if (cnt > MAX_RESULTS) cnt = MAX_RESULTS;
          int base = bucketIdsOff + from * 2;
          for (int i = 0; i < cnt; i++) outRanks[i] = u16(base + i * 2);
          return cnt;
        }
        return 0;
      }
    }
    return queryGeneral(input, outRanks);
  }

  // ---------------------------------------------------------------- general path

  private static final class Pat {
    String[] toks;
    boolean exact;
    boolean initials;
    String q;
    Pat(String[] toks, boolean exact) {
      this.toks = toks;
      this.exact = exact;
      if (!exact) {
        boolean all = toks.length > 1;
        for (int i = 0; i < toks.length && all; i++) if (!toks[i].endsWith("*")) all = false;
        initials = all;
        if (initials) {
          for (int i = 0; i < toks.length; i++) toks[i] = toks[i].substring(0, toks[i].length() - 1);
          q = toks[0];
        } else {
          String last = toks[toks.length - 1];
          if (last.endsWith("*")) last = last.substring(0, last.length() - 1);
          if (toks.length > 1) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < toks.length - 1; i++) {
              if (i > 0) sb.append(' ');
              sb.append(toks[i]);
            }
            sb.append(' ').append(last);
            q = sb.toString();
          } else {
            q = last;
          }
        }
      } else {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < toks.length; i++) {
          if (i > 0) sb.append(' ');
          sb.append(toks[i]);
        }
        q = sb.toString();
      }
    }
  }

  private List<Pat> buildPats(String s) {
    List<Pat> exact = new ArrayList<Pat>();
    List<Pat> prefix = new ArrayList<Pat>();
    Set<String> seen = new HashSet<String>();
    int n = s.length();
    List<List<List<String>>> dp = new ArrayList<List<List<String>>>(n + 1);
    for (int i = 0; i <= n; i++) dp.add(null);
    List<List<String>> start = new ArrayList<List<String>>();
    start.add(new ArrayList<String>());
    dp.set(0, start);
    for (int i = 0; i < n; i++) {
      List<List<String>> cur = dp.get(i);
      if (cur == null) continue;
      for (int j = n; j > i; j--) {
        String sub = s.substring(i, j);
        if (!hasSyllable(sub)) continue;
        List<List<String>> next = dp.get(j);
        if (next == null) {
          next = new ArrayList<List<String>>();
          dp.set(j, next);
        }
        for (List<String> toks : cur) {
          if (next.size() >= 4) break;
          List<String> t = new ArrayList<String>(toks);
          t.add(sub);
          next.add(t);
        }
      }
    }
    List<List<String>> full = dp.get(n);
    if (full != null) {
      for (List<String> toks : full) {
        addPat(exact, seen, toks, true);
        List<String> pref = new ArrayList<String>(toks);
        int last = pref.size() - 1;
        pref.set(last, pref.get(last) + "*");
        addPat(prefix, seen, pref, false);
      }
    }
    for (int k = 0; k < n; k++) {
      List<List<String>> part = dp.get(k);
      if (part == null) continue;
      String rest = s.substring(k);
      if (!isSyllablePrefix(rest)) continue;
      for (List<String> toks : part) {
        List<String> pref = new ArrayList<String>(toks);
        pref.add(rest + "*");
        addPat(prefix, seen, pref, false);
      }
    }
    List<String> units = splitInitials(s);
    if (units != null) {
      List<String> toks = new ArrayList<String>();
      for (String u : units) toks.add(u + "*");
      addPat(prefix, seen, toks, false);
    }
    List<Pat> out = new ArrayList<Pat>(exact.size() + prefix.size());
    out.addAll(exact);
    out.addAll(prefix);
    return out;
  }

  private void addPat(List<Pat> list, Set<String> seen, List<String> tokens, boolean isExact) {
    StringBuilder raw = new StringBuilder();
    for (int i = 0; i < tokens.size(); i++) {
      if (i > 0) raw.append(' ');
      raw.append(tokens.get(i));
    }
    String key = (isExact ? "E:" : "P:") + raw;
    if (seen.contains(key)) return;
    seen.add(key);
    list.add(new Pat(tokens.toArray(new String[tokens.size()]), isExact));
  }

  private List<String> splitInitials(String s) {
    List<String> units = new ArrayList<String>();
    int i = 0;
    while (i < s.length()) {
      String u = null;
      if (i + 2 <= s.length()) {
        String two = s.substring(i, i + 2);
        if (two.equals("zh") || two.equals("ch") || two.equals("sh")) u = two;
      }
      if (u == null) {
        char ch = s.charAt(i);
        if (INITIAL_LETTERS.indexOf(ch) < 0) return null;
        u = String.valueOf(ch);
      }
      if (!isSyllablePrefix(u)) return null;
      units.add(u);
      i += u.length();
    }
    return units.isEmpty() ? null : units;
  }

  private boolean initMatch(int sylStart, int sylLen, String token) {
    int tl = token.length();
    if (tl == 0 || sylLen == 0) return false;
    if ((d[sylStart] & 0xff) != token.charAt(0)) return false;
    if (tl == 1) return true;
    if (tl == 2) {
      if (sylLen < 2) return false;
      return (d[sylStart + 1] & 0xff) == token.charAt(1);
    }
    return false;
  }

  private final int[] sylStarts = new int[16];

  private boolean initialsMatch(int idx, Pat p) {
    int len = u8(pyLenOff + idx);
    int off = pyOffset(idx);
    int ns = 0;
    sylStarts[ns++] = off;
    for (int i = 0; i < len; i++) {
      if ((d[off + i] & 0xff) == ' ') {
        if (ns < sylStarts.length) sylStarts[ns++] = off + i + 1;
      }
    }
    String[] tf = p.toks;
    int k = tf.length;
    if (ns < k) return false;
    int firstLen = (ns > 1 ? sylStarts[1] - 1 : off + len) - sylStarts[0];
    if (!initMatch(sylStarts[0], firstLen, tf[0])) return false;
    boolean ftsOk = false;
    for (int ps = 0; ps + k <= ns && !ftsOk; ps++) {
      boolean ok = true;
      for (int r = 0; r < k; r++) {
        int st = sylStarts[ps + r];
        int en = (ps + r + 1 < ns) ? sylStarts[ps + r + 1] - 1 : off + len;
        if (!initMatch(st, en - st, tf[r])) { ok = false; break; }
      }
      if (ok) ftsOk = true;
    }
    if (!ftsOk) return false;
    int gi = 1;
    for (int j = 1; j < ns && gi < k; j++) {
      int st = sylStarts[j];
      int en = (j + 1 < ns) ? sylStarts[j + 1] - 1 : off + len;
      if (initMatch(st, en - st, tf[gi])) gi++;
    }
    return gi == k;
  }

  private int[] buf = new int[512];
  private int bufCount;

  private void addMatch(int r) {
    if (bufCount >= buf.length) {
      int[] nb = new int[buf.length * 2];
      System.arraycopy(buf, 0, nb, 0, bufCount);
      buf = nb;
    }
    buf[bufCount++] = r;
  }

  private int queryGeneral(String input, int[] outRanks) {
    List<Pat> pats = buildPats(input);
    if (pats.isEmpty()) return 0;
    List<Pat> exact = new ArrayList<Pat>();
    List<Pat> prefix = new ArrayList<Pat>();
    for (int i = 0; i < pats.size(); i++) {
      Pat p = pats.get(i);
      if (p.exact) exact.add(p); else prefix.add(p);
    }
    int out = 0;
    if (!exact.isEmpty()) {
      collect(exact);
      out = emitSorted(outRanks, out, null, 0);
    }
    if (out < MAX_RESULTS && !prefix.isEmpty()) {
      collect(prefix);
      out = emitSorted(outRanks, out, outRanks, out);
    }
    return out;
  }

  private void collect(List<Pat> list) {
    bufCount = 0;
    for (int pi = 0; pi < list.size(); pi++) {
      Pat p = list.get(pi);
      if (p.initials) {
        int lo = lowerBound(p.q);
        int hi = upperBoundPrefix(p.q);
        for (int i = lo; i < hi; i++) {
          if (initialsMatch(i, p)) addMatch(pyRankAt(i));
        }
        continue;
      }
      int lo = lowerBound(p.q);
      int hi = upperBoundPrefix(p.q);
      int qlen = p.q.length();
      for (int i = lo; i < hi; i++) {
        int len = u8(pyLenOff + i);
        if (p.exact && len > qlen) {
          int off = pyOffset(i);
          if ((d[off + qlen] & 0xff) != ' ') continue;
        }
        addMatch(pyRankAt(i));
      }
    }
  }

  private int emitSorted(int[] outRanks, int outCount, int[] existing, int existingCount) {
    if (bufCount == 0) return outCount;
    java.util.Arrays.sort(buf, 0, bufCount);
    int prev = -1;
    for (int i = 0; i < bufCount && outCount < MAX_RESULTS; i++) {
      int r = buf[i];
      if (r == prev) continue;
      prev = r;
      boolean dup = false;
      if (existing != null) {
        for (int k = 0; k < existingCount; k++) if (existing[k] == r) { dup = true; break; }
      }
      if (dup) continue;
      outRanks[outCount++] = r;
    }
    return outCount;
  }
}
