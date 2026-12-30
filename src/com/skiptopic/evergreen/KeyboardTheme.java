package com.skiptopic.evergreen;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.preference.PreferenceManager;

/**
 * Keyboard theme: every visible color of the IME UI is configurable and stored
 * in the default SharedPreferences. Built-in presets write all colors at once;
 * individual colors can be changed afterwards (a palette grid or #RRGGBB input).
 */
class KeyboardTheme {

    static final String K_PRESET = "pref_theme_preset";
    static final String PRESET_CUSTOM = "custom";

    /** Every configurable color, in settings order. */
    static final String[] KEYS = {
        "theme_keyboard_bg",    // 0 键盘背景
        "theme_key_bg",         // 1 按键背景
        "theme_key_bg_pressed", // 2 按键按下
        "theme_key_border",     // 3 按键边框
        "theme_key_text",       // 4 按键文字
        "theme_key_symbol",     // 5 按键符号（长按提示）
        "theme_key_shadow",     // 6 按键文字阴影
        "theme_preview_bg",     // 7 预览气泡背景
        "theme_preview_text",   // 8 预览气泡文字
        "theme_cand_bg",        // 9 候选栏背景
        "theme_cand_text",      // 10 候选文字
        "theme_cand_py",        // 11 候选拼音
        "theme_cand_highlight", // 12 候选高亮
        "theme_cand_separator", // 13 候选分隔线
        "theme_cand_arrow"      // 14 候选箭头
    };

    /** Default (classic dark) colors, matching the original look. */
    static final String[] HEX_DEFAULTS = {
        "#272727", "#484848", "#ECA300", "#6B6B6B",
        "#FFFFFF", "#E5E5E5", "#BB000000",
        "#FFFFFF", "#000000",
        "#EAEAEA", "#000000", "#666666",
        "#FFA900", "#D4D4D4", "#555555"
    };

    static final String[] PRESET_IDS = {"dark", "light", "evergreen", "indigo", "sakura", "black"};

    static final int[] PRESET_NAME_RES = {
        R.string.theme_preset_dark,
        R.string.theme_preset_light,
        R.string.theme_preset_evergreen,
        R.string.theme_preset_indigo,
        R.string.theme_preset_sakura,
        R.string.theme_preset_black
    };

    /** Preset colors in KEYS order. */
    static final String[][] PRESETS = {
        // 默认深色
        HEX_DEFAULTS,
        // 浅色
        {
            "#E6E6E6", "#FFFFFF", "#FFC107", "#C4C4C4",
            "#222222", "#888888", "#00000000",
            "#333333", "#FFFFFF",
            "#FFFFFF", "#222222", "#888888",
            "#FFD54F", "#DDDDDD", "#666666"
        },
        // 常青绿
        {
            "#10261A", "#1E4D33", "#43A047", "#2E7D4F",
            "#FFFFFF", "#A5D6A7", "#AA000000",
            "#E8F5E9", "#10261A",
            "#E8F5E9", "#10261A", "#4E8A5E",
            "#81C784", "#C8E6C9", "#2E7D32"
        },
        // 靛蓝
        {
            "#101A33", "#24375E", "#5C6BC0", "#3A4F7A",
            "#FFFFFF", "#B0BEC5", "#AA000000",
            "#E8EAF6", "#101A33",
            "#E8EAF6", "#101A33", "#5C6BC0",
            "#9FA8DA", "#C5CAE9", "#303F9F"
        },
        // 樱花粉
        {
            "#3A2229", "#5E3A45", "#F06292", "#7A4E5B",
            "#FFFFFF", "#F8BBD0", "#AA000000",
            "#FCE4EC", "#3A2229",
            "#FCE4EC", "#3A2229", "#AD6A7F",
            "#F8BBD0", "#F3C6D3", "#AD1457"
        },
        // 纯黑
        {
            "#000000", "#161616", "#FF8F00", "#333333",
            "#FFFFFF", "#AAAAAA", "#00000000",
            "#222222", "#FFFFFF",
            "#111111", "#FFFFFF", "#9E9E9E",
            "#FF8F00", "#333333", "#CCCCCC"
        }
    };

