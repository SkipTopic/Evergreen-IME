/*
 * Copyright 2010 Google Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.skiptopic.evergreen;

import android.content.Context;
//import android.util.Log;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import java.util.regex.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Reads a word-dictionary and provides word-suggestions as a list of characters
 * for the specified input.
 */
public class Dictionary {

  private SQLiteDatabase mDatabase;
  private DictionaryHelper mHelper;
  private final SharedPreferences preferences;
  private Context mContext;
  private volatile PinyinIndex pinyinIndex;
  private static volatile PinyinIndex sSharedIndex;
  private static volatile boolean sIndexLoading;

  private Map<String,Object> mSchema, mDefaultSchema;
  private Object keyboard;
  private String table;
  private String delimiter, alphabet, initials;

  private Pattern syllableP, autoSelectSyllableP, fuzzyP[];
  private Set<String> syllables, syllablePrefixes;
  private String[][] preeditRule, spellRule, lookupRule, commentRule, fuzzyRule;
  private String[]  namedFuzzyRules;
  private boolean[] fuzzyRulesPref;
  private final Map<String[][], Pattern[]> rulePatterns = new IdentityHashMap<String[][], Pattern[]>();
  private boolean commitPy, sc, fullPy, single, association, pyPrompt, keyboardPreview;

  protected Dictionary(Context context) {
    mContext = context;
    preferences = PreferenceManager.getDefaultSharedPreferences(context);
    initDefaultSchema(context);
    mHelper = new DictionaryHelper(context);
    refreshSettings();
  }

  public void refreshSettings() {
    commitPy = preferences.getBoolean("pref_commit_py", false);
    sc = preferences.getBoolean("pref_sc", false);
    fullPy = preferences.getBoolean("pref_full_py", false);
    single = preferences.getBoolean("pref_single", false);
    association = preferences.getBoolean("pref_association", false);
    pyPrompt = preferences.getBoolean("pref_py_prompt", false);
    keyboardPreview = preferences.getBoolean("pref_keyboard_preview", true);
  }

  private static Object jsonToJava(Object o) {
    if (o instanceof JSONObject) {
      JSONObject jo = (JSONObject)o;
      Map<String,Object> m = new HashMap<String,Object>();
      Iterator<String> it = jo.keys();
      while (it.hasNext()) {
        String k = it.next();
        m.put(k, jsonToJava(jo.opt(k)));
      }
      return m;
    }
    if (o instanceof JSONArray) {
      JSONArray ja = (JSONArray)o;
      List<Object> l = new ArrayList<Object>(ja.length());
      for (int i = 0; i < ja.length(); i++) l.add(jsonToJava(ja.opt(i)));
      return l;
    }
    if (o == JSONObject.NULL) return null;
    return o;
  }

  public void init(Context context) {
    mContext = context;
    mDatabase = mHelper.getReadableDatabase();
    initSchema();
    startIndexLoad();
  }

  /** Loads the compact in-memory pinyin index (assets/pinyin.idx) on a background thread. */
  private void startIndexLoad() {
    if (pinyinIndex != null || sSharedIndex != null || sIndexLoading) return;
    sIndexLoading = true;
    final Context ctx = mContext;
    Thread t = new Thread(new Runnable() {
      public void run() {
        try {
          byte[] data = readAsset(ctx, "pinyin.idx");
          PinyinIndex loaded = PinyinIndex.fromBytes(data);
          sSharedIndex = loaded;
          pinyinIndex = loaded;
        } catch (Throwable e) {
          Log.e("Evergreen", "pinyin.idx load failed", e);
        }
      }
    }, "pinyin-index-load");
    t.setPriority(Thread.MIN_PRIORITY);
    t.start();
  }

