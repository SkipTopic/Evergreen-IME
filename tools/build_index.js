#!/usr/bin/env node
/*
 * Offline generator for assets/pinyin.idx (compact in-memory pinyin index for Evergreen IME).
 * Reads assets/trime.db via sqlite3 CLI and writes assets/pinyin.idx.
 * Usage: node tools/build_index.js [path-to-sqlite3.exe]
 * (run from repo root or tools dir; sqlite3.exe default: sqlite3 on PATH or D:\Android\sdk\platform-tools\sqlite3.exe)
 */
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const root = path.resolve(__dirname, '..');
const dbRel = '../assets/trime.db';
let sqlite = process.argv[2] || process.env.SQLITE3 || 'sqlite3';
function runSql(sql) {
  try {
    return execFileSync(sqlite, [dbRel, sql], { cwd: __dirname, encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });
  } catch (e) {
    if (!process.argv[2] && !process.env.SQLITE3) {
      sqlite = 'D:\\Android\\sdk\\platform-tools\\sqlite3.exe';
      return execFileSync(sqlite, [dbRel, sql], { cwd: __dirname, encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });
    }
    throw e;
  }
}

const lines = runSql('select rowid, hz, py from pinyin order by rowid').split(/\r?\n/).filter(Boolean);
const rows = lines.map(l => {
  const i = l.indexOf('|'), j = l.indexOf('|', i + 1);
  return { id: +l.slice(0, i), hz: l.slice(i + 1, j), py: l.slice(j + 1) };
});
const N = rows.length;
for (let i = 0; i < N; i++) if (rows[i].id !== i + 1) throw new Error('rowid not contiguous at ' + i + ': ' + rows[i].id);
const schema = JSON.parse(runSql('select full from schema limit 1').trim());
const syllablesStr = schema.trime.syllable;
const syllables = new Set(syllablesStr.split('|').filter(Boolean));
const sylPrefixes = new Set();
for (const w of syllables) for (let i = 1; i <= w.length; i++) sylPrefixes.add(w.slice(0, i));
const INITIAL_LETTERS = 'bpmfdtnlgkhjqxrzcsyw';

// ---- syllable helpers ----
function initialOf(syl) { return (syl.startsWith('zh') || syl.startsWith('ch') || syl.startsWith('sh')) ? syl.slice(0, 2) : syl[0]; }
const initUnits = rows.map(r => r.py.split(' ').map(initialOf)); // per rank: array of full syllable initials
const initKey = initUnits.map(u => u.join(' '));
const pySyl = rows.map(r => r.py.split(' '));

function splitInitials(s) {
  const units = [];
  let i = 0;
  while (i < s.length) {
    let u = null;
    if (i + 2 <= s.length) { const two = s.slice(i, i + 2); if (two === 'zh' || two === 'ch' || two === 'sh') u = two; }
    if (u === null) { const ch = s[i]; if (INITIAL_LETTERS.indexOf(ch) < 0) return null; u = ch; }
    if (!sylPrefixes.has(u)) return null;
    units.push(u); i += u.length;
  }
  return units.length ? units : null;
}
function buildPatterns(s) {
  const exact = [], prefix = [], seen = new Set();
  function add(list, tokens, isExact) {
    const raw = tokens.join(' ');
    const key = (isExact ? 'E:' : 'P:') + raw;
    if (seen.has(key)) return;
    seen.add(key);
    list.push({ tokens: tokens.slice(), raw, exact: isExact });
  }
  const n = s.length;
  const dp = new Array(n + 1).fill(null);
  dp[0] = [[]];
  for (let i = 0; i < n; i++) {
    const cur = dp[i]; if (!cur) continue;
    for (let j = n; j > i; j--) {
      const sub = s.slice(i, j);
      if (!syllables.has(sub)) continue;
      let next = dp[j]; if (!next) { next = []; dp[j] = next; }
      for (const toks of cur) {
        if (next.length >= 4) break;
        next.push(toks.concat([sub]));
      }
    }
  }
  const full = dp[n];
  if (full) for (const toks of full) {
    add(exact, toks, true);
    const pref = toks.slice(); pref[pref.length - 1] += '*';
    add(prefix, pref, false);
  }
  for (let k = 0; k < n; k++) {
    const part = dp[k]; if (!part) continue;
    const rest = s.slice(k);
    if (!sylPrefixes.has(rest)) continue;
    for (const toks of part) add(prefix, toks.concat([rest + '*']), false);
  }
  const units = splitInitials(s);
  if (units) add(prefix, units.map(u => u + '*'), false);
  return { exact, prefix };
}

