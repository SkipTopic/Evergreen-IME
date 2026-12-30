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

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.Preference.OnPreferenceChangeListener;
import android.preference.Preference.OnPreferenceClickListener;
import android.preference.PreferenceActivity;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Manages IME preferences.
 */
public class ImePreferenceActivity extends PreferenceActivity {

  private static final String KEY_VOICE_API_KEY = "pref_voice_api_key";
  private static final String KEY_THEME_PRESET = KeyboardTheme.K_PRESET;

  private SharedPreferences prefs;
  private AlertDialog colorDialog;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    prefs = PreferenceManager.getDefaultSharedPreferences(this);
    addPreferencesFromResource(R.xml.prefs);

    bindTheme();

    bindList("pref_cand_num");
    bindList("pref_cand_font_size");
    bindList("pref_cand_max_phrase");
    bindList("pref_key_font_size");

    Preference license = findPreference("pref_licensing");
    license.setOnPreferenceClickListener(new OnPreferenceClickListener() {
      public boolean onPreferenceClick(Preference preference) {
        showLicenseDialog();
        return true;
      }
    });

    Preference importdb = findPreference("pref_importdb");
    importdb.setOnPreferenceClickListener(new OnPreferenceClickListener() {
      public boolean onPreferenceClick(Preference preference) {
        openImportDatabase();
        return true;
      }
    });

    Preference version = findPreference("pref_about_version");
    version.setSummary(getVersionName());

    Preference apiKey = findPreference(KEY_VOICE_API_KEY);
    updateKeySummary(apiKey, prefs.getString(KEY_VOICE_API_KEY, ""));
    apiKey.setOnPreferenceClickListener(new OnPreferenceClickListener() {
      public boolean onPreferenceClick(Preference preference) {
        showApiKeyDialog();
        return true;
      }
    });