    /** Palette shown in the color picker (6 columns). */
    static final int[] PALETTE_COLORS = {
        0x00000000, 0xFF000000, 0xFF272727, 0xFF3A3A3A, 0xFF484848, 0xFF6B6B6B,
        0xFF9E9E9E, 0xFFE5E5E5, 0xFFFFFFFF, 0xFFE53935, 0xFFB71C1C, 0xFFFFA900,
        0xFFFFC107, 0xFFFFEB3B, 0xFF2E7D32, 0xFF4CAF50, 0xFFA5D6A7, 0xFF00BCD4,
        0xFF2196F3, 0xFF1565C0, 0xFF3F51B5, 0xFF9C27B0, 0xFFE91E63, 0xFFF8BBD0
    };

    static final String[] PALETTE_NAMES = {
        "透明", "黑", "深灰", "炭灰", "中灰", "灰",
        "浅灰", "银白", "白", "红", "深红", "橙",
        "琥珀", "黄", "常青绿", "绿", "薄荷绿", "青",
        "天蓝", "深蓝", "靛蓝", "紫", "粉", "浅粉"
    };

    final int keyboardBg, keyBg, keyBgPressed, keyBorder, keyText, keySymbol, keyShadow;
    final int previewBg, previewText;
    final int candBg, candText, candPy, candHighlight, candSeparator, candArrow;

    private KeyboardTheme(int[] c) {
        keyboardBg = c[0];
        keyBg = c[1];
        keyBgPressed = c[2];
        keyBorder = c[3];
        keyText = c[4];
        keySymbol = c[5];
        keyShadow = c[6];
        previewBg = c[7];
        previewText = c[8];
        candBg = c[9];
        candText = c[10];
        candPy = c[11];
        candHighlight = c[12];
        candSeparator = c[13];
        candArrow = c[14];
    }

    // ------------------------------------------------------------ loading / saving