  private static byte[] readAsset(Context ctx, String name) throws IOException {
    android.content.res.AssetFileDescriptor afd = null;
    InputStream in = null;
    try {
      int expected = -1;
      // Uncompressed asset: openFd gives direct slice of the APK; fall back to open().
      try {
        afd = ctx.getAssets().openFd(name);
        long len = afd.getLength();
        if (len > 0 && len < 8000000) expected = (int) len;
        in = afd.createInputStream();
      } catch (Exception e) {
        in = ctx.getAssets().open(name);
      }
      byte[] data = new byte[expected > 0 ? expected : 1500000];
      int got = 0;
      while (expected < 0 ? true : got < expected) {
        if (got == data.length) {
          byte[] nb = new byte[data.length + 65536];
          System.arraycopy(data, 0, nb, 0, got);
          data = nb;
        }
        int r = in.read(data, got, data.length - got);
        if (r < 0) break;
        got += r;
      }
      if (expected >= 0 && got != expected) throw new IOException("short asset read " + got + "/" + expected);
      if (got == data.length) return data;
      byte[] trimmed = new byte[got];
      System.arraycopy(data, 0, trimmed, 0, got);
      return trimmed;
    } finally {
      if (in != null) try { in.close(); } catch (IOException ignored) { }
      if (afd != null) try { afd.close(); } catch (IOException ignored) { }
    }
  }

  private PinyinIndex getIndexFor(String s) {
    PinyinIndex idx = pinyinIndex;
    if (idx == null) idx = sSharedIndex;
    if (idx == null) return null;
    if (syllables == null || syllables.isEmpty()) return null;
    if (lookupRule != null || fuzzyRule != null) return null;
    if (hasDelimiter()) return null;
    if (single || pyPrompt) return null;
    return idx;
  }

  public DictionaryHelper getHelper() {
    return mHelper;
  }

  private void initDefaultSchema(Context context) {
    InputStream is = null;
    try {
      is = context.getAssets().open("default.json");
      ByteArrayOutputStream bos = new ByteArrayOutputStream();
      byte[] buf = new byte[4096];
      int n;
      while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
      String json = new String(bos.toByteArray(), "UTF-8");
      mDefaultSchema = (Map<String,Object>)jsonToJava(new JSONObject(new JSONTokener(json)));
    } catch (Exception e) {
      throw new RuntimeException("Error load default.json", e);
    } finally {
      if (is != null) try { is.close(); } catch (IOException ignored) { }
    }
  }

  public boolean isAlphabet(CharSequence cs, boolean hasComposingText) {
    if (alphabet == null) return false;
    if (!hasComposingText && initials != null && cs.length() == 1 && initials.indexOf(cs.charAt(0)) < 0) return false;
    for (int i = 0; i < cs.length(); i++) {
      if (alphabet.indexOf(cs.charAt(i)) < 0) return false;
    }
    return true;
  }

  private boolean isSyllable(String s) {
    if (syllableP == null) return true;
    if (!hasDelimiter()) return syllableP.matcher(s).matches();
    String[] ss = s.split(getDelimiter());
    for (String i: ss) if(!syllableP.matcher(i).matches()) return false;
    return true;
  }

  public boolean isAutoSelect(CharSequence s) {
    return (autoSelectSyllableP != null) && autoSelectSyllableP.matcher(s).matches();
  }

  public String correctSpell(String r, CharSequence text) {
    String s = translate(r + text, spellRule);
    if (syllables != null && !syllables.isEmpty()) {
      // 汉语拼音：先一直留在组字区，由 getWord() 自动切分音节，不再逐音节自动上屏
      if (alphabet == null) return null;
      for (int i = 0; i < s.length(); i++) {
        if (alphabet.indexOf(s.charAt(i)) < 0) return null;
      }
      return s;
    }
    if (isSyllable(s)) return s;
    if (hasDelimiter()) {
      s = translate(r + getDelimiter() + text, spellRule);
      if (isSyllable(s)) return s;
    }
    return null;
  }