// ---- sorted pinyin table ----
const sorted = rows.map(r => ({ py: r.py, rank: r.id - 1 })).sort((a, b) => a.py < b.py ? -1 : a.py > b.py ? 1 : a.rank - b.rank);
const sortedPy = sorted.map(e => e.py);
const sortedRank = sorted.map(e => e.rank);
function lowerBound(q) { let lo = 0, hi = sorted.length; while (lo < hi) { const m = (lo + hi) >> 1; if (sortedPy[m] < q) lo = m + 1; else hi = m; } return lo; }
function upperPrefix(q) { let lo = lowerBound(q), hi = sorted.length; while (lo < hi) { const m = (lo + hi) >> 1; if (sortedPy[m].startsWith(q)) lo = m + 1; else hi = m; } return lo; }
const loCache = new Map(); // prefix -> [lo, hi] (generator only)

function initialMatch(rank, tf) {
  // mirrors Dictionary FTS+glob semantics for initials patterns:
  // glob: first syllable startsWith tf[0] and later tokens are a subsequence of later syllables' initials
  // FTS phrase: tf appears consecutively anywhere
  const u = initUnits[rank];
  if (u.length < tf.length || !u[0].startsWith(tf[0])) return false;
  let ftsOk = false;
  for (let p = 0; p + tf.length <= u.length && !ftsOk; p++) {
    let ok = true;
    for (let r = 0; r < tf.length; r++) if (!u[p + r].startsWith(tf[r])) { ok = false; break; }
    if (ok) ftsOk = true;
  }
  if (!ftsOk) return false;
  let gi = 1;
  for (let j = 1; j < u.length && gi < tf.length; j++) if (u[j].startsWith(tf[gi])) gi++;
  return gi === tf.length;
}

// returns final candidate rank list (<=100) for input s; mirrors SQLite path
function queryFinal(s) {
  const { exact, prefix } = buildPatterns(s);
  if (!exact.length && !prefix.length) return [];
  const exactSet = new Set();
  let exactList = [];
  function run(list, prio) {
    const out = new Set();
    for (const p of list) {
      const toks = p.tokens;
      if (!p.exact && toks.length > 1 && toks.every(t => t.endsWith('*'))) {
        const tf = toks.map(t => t.slice(0, -1));
        const key = '\u0001' + tf.join(' ');
        let rng = loCache.get(key);
        if (!rng) { rng = [lowerBound(tf[0]), upperPrefix(tf[0])]; loCache.set(key, rng); }
        for (let i = rng[0]; i < rng[1]; i++) {
          const rank = sortedRank[i];
          if (out.has(rank)) continue;
          if (initialMatch(rank, tf)) out.add(rank);
        }
        continue;
      }
      let q, boundary = false;
      if (p.exact) { q = p.raw; boundary = true; }
      else {
        const last = toks[toks.length - 1];
        const pref = last.endsWith('*') ? last.slice(0, -1) : last;
        q = (toks.length > 1 ? toks.slice(0, -1).join(' ') + ' ' : '') + pref;
      }
      let rng = loCache.get(q);
      if (!rng) { rng = [lowerBound(q), upperPrefix(q)]; loCache.set(q, rng); }
      for (let i = rng[0]; i < rng[1]; i++) {
        const py = sortedPy[i];
        if (boundary && py.length > q.length && py[q.length] !== ' ') continue;
        out.add(sortedRank[i]);
      }
    }
    return [...out].sort((a, b) => a - b);
  }
  if (exact.length) {
    exactList = run(exact, 0).slice(0, 100);
    for (const r of exactList) exactSet.add(r);
  }
  let result = exactList;
  if (result.length < 100 && prefix.length) {
    const prefList = run(prefix, 1);
    for (const r of prefList) {
      if (result.length >= 100) break;
      if (!exactSet.has(r)) result.push(r);
    }
  }
  return result;
}

// ---- short-input buckets (inputs length 1..4 over a-z) ----
const letters = 'abcdefghijklmnopqrstuvwxyz';
const bucketKeys = [], bucketLists = [];
let bucketIdsTotal = 0, bucketMax = 0;
function encodeKey(s) {
  let k = s.length << 20;
  for (let i = 0; i < 4; i++) {
    const c = i < s.length ? s.charCodeAt(i) - 96 : 0;
    k |= (c & 31) << (15 - i * 5);
  }
  return k;
}
function enumerate(pref, depth) {
  if (depth > 0) {
    const res = queryFinal(pref);
    if (res.length) {
      bucketKeys.push(encodeKey(pref));
      bucketLists.push(res);
      bucketIdsTotal += res.length;
      if (res.length > bucketMax) bucketMax = res.length;
    }
  }
  if (depth === 4) return;
  for (let i = 0; i < 26; i++) enumerate(pref + letters[i], depth + 1);
}
const tEnum = Date.now();
enumerate('', 0);
// sort buckets by key
const order = bucketKeys.map((k, i) => i).sort((a, b) => bucketKeys[a] - bucketKeys[b]);
const bKeys = order.map(i => bucketKeys[i]);
const bLists = order.map(i => bucketLists[i]);
const B = bKeys.length;
const bOffs = new Array(B + 1); bOffs[0] = 0;
for (let i = 0; i < B; i++) bOffs[i + 1] = bOffs[i] + bLists[i].length;
if (bOffs[B] !== bucketIdsTotal) throw new Error('bucket offset mismatch');
console.log('buckets=' + B + ' ids=' + bucketIdsTotal + ' max=' + bucketMax + ' enumMs=' + (Date.now() - tEnum));