    Preference test = findPreference("pref_voice_test");
    test.setOnPreferenceClickListener(new OnPreferenceClickListener() {
      public boolean onPreferenceClick(Preference preference) {
        testVoiceService();
        return true;
      }
    });
  }

  // ------------------------------------------------------------ theme

  private int dp(int v) {
    return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
  }

  private void bindTheme() {
    ListPreference preset = (ListPreference) findPreference(KEY_THEME_PRESET);
    if (preset != null) {
      updatePresetSummary(preset, prefs.getString(KEY_THEME_PRESET, "dark"));
      preset.setOnPreferenceChangeListener(new OnPreferenceChangeListener() {
        public boolean onPreferenceChange(Preference preference, Object newValue) {
          String id = String.valueOf(newValue);
          if (!KeyboardTheme.applyPreset(ImePreferenceActivity.this, id)) return false;
          updatePresetSummary((ListPreference) preference, id);
          refreshThemeRows();
          return true;
        }
      });
    }
    for (int i = 0; i < KeyboardTheme.KEYS.length; i++) {
      final String key = KeyboardTheme.KEYS[i];
      Preference p = findPreference(key);
      if (p == null) continue;
      updateThemeRow(p, key);
      p.setOnPreferenceClickListener(new OnPreferenceClickListener() {
        public boolean onPreferenceClick(Preference preference) {
          showColorPicker(key);
          return true;
        }
      });
    }
  }

  private void updatePresetSummary(ListPreference preset, String id) {
    preset.setValue(id);
    if (KeyboardTheme.PRESET_CUSTOM.equals(id)) {
      preset.setSummary(R.string.theme_preset_custom);
    } else {
      int idx = preset.findIndexOfValue(id);
      if (idx >= 0) preset.setSummary(preset.getEntries()[idx]);
      else preset.setSummary(R.string.theme_preset_custom);
    }
  }

  private void updateThemeRow(Preference p, String key) {
    int color = KeyboardTheme.getColor(this, key);
    if (p instanceof ColorPreference) {
      ((ColorPreference) p).setSwatch(KeyboardTheme.swatchDrawable(this, color, 26));
    }
    p.setSummary(KeyboardTheme.colorSummary(color));
  }

  private void refreshThemeRows() {
    for (int i = 0; i < KeyboardTheme.KEYS.length; i++) {
      Preference p = findPreference(KeyboardTheme.KEYS[i]);
      if (p != null) updateThemeRow(p, KeyboardTheme.KEYS[i]);
    }
  }

  private void onThemeColorPicked(String key, int color) {
    KeyboardTheme.setColor(this, key, color);
    Preference p = findPreference(key);
    if (p != null) updateThemeRow(p, key);
    ListPreference preset = (ListPreference) findPreference(KEY_THEME_PRESET);
    if (preset != null) updatePresetSummary(preset, KeyboardTheme.PRESET_CUSTOM);
  }

  private void showColorPicker(final String key) {
    final Preference pref = findPreference(key);
    final String label = pref.getTitle().toString();
    final int current = KeyboardTheme.getColor(this, key);
    final int cols = 6;
    final int rows = (KeyboardTheme.PALETTE_COLORS.length + cols - 1) / cols;
    final int pad = dp(3);
    final int size = dp(40);
    TableLayout table = new TableLayout(this);
    table.setPadding(dp(10), dp(10), dp(10), dp(10));
    int idx = 0;
    for (int r = 0; r < rows; r++) {
      TableRow row = new TableRow(this);
      for (int c = 0; c < cols; c++) {
        if (idx >= KeyboardTheme.PALETTE_COLORS.length) break;
        final int color = KeyboardTheme.PALETTE_COLORS[idx++];
        View sw = new View(this);
        sw.setBackgroundDrawable(KeyboardTheme.swatchDrawable(this, color, 36));
        sw.setClickable(true);
        sw.setOnClickListener(new View.OnClickListener() {
          public void onClick(View v) {
            if (colorDialog != null) colorDialog.dismiss();
            onThemeColorPicked(key, color);
          }
        });
        TableRow.LayoutParams lp = new TableRow.LayoutParams(size, size);
        lp.setMargins(pad, pad, pad, pad);
        row.addView(sw, lp);
      }
      table.addView(row);
    }
    AlertDialog.Builder b = new AlertDialog.Builder(this);
    b.setTitle(label + "：" + KeyboardTheme.colorSummary(current));
    b.setView(table);
    b.setPositiveButton(R.string.theme_custom_color, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface di, int id) {
        di.dismiss();
        showHexDialog(key, label);
      }
    });
    b.setNeutralButton(R.string.theme_reset_color, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface di, int id) {
        onThemeColorPicked(key, KeyboardTheme.getDefault(key));
      }
    });
    b.setNegativeButton(android.R.string.cancel, null);
    colorDialog = b.create();
    colorDialog.show();
  }

  private void showHexDialog(final String key, final String label) {
    final EditText edit = new EditText(this);
    edit.setSingleLine(true);
    edit.setText(KeyboardTheme.toHex(KeyboardTheme.getColor(this, key)));
    edit.setSelection(edit.getText().length());
    edit.setHint(R.string.theme_custom_hint);
    new AlertDialog.Builder(this)
      .setTitle(label + " · " + getString(R.string.theme_custom_title))
      .setView(edit)
      .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface di, int id) {
          Integer c = KeyboardTheme.parseUserColor(edit.getText().toString());
          if (c == null) {
            Toast.makeText(ImePreferenceActivity.this, R.string.theme_color_invalid, Toast.LENGTH_LONG).show();
          } else {
            onThemeColorPicked(key, c.intValue());
          }
        }
      })
      .setNegativeButton(android.R.string.cancel, null)
      .show();
  }

  private void bindList(String key) {
    ListPreference p = (ListPreference) findPreference(key);
    if (p == null) return;
    p.setSummary(p.getEntry());
    p.setOnPreferenceChangeListener(new OnPreferenceChangeListener() {
      public boolean onPreferenceChange(Preference preference, Object newValue) {
        ListPreference lp = (ListPreference) preference;
        int idx = lp.findIndexOfValue(String.valueOf(newValue));
        if (idx >= 0) lp.setSummary(lp.getEntries()[idx]);
        return true;
      }
    });
  }

  private String getVersionName() {
    try {
      return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
    } catch (Exception e) {
      return "";
    }
  }

  private void updateKeySummary(Preference p, String key) {
    if (key == null) key = "";
    key = key.trim();
    p.setSummary(key.length() == 0 ? getString(R.string.pref_voice_api_key_summary)
        : getString(R.string.pref_voice_api_key_saved));
  }

  private void showApiKeyDialog() {
    final EditText edit = new EditText(this);
    edit.setSingleLine(true);
    edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    edit.setText(prefs.getString(KEY_VOICE_API_KEY, ""));
    edit.setSelection(edit.getText().length());
    edit.setHint(R.string.pref_voice_api_key_hint);
    new AlertDialog.Builder(this)
      .setTitle(R.string.pref_voice_api_key_dialog)
      .setView(edit)
      .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface di, int id) {
          String v = edit.getText().toString().trim();
          prefs.edit().putString(KEY_VOICE_API_KEY, v).commit();
          updateKeySummary(findPreference(KEY_VOICE_API_KEY), v);
        }
      })
      .setNegativeButton(android.R.string.cancel, null)
      .show();
  }

  private void testVoiceService() {
    final String key = prefs.getString(KEY_VOICE_API_KEY, "").trim();
    if (key.length() == 0) {
      new AlertDialog.Builder(this)
        .setTitle(R.string.ime_name)
        .setMessage(R.string.voice_no_key)
        .setPositiveButton(android.R.string.ok, null)
        .show();
      return;
    }
    final ProgressDialog pd = ProgressDialog.show(this, null, getString(R.string.voice_testing), true);
    new Thread(new Runnable() {
      public void run() {
        final String err = VoiceApi.verifyKey(key);
        runOnUiThread(new Runnable() {
          public void run() {
            try { pd.dismiss(); } catch (Throwable ignore) {}
            String msg = (err == null) ? getString(R.string.voice_test_ok)
                : getString(R.string.voice_test_fail, err);
            new AlertDialog.Builder(ImePreferenceActivity.this)
              .setTitle(R.string.ime_name)
              .setMessage(msg)
              .setPositiveButton(android.R.string.ok, null)
              .show();
          }
        });
      }
    }, "evergreen-keytest").start();
  }

  private void showLicenseDialog() {
    String text = loadAssetText("licensing.txt");
    View view = View.inflate(this, R.layout.licensing, null);
    TextView tv = (TextView) view.findViewById(R.id.license_text);
    tv.setText(text);
    new AlertDialog.Builder(this)
      .setTitle(R.string.pref_licensing)
      .setView(view)
      .setPositiveButton(android.R.string.ok, null)
      .show();
  }

  private String loadAssetText(String name) {
    InputStream is = null;
    try {
      is = getAssets().open(name);
      ByteArrayOutputStream bos = new ByteArrayOutputStream();
      byte[] buf = new byte[4096];
      int n;
      while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
      return new String(bos.toByteArray(), "UTF-8");
    } catch (Exception e) {
      return "";
    } finally {
      if (is != null) try { is.close(); } catch (Exception ignore) {}
    }
  }

  private void openImportDatabase() {
    final String[] files = DictionaryHelper.getImportNames();
    if (files.length == 0) {
      new AlertDialog.Builder(this)
        .setTitle(R.string.pref_importdb)
        .setMessage(R.string.importdb_no_files)
        .setPositiveButton(android.R.string.ok, null)
        .show();
      return;
    }
    new AlertDialog.Builder(this)
      .setTitle(R.string.pref_importdb)
      .setItems(files,
      new DialogInterface.OnClickListener() {
        public void onClick(DialogInterface di, int id) {
          importDatabase(files[id]);
          di.dismiss();
        }
      })
      .show();
  }

  private void importDatabase(String fn) {
    TRIME ime = TRIME.getService();
    if (ime != null) ime.importDatabase(fn);
    else new DictionaryHelper(this).importDatabase(fn);
  }
}