  private String fuzzyText(String s) {
    if (fuzzyRule == null) return s;
    int n = fuzzyRule.length;
    if (n == 0) return s;
    StringBuilder r = new StringBuilder(s);
    ArrayList<Integer> b = new ArrayList<Integer>();
    ArrayList<Integer> bn = new ArrayList<Integer>();
    ArrayList<String> fuzzyList =  new ArrayList<String>();
    if (fuzzyRulesPref != null) {
      for (int i = 0; i < fuzzyRulesPref.length; i++) {
        if (fuzzyRulesPref[i]) fuzzyList.add(namedFuzzyRules[i]);
      }
    }
    for (int j=0; j<n; j++){
      String[] rule = fuzzyRule[j];
      if (rule[0].length() == 0 || fuzzyList.contains(rule[0])) {
        Matcher m = fuzzyP[j].matcher(s);
        while(m.find()) {
          b.add(j);
          bn.add(m.start());
        }
      }
    }
    int cnt = b.size();
    if (cnt == 0 || cnt > 6) return s;
    String p = s;
    for (int i = 1;  i < (1 << cnt); i++) {
      p = s;
      for (int j = 0; j < cnt; j++) {
        int bj = b.get(j);
        int bnj = bn.get(j);
        String[] rule = fuzzyRule[bj];
        if ((i & (1 << j)) != 0) {
          StringBuffer sb = new StringBuffer(p.length());
          Matcher m = fuzzyP[bj].matcher(p);
          if (m.find(bnj)) m.appendReplacement(sb, rule[2]);
          m.appendTail(sb);
          m.reset();
          p = sb.toString();
        }
      }
      r.append(" OR ");
      r.append(p);
    }
    return r.toString();
  }

  private String translate(String s, String[][] rules) {
    if (rules == null) return s;
    Pattern[] patterns = rulePatterns.get(rules);
    for (int i = 0; i < rules.length; i++) {
      String[] rule = rules[i];
      if (rule[0].contentEquals("xlit")) {
        String[] rulea = rule[1].split(rule[1].contains("|") ? "\\|" : "");
        String[] ruleb = rule[2].split(rule[2].contains("|") ? "\\|" : "");
        int n = rulea.length;
        if (n == ruleb.length) {
          for (int j = 0; j < n; j++) if (rulea[j].length() > 0) s = s.replace(rulea[j], ruleb[j]);
        }
      } else {
        s = patterns[i].matcher(s).replaceAll(rule[2]);
      }
    }
    return s;
  }

  private String[][] getRule(String k1, String k2) {
    List<String> rule = (List<String>)getValue(k1, k2);
    if (rule!=null && rule.size() > 0) {
      int n = rule.size();
      String[][] rules = new String[n][];
      Pattern[] patterns = new Pattern[n];
      for(int i = 0; i < n; i++) {
        String s = rule.get(i);
        rules[i] = s.split(s.contains(" ") ? " " : "(?<!\\\\)/", 4);
        for(int j = 0; j < rules[i].length; j++)
          rules[i][j] = rules[i][j].replace("\\/","/");
        if (!rules[i][0].contentEquals("xlit")) patterns[i] = Pattern.compile(rules[i][1]);
      }
      rulePatterns.put(rules, patterns);
      return rules;
    }
    return null;
  }

  public void setFuzzyRule( int which, boolean isChecked) {
    fuzzyRulesPref[which] = isChecked;
    StringBuilder s = new StringBuilder();
    for(boolean b: fuzzyRulesPref) s.append( b ? "1" : "0");

    SharedPreferences.Editor edit = preferences.edit();
    edit.putString(String.format("fuzzy%d", getSchemaId()), s.toString());
    edit.commit();
  }

  private void initNamedFuzzyRule() {
    ArrayList<String> fuzzyList = new ArrayList<String>();
    if (fuzzyRule != null) {
      for(String[] i: fuzzyRule) {
        if(i[0].length() > 0) {
          if (!fuzzyList.contains(i[0])) fuzzyList.add(i[0]);
        }
      }
    }
    if (fuzzyList.size()>0) {
      fuzzyRulesPref =  new boolean[fuzzyList.size()];
      namedFuzzyRules = new String[fuzzyList.size()];
      fuzzyList.toArray(namedFuzzyRules);
      String s = preferences.getString(String.format("fuzzy%d", getSchemaId()), "");
      if (s.length() > 0) {
        for(int i = 0; i < s.length(); i++) fuzzyRulesPref[i] = (s.charAt(i) == '1');
      }
    } else {
      namedFuzzyRules = null;
      fuzzyRulesPref = null;
    }
  }