// ---- write binary index ----
function writeIndex(outPath) {
  const pyTotal = rows.reduce((a, r) => a + r.py.length, 0);
  const hzChars = rows.reduce((a, r) => a + r.hz.length, 0);
  const sampleCount = Math.ceil(N / 16) + 1;
  const headerSize = 4 * 9; // magic(4) ver(4) N(4) pyTotal(4) hzTotal(4) bucketCount(4) bucketIdsTotal(4) sylCount(4) reserved(4)
  let size = headerSize;
  // syllables (sorted lexicographically, deduped, for binary-search membership checks)
  let sylBytes = 0;
  const sylArr = syllablesStr.split('|').filter(Boolean);
  const sylSorted = [...new Set(sylArr)].sort();
  const sylCount = sylSorted.length;
  for (const w of sylSorted) sylBytes += 1 + Buffer.byteLength(w, 'ascii');
  size += sylBytes;
  size += pyTotal + N + sampleCount * 4 + N * 2;            // py pool, pyLen, pySample, pyRank
  size += hzChars * 2 + N + sampleCount * 4;                // hz pool(utf16le), hzLen, hzSample
  size += B * 4 + (B + 1) * 4 + bucketIdsTotal * 2;         // bucket keys, offs, ids
  const buf = Buffer.alloc(size);
  let o = 0;
  o = buf.write('EVPI', o, 'ascii');
  buf.writeUInt32LE(1, o); o += 4;
  buf.writeUInt32LE(N, o); o += 4;
  buf.writeUInt32LE(pyTotal, o); o += 4;
  buf.writeUInt32LE(hzChars, o); o += 4;
  buf.writeUInt32LE(B, o); o += 4;
  buf.writeUInt32LE(bucketIdsTotal, o); o += 4;
  buf.writeUInt32LE(sylCount, o); o += 4;
  buf.writeUInt32LE(0, o); o += 4;
  for (const w of sylSorted) { buf.writeUInt8(w.length, o); o += 1; o += buf.write(w, o, 'ascii'); }
  // py sorted table
  const pySamples = new Array(sampleCount);
  let acc = 0;
  for (let i = 0; i < N; i++) {
    if (i % 16 === 0) pySamples[i / 16] = acc;
    acc += sortedPy[i].length;
  }
  pySamples[sampleCount - 1] = acc;
  // Section: pyPool
  let acc2 = 0;
  for (let i = 0; i < N; i++) { o += buf.write(sortedPy[i], o, 'ascii'); acc2 += sortedPy[i].length; }
  if (acc2 !== pyTotal) throw new Error('pyTotal mismatch');
  // pyLen
  for (let i = 0; i < N; i++) buf.writeUInt8(sortedPy[i].length, o + i);
  o += N;
  // pySample
  for (let i = 0; i < sampleCount; i++) { buf.writeInt32LE(pySamples[i], o); o += 4; }
  // pyRank
  for (let i = 0; i < N; i++) { buf.writeUInt16LE(sortedRank[i], o); o += 2; }
  // hzPool (UTF-16LE)
  const hzSamples = new Array(sampleCount);
  let hacc = 0;
  for (let i = 0; i < N; i++) {
    if (i % 16 === 0) hzSamples[i / 16] = hacc;
    const hz = rows[i].hz;
    for (let j = 0; j < hz.length; j++) { buf.writeUInt16LE(hz.charCodeAt(j), o); o += 2; }
    hacc += hz.length;
  }
  hzSamples[sampleCount - 1] = hacc;
  if (hacc !== hzChars) throw new Error('hzTotal mismatch');
  // hzLen (chars)
  for (let i = 0; i < N; i++) buf.writeUInt8(rows[i].hz.length, o + i);
  o += N;
  // hzSample
  for (let i = 0; i < sampleCount; i++) { buf.writeInt32LE(hzSamples[i], o); o += 4; }
  // buckets
  for (let i = 0; i < B; i++) { buf.writeInt32LE(bKeys[i], o); o += 4; }
  for (let i = 0; i <= B; i++) { buf.writeInt32LE(bOffs[i], o); o += 4; }
  for (let i = 0; i < B; i++) for (const r of bLists[i]) { buf.writeUInt16LE(r, o); o += 2; }
  if (o !== size) throw new Error('size mismatch ' + o + ' vs ' + size);
  fs.writeFileSync(outPath, buf);
  console.log('wrote ' + outPath + ' (' + size + ' bytes, ' + (size / 1024).toFixed(0) + ' KB): N=' + N +
    ' py=' + pyTotal + ' hzChars=' + hzChars + ' buckets=' + B + ' bucketIds=' + bucketIdsTotal);
}
writeIndex(path.join(root, 'assets', 'pinyin.idx'));