    static KeyboardTheme load(Context context) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(context);
        int[] c = new int[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            int def = parseColor(HEX_DEFAULTS[i], 0xFF000000);
            c[i] = parseColor(p.getString(KEYS[i], null), def);
        }
        return new KeyboardTheme(c);
    }

    static KeyboardTheme defaults() {
        int[] c = new int[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            c[i] = parseColor(HEX_DEFAULTS[i], 0xFF000000);
        }
        return new KeyboardTheme(c);
    }

    static int keyIndex(String key) {
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(key)) return i;
        }
        return -1;
    }

    static int getDefault(String key) {
        int i = keyIndex(key);
        return i < 0 ? 0xFF000000 : parseColor(HEX_DEFAULTS[i], 0xFF000000);
    }

    static int getColor(Context context, String key) {
        int i = keyIndex(key);
        int def = i < 0 ? 0xFF000000 : parseColor(HEX_DEFAULTS[i], 0xFF000000);
        String s = PreferenceManager.getDefaultSharedPreferences(context).getString(key, null);
        return parseColor(s, def);
    }

    static int presetIndex(String id) {
        for (int i = 0; i < PRESET_IDS.length; i++) {
            if (PRESET_IDS[i].equals(id)) return i;
        }
        return -1;
    }

    /** Writes all colors of a preset plus the preset id. */
    static boolean applyPreset(Context context, String id) {
        int idx = presetIndex(id);
        if (idx < 0) return false;
        String[] colors = PRESETS[idx];
        SharedPreferences.Editor e = PreferenceManager.getDefaultSharedPreferences(context).edit();
        for (int i = 0; i < KEYS.length; i++) {
            e.putString(KEYS[i], colors[i]);
        }
        e.putString(K_PRESET, id);
        e.commit();
        return true;
    }

    /** Saves one color and marks the preset as custom. */
    static void setColor(Context context, String key, int color) {
        SharedPreferences.Editor e = PreferenceManager.getDefaultSharedPreferences(context).edit();
        e.putString(key, toHex(color));
        e.putString(K_PRESET, PRESET_CUSTOM);
        e.commit();
    }

    // ------------------------------------------------------------ color helpers

    static int parseColor(String s, int def) {
        if (s == null) return def;
        try {
            return Color.parseColor(s.trim());
        } catch (Throwable t) {
            return def;
        }
    }

    /** Accepts #RRGGBB, RRGGBB, #AARRGGBB or AARRGGBB; returns null when invalid. */
    static Integer parseUserColor(String input) {
        if (input == null) return null;
        String s = input.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6 && s.length() != 8) return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return null;
        }
        try {
            return Integer.valueOf(Color.parseColor("#" + s));
        } catch (Throwable t) {
            return null;
        }
    }

    static String toHex(int color) {
        if ((color >>> 24) == 0xFF) {
            return String.format("#%06X", color & 0xFFFFFF);
        }
        return String.format("#%08X", color);
    }

    static String colorName(int color) {
        for (int i = 0; i < PALETTE_COLORS.length; i++) {
            if (PALETTE_COLORS[i] == color) return PALETTE_NAMES[i];
        }
        return null;
    }

    static String colorSummary(int color) {
        String hex = toHex(color);
        String name = colorName(color);
        if (name == null) return hex;
        return name + " " + hex;
    }

    // ------------------------------------------------------------ drawables

    private static GradientDrawable rounded(int color, float radius, int strokeWidth, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(radius);
        if (strokeWidth > 0) g.setStroke(strokeWidth, strokeColor);
        return g;
    }

    Drawable keyboardBackground() {
        return new ColorDrawable(keyboardBg);
    }

    Drawable keyBackgroundDrawable(float density) {
        float radius = 4f * density;
        int stroke = Math.max(1, Math.round(1f * density));
        Drawable normal = rounded(keyBg, radius, stroke, keyBorder);
        Drawable pressed = rounded(keyBgPressed, radius, stroke, keyBorder);
        StateListDrawable sd = new StateListDrawable();
        sd.addState(new int[]{android.R.attr.state_pressed}, pressed);
        sd.addState(new int[]{android.R.attr.state_checked}, pressed);
        sd.addState(new int[]{}, normal);
        return sd;
    }

    Drawable previewBackground(float density) {
        return rounded(previewBg, 6f * density, 0, 0);
    }

    Drawable candidateHighlightDrawable(float density) {
        return rounded(candHighlight, 2f * density, 0, 0);
    }

    Drawable arrowBackground(float density) {
        StateListDrawable sd = new StateListDrawable();
        sd.addState(new int[]{android.R.attr.state_pressed}, rounded(candHighlight, 3f * density, 0, 0));
        sd.addState(new int[]{}, new ColorDrawable(0x00000000));
        return sd;
    }

    /** Small rounded color swatch; transparent shows white with a red slash. */
    static Drawable swatchDrawable(Context context, int color, int sizeDp) {
        float d = context.getResources().getDisplayMetrics().density;
        int size = Math.max(4, Math.round(sizeDp * d));
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = size / 5f;
        int stroke = Math.max(1, Math.round(d));
        RectF rect = new RectF(0, 0, size, size);
        if ((color >>> 24) == 0) {
            p.setColor(0xFFFFFFFF);
            c.drawRoundRect(rect, r, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, 2f * d));
            p.setColor(0xFFD32F2F);
            c.drawLine(size * 0.2f, size * 0.8f, size * 0.8f, size * 0.2f, p);
        } else {
            p.setColor(color);
            c.drawRoundRect(rect, r, r, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(stroke);
        p.setColor(0xFF888888);
        float half = stroke / 2f;
        c.drawRoundRect(new RectF(half, half, size - half, size - half), r, r, p);
        return new BitmapDrawable(bmp);
    }
}