  public String[] getNamedFuzzyRules() {
    return namedFuzzyRules;
  }

  public boolean[] getFuzzyRulesPref() {
    return fuzzyRulesPref;
  }

  private Object getValue(String k1) {
    if (mSchema.containsKey(k1)) return mSchema.get(k1);
    if (mDefaultSchema.containsKey(k1)) return mDefaultSchema.get(k1);
    return null;
  }

  private Object getValue(String k1, String k2) {
    Map<String, Object> m;
    if (mSchema.containsKey(k1)) {
      m = (Map<String, Object>)mSchema.get(k1);
      if (m != null && m.containsKey(k2)) return m.get(k2);
    }
    if (mDefaultSchema.containsKey(k1)) {
      m = (Map<String, Object>)mDefaultSchema.get(k1);
      if (m != null && m.containsKey(k2)) return m.get(k2);
    }
    return null;
  }

  private Object getDefaultValue(String k1, String k2, Object o) {
    Object ret = getValue(k1, k2);
    return (ret != null) ? ret : o;
  }

  private void initSchema() {
    int id = getSchemaId();
    Cursor cursor = query(String.format("select * from schema where _id = %d", id), null);
    if (cursor == null) return;
    try {
      mSchema = (Map<String,Object>)jsonToJava(new JSONObject(cursor.getString(cursor.getColumnIndex("full"))));
    } catch (Exception e) {
      throw new RuntimeException("Error load schema", e);
    } finally {
      cursor.close();
    }

    delimiter = (String)getValue("speller", "delimiter");
    alphabet = (String)getValue("speller", "alphabet");
    initials = (String)getValue("speller", "initials");
    preeditRule = getRule("translator", "preedit_format");
    commentRule = getRule("translator", "comment_format");
    table = (String)getValue("translator", "dictionary");

    String a = (String)getValue("trime", "syllable");
    syllableP = (a!=null) ? Pattern.compile(a) : null;
    syllables = new HashSet<String>();
    syllablePrefixes = new HashSet<String>();
    if (a != null && a.matches("[a-z|]+")) {
      for (String w : a.split("\\|")) {
        if (w.length() == 0) continue;
        syllables.add(w);
        for (int i = 1; i <= w.length(); i++) syllablePrefixes.add(w.substring(0, i));
      }
    }
    a = (String) getValue("trime", "auto_select_syllable");
    autoSelectSyllableP = (a!=null) ? Pattern.compile(a) : null;
    spellRule = getRule("trime", "spell");
    lookupRule = getRule("trime", "lookup");
    fuzzyRule = getRule("trime", "fuzzy");
    if (fuzzyRule != null) {
      fuzzyP = new Pattern[fuzzyRule.length];
      for (int i = 0; i < fuzzyRule.length; i++) fuzzyP[i] = Pattern.compile(fuzzyRule[i][1]);
    } else {
      fuzzyP = null;
    }
    keyboard = (Object)getValue("trime", "keyboard");
    initNamedFuzzyRule();
  }

  public Object getKeyboards() {
    return keyboard;
  }

  public String getSchemaTitle() {
    StringBuilder sb = new StringBuilder();
    for(String i: new String[]{"name", "version"}) {
        sb.append(getDefaultValue("schema", i, "") + " ");
    }
    return sb.toString();
  }

  public String[] getSchemaInfo() {
    StringBuilder sb = new StringBuilder();
    for(String i: new String[]{"author", "description"}) {
      sb.append(getDefaultValue("schema", i, "") + "\n");
    }
    return sb.toString().replace("\n\n", "\n").split("\n");
  }

  public Cursor getSchemas() {
    return query("select * from schema", null);
  }

  public String preedit(String s) {
    return translate(s, preeditRule);
  }

  public String comment(String s) {
    return translate(s, commentRule);
  }

  public String[] getComment(CharSequence code) {
    String sql = String.format("select py from %s where hz match ?", table);
    Cursor cursor = query(sql, new String[]{code.toString()});
    if (cursor == null) return null;
    int n = cursor.getCount();
    int i = 0;
    String[] s = new String[n];
    do {
        s[i++] = comment(cursor.getString(0));
    } while (cursor.moveToNext());
    cursor.close();
    return s;
  }

  /**
   * Returns a string containing words as suggestions for the specified input.
   * 
   * @param input should not be null.
   * @return a concatenated string of characters, or an empty string if there
   *     is no word for that input.
   */
  private static class QueryPattern {
    final String fts;
    final String raw;
    final boolean exact;
    QueryPattern(String fts, String raw, boolean exact) {
      this.fts = fts;
      this.raw = raw;
      this.exact = exact;
    }
  }

  private static class Candidate {
    long rowid;
    String hz, py;
    int prio;
  }

  private static final String INITIAL_LETTERS = "bpmfdtnlgkhjqxrzcsyw";

  private static String joinTokens(List<String> tokens) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < tokens.size(); i++) {
      if (i > 0) sb.append(' ');
      sb.append(tokens.get(i));
    }
    return sb.toString();
  }

  private void addPattern(List<QueryPattern> list, Set<String> seen, List<String> tokens, boolean exact) {
    String raw = joinTokens(tokens);
    String key = (exact ? "E:" : "P:") + raw;
    if (seen.contains(key)) return;
    seen.add(key);
    list.add(new QueryPattern("\"" + raw + "\"", raw, exact));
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
      if (!syllablePrefixes.contains(u)) return null;
      units.add(u);
      i += u.length();
    }
    return units.isEmpty() ? null : units;
  }

  private List<QueryPattern> buildPatterns(String s) {
    List<QueryPattern> exact = new ArrayList<QueryPattern>();
    List<QueryPattern> prefix = new ArrayList<QueryPattern>();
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
        if (!syllables.contains(sub)) continue;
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
        addPattern(exact, seen, toks, true);
        List<String> pref = new ArrayList<String>(toks);
        int last = pref.size() - 1;
        pref.set(last, pref.get(last) + "*");
        addPattern(prefix, seen, pref, false);
      }
    }
    for (int k = 0; k < n; k++) {
      List<List<String>> part = dp.get(k);
      if (part == null) continue;
      String rest = s.substring(k);
      if (!syllablePrefixes.contains(rest)) continue;
      for (List<String> toks : part) {
        List<String> pref = new ArrayList<String>(toks);
        pref.add(rest + "*");
        addPattern(prefix, seen, pref, false);
      }
    }
    List<String> units = splitInitials(s);
    if (units != null) {
      List<String> toks = new ArrayList<String>();
      for (String u : units) toks.add(u + "*");
      addPattern(prefix, seen, toks, false);
    }
    List<QueryPattern> all = new ArrayList<QueryPattern>(exact);
    all.addAll(prefix);
    return all;
  }

  private void runPatterns(List<QueryPattern> list, int prio, boolean withPy, Map<Long, Candidate> found) {
    StringBuilder fts = new StringBuilder();
    StringBuilder cond = new StringBuilder();
    List<String> args = new ArrayList<String>();
    for (int i = 0; i < list.size(); i++) {
      QueryPattern p = list.get(i);
      if (i > 0) {
        fts.append(" OR ");
        cond.append(" or ");
      }
      fts.append(p.fts);
      if (p.exact) {
        cond.append("(py = ? or py glob ?)");
        args.add(p.raw);
        args.add(p.raw + " *");
      } else {
        cond.append("py glob ?");
        args.add(p.raw);
      }
    }
    String cols = withPy ? "rowid, hz, py" : "rowid, hz";
    String singleCond = single ? " and length(hz) = 1" : "";
    String sql = "select " + cols + " from " + table + " where py match ? and (" + cond + ")"
        + singleCond + " order by rowid limit 100";
    String[] a = new String[args.size() + 1];
    a[0] = fts.toString();
    for (int i = 0; i < args.size(); i++) a[i + 1] = args.get(i);
    Cursor c = mDatabase.rawQuery(sql, a);
    try {
      while (c.moveToNext()) {
        long id = c.getLong(0);
        if (found.containsKey(id)) continue;
        Candidate cd = new Candidate();
        cd.rowid = id;
        cd.hz = c.getString(1);
        cd.py = withPy ? c.getString(2) : "";
        cd.prio = prio;
        found.put(id, cd);
      }
    } finally {
      c.close();
    }
  }

  public Cursor getWord(CharSequence code) {
    String s = code.toString();
    PinyinIndex idx = getIndexFor(s);
    if (idx != null) {
      int[] ranks = new int[PinyinIndex.MAX_RESULTS];
      int cnt = idx.query(s, ranks);
      if (cnt == 0) return null;
      MatrixCursor mc = new MatrixCursor(new String[]{"hz"}, cnt);
      for (int i = 0; i < cnt; i++) mc.addRow(new Object[]{idx.hanzi(ranks[i])});
      mc.moveToFirst();
      return mc;
    }
    s = translate(s, lookupRule);
    if (fuzzyRule != null) s = fuzzyText(s);
    if (hasDelimiter() && s.contains(getDelimiter())) return getPhrase(s.replace(getDelimiter(), "'"));
    if (syllables == null || syllables.isEmpty()) return getWordLegacy(s);

    List<QueryPattern> patterns = buildPatterns(s);
    if (patterns.isEmpty()) return null;
    List<QueryPattern> exactP = new ArrayList<QueryPattern>();
    List<QueryPattern> prefixP = new ArrayList<QueryPattern>();
    for (QueryPattern p : patterns) {
      if (p.exact) exactP.add(p);
      else prefixP.add(p);
    }
    boolean withPy = pyPrompt;
    Map<Long, Candidate> found = new HashMap<Long, Candidate>();
    if (!exactP.isEmpty()) runPatterns(exactP, 0, withPy, found);
    if (!prefixP.isEmpty() && found.size() < 100) runPatterns(prefixP, 1, withPy, found);
    if (found.isEmpty()) return null;
    List<Candidate> list = new ArrayList<Candidate>(found.values());
    Collections.sort(list, new Comparator<Candidate>() {
      public int compare(Candidate a, Candidate b) {
        if (a.prio != b.prio) return a.prio - b.prio;
        return a.rowid < b.rowid ? -1 : (a.rowid > b.rowid ? 1 : 0);
      }
    });
    int cap = Math.min(list.size(), 100);
    MatrixCursor mc = new MatrixCursor(withPy ? new String[]{"hz", "py"} : new String[]{"hz"}, cap);
    for (int i = 0; i < cap; i++) {
      Candidate cd = list.get(i);
      if (withPy) mc.addRow(new Object[]{cd.hz, cd.py});
      else mc.addRow(new Object[]{cd.hz});
    }
    mc.moveToFirst();
    return mc;
  }

  private Cursor getWordLegacy(String s) {
    boolean fullPyOn = isFullPy() && s.length() < 3;
    Cursor cursor = null;
    String sql = String.format("select %s from %s where py match ? and not glob('* *', py) %s", getQueryCol(), table, getSingle());
    cursor = query(sql, new String[]{s});
    if (cursor == null && !fullPyOn) {
      s = s.replace(" OR", "* OR") + "*";
      cursor = query(sql + " limit 100", new String[]{s});
    }
    return cursor;
  }

  private Cursor getPhrase(CharSequence code) {
    boolean fullPyOn = isFullPy() && code.length() < 6;
    String sql = String.format("select %s from %s where py match ? limit 100", getQueryCol(), table);
    String s = String.format("\"^%s\"",code.toString().replace(" OR ", "\" OR \"^").replace("'", " "));
    //Log.e("kyle", "phrase start");
    Cursor cursor = query(sql, new String[]{s});
    if (cursor != null || fullPyOn) return cursor;
    s = String.format("\"^%s*\"",code.toString().replace(" OR ", "*\" OR \"^").replace("'", " "));
    cursor = query(sql, new String[]{s});
    if (cursor != null) return cursor;
    s = String.format("\"^%s*\"",code.toString().replace(" OR ", "*\" OR \"^").replace("'", "* "));
    cursor = query(sql, new String[]{s});
    //Log.e("kyle", "phrase end");
    return cursor;
  }

  public Cursor getAssociation(CharSequence code) {
    if (!isAssociation()) return null;
    String s = code.toString();
    int len = s.length();
    String sql = "select distinct substr(hz, ?) from " + table
        + " where hz match ? and hz glob ? and length(hz) > ? limit 100";
    return query(sql, new String[]{String.valueOf(len + 1), s + "*", s + "*", String.valueOf(len)});
  }
  
  /**
   * Performs a database query.
   * @param selection The selection clause
   * @param selectionArgs Selection arguments for "?" components in the selection
   * @param columns The columns to return
   * @return A Cursor over all rows matching the query
   */
  private Cursor query(String sql, String[] selectionArgs) {
    /* The SQLiteBuilder provides a map for all possible columns requested to
     * actual columns in the database, creating a simple column alias mechanism
     * by which the ContentProvider does not need to know the real column names
     */
    Cursor cursor = mDatabase.rawQuery(sql, selectionArgs);
        if (cursor == null) {
            return null;
        } else if (!cursor.moveToFirst()) {
            cursor.close();
            return null;
        }
        return cursor;
  }

  public String toSC(String text) {
    if (!isSC()) return text;
    Cursor cursor =  query("select s from opencc where t match ?", new String[]{text});
    if (cursor != null) {
      String s = cursor.getString(0).split(" ")[0];
      cursor.close();
      return s;
    }
    StringBuilder s = new StringBuilder();
    for (String i: text.split("\\B")) {
      cursor = query("select s from opencc where t match ?", new String[]{i});
      if (cursor == null) s.append(i);
      else {
        s.append(cursor.getString(0).split(" ")[0]);
        cursor.close();
      }
    }
    return s.toString();
  }

  public boolean isCommitPy() {
    return commitPy;
  }

  public boolean isSC() {
    return sc;
  }

  private boolean isFullPy() {
    return fullPy;
  }

  public boolean hasDelimiter() {
      return (delimiter != null) && delimiter.length() > 0;
  }

  public boolean isDelimiter(CharSequence s) {
      return hasDelimiter() && s.length() > 0 && s.charAt(0) != ' ' && delimiter.contains(s);
  }

  public String getDelimiter() {
    return hasDelimiter() ? delimiter.substring(0, 1) : "";
  }

  public boolean isKeyboardPreview() {
      return keyboardPreview;
  }

  private String getSingle() {
    return single ? " and length(hz) == 1" : "";
  }

  private boolean isAssociation() {
    return association;
  }

  private String getQueryCol() {
    return pyPrompt ? "hz,py" : "hz";
  }

  public boolean isInitChinese() {
    return preferences.getBoolean("pref_init_chinese", false);
  }

  public int getSchemaId() {
    return preferences.getInt("_id", 0);
  }

  public boolean setSchemaId(int id) {
    SharedPreferences.Editor edit = preferences.edit();
    edit.putInt("_id", id);
    boolean ret = edit.commit();
    if (ret) initSchema();
    return ret;
  }

  public int getCandTextSize() {
    return Integer.parseInt(preferences.getString("pref_cand_font_size", "22"));
  }

  public int getKeyTextSize() {
    return Integer.parseInt(preferences.getString("pref_key_font_size", "22"));
  }
}
