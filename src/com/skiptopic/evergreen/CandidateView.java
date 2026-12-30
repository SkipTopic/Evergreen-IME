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
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
//import android.util.Log;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.util.TypedValue;

/**
 * View to show candidate words.
 */
public class CandidateView extends View {

  /**
   * Listens to candidate-view actions.
   */
  public static interface CandidateViewListener {
    void onPickCandidate(String candidate);
  }

  public static final int MAX_CANDIDATE_COUNT = 20;
  private static final int CANDIDATE_TOUCH_OFFSET = -12;

  private CandidateViewListener listener;
  private String[] candidates = null;
  private String[] candHz = new String[0];
  private String[] candPy = new String[0];
  private String status = null;
  private int highlightIndex;
  private String lastSize, lastNum, lastPhrase;

  private Drawable candidateHighlight;
  private Paint paint, paintpy, paintSeparator;

  private Rect candidateRect[] = new Rect[MAX_CANDIDATE_COUNT];
  private final Rect tmpRect = new Rect();
  private final String candNumKey = "pref_cand_num";
  private final String candFontSizeKey = "pref_cand_font_size";
  private final String candMaxPhraseKey = "pref_cand_max_phrase";
  private final SharedPreferences preferences;
  private float candFontSize;
  private int candNum;
  private int candMaxPhrase;

  public CandidateView(Context context, AttributeSet attrs) {
    super(context, attrs);

    preferences = PreferenceManager.getDefaultSharedPreferences(context);
    refreshPrefs();

    Resources r = context.getResources();

    paint = new Paint();
    paint.setColor(r.getColor(android.R.color.black));
    paint.setAntiAlias(true);
    paint.setTextSize(r.getDimensionPixelSize(R.dimen.candidate_text_size));
    paint.setStrokeWidth(0);

    paintpy = new Paint();
    paintpy.setColor(r.getColor(R.color.pinyin_normal));
    paintpy.setAntiAlias(true);
    paintpy.setTextSize(r.getDimensionPixelSize(R.dimen.pinyin_text_size));
    paintpy.setStrokeWidth(0);

    paintSeparator = new Paint();
    paintSeparator.setColor(r.getColor(R.color.pinyin_normal));

    applyTheme(KeyboardTheme.defaults());
    setWillNotDraw(false);
  }

  /** Applies candidate bar theme colors (text, pinyin, highlight, separator). */
  public void applyTheme(KeyboardTheme t) {
    if (t == null) return;
    paint.setColor(t.candText);
    paintpy.setColor(t.candPy);
    paintSeparator.setColor(t.candSeparator);
    float d = getResources().getDisplayMetrics().density;
    GradientDrawable hl = new GradientDrawable();
    hl.setShape(GradientDrawable.RECTANGLE);
    hl.setColor(t.candHighlight);
    hl.setCornerRadius(2f * d);
    candidateHighlight = hl;
    invalidate();
  }
  
  public void setCandidateViewListener(CandidateViewListener listener) {
    this.listener = listener;
  }

  /**
   * Sets the candidates being shown, and the view will be updated accordingly.
   * 
   * @param candidates a string contains 0 to MAX_CANDIDATE_COUNT candidates.
   */
  public void setCandidates(String[] candidates) {
    this.status = null;
    this.candidates = candidates;
    splitCandidates(candidates);
    refreshPrefs();
    updateCandidateWidth();
    removeHighlight();
  }

  private void splitCandidates(String[] list) {
    if (list == null) return;
    int n = list.length;
    if (candHz.length < n) {
      candHz = new String[n];
      candPy = new String[n];
    }
    for (int i = 0; i < n; i++) {
      String s = list[i];
      int tab = s.indexOf('\t');
      if (tab < 0) {
        candHz[i] = s;
        candPy[i] = "";
      } else {
        candHz[i] = s.substring(0, tab);
        candPy[i] = s.substring(tab + 1);
      }
    }
  }

  /** Shows a single status line (voice recording / recognizing / error) instead of candidates. */
  public void setStatus(String text) {
    this.status = text;
    this.candidates = null;
    highlightIndex = -1;
    refreshPrefs();
    updateCandidateWidth();
    invalidate();
    requestLayout();
  }

  private void refreshPrefs() {
    String sizeStr = preferences.getString(candFontSizeKey, "20");
    String numStr = preferences.getString(candNumKey, "5");
    String phraseStr = preferences.getString(candMaxPhraseKey, "8");
    if (sizeStr == null) sizeStr = "20";
    if (numStr == null) numStr = "5";
    if (phraseStr == null) phraseStr = "8";
    if (sizeStr.equals(lastSize) && numStr.equals(lastNum) && phraseStr.equals(lastPhrase)) return;
    lastSize = sizeStr; lastNum = numStr; lastPhrase = phraseStr;
    int size = Integer.parseInt(sizeStr);
    candFontSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size,
        Resources.getSystem().getDisplayMetrics());
    candNum = Integer.parseInt(numStr);
    candMaxPhrase = Integer.parseInt(phraseStr);
  }

  /**
   * Highlight the first candidate as the default candidate.
   */
  public void highlightDefault() {
    if (candidates.length > 0) {
      highlightIndex = 0;
      invalidate();
    }    
  }

  /**
   * Picks the highlighted candidate.
   *
   * @return {@code false} if no candidate is highlighted and picked.
   */
  public boolean pickHighlighted(int index) {
    if ((highlightIndex >= 0) && (listener != null)) {
      listener.onPickCandidate(getCandidate(index < 0 ? highlightIndex : index));
      return true;
    }
    return false;
  }

  private boolean updateHighlight(int x, int y) {
    int index = getCandidateIndex(x, y);
    if (index >= 0) {
      highlightIndex = index;
      invalidate();
      return true;
    }
    return false;
  }

  private void removeHighlight() {
    highlightIndex = -1;
    invalidate();
  }

  private void drawHighlight(Canvas canvas) {
    if (highlightIndex >= 0) {
      candidateHighlight.setBounds(candidateRect[highlightIndex]);
      candidateHighlight.draw(canvas);
    }
  }

  private void drawCandidates(Canvas canvas) {
    if (status != null) {
      float base = getCandFontSize();
      paint.setTextSize(base);
      float w = paint.measureText(status);
      int maxW = getWidth() - 12;
      if (maxW > 0 && w > maxW) {
        paint.setTextSize(base * maxW / w);
        w = paint.measureText(status);
      }
      float x = (getWidth() - w) / 2;
      int y = (int) ((getHeight() - paint.getTextSize()) / 2 - paint.ascent());
      canvas.drawText(status, x, y, paint);
      return;
    }

    final int count = candidates!=null ? candidates.length : 0;

    float size = getCandFontSize();
    if (size != paint.getTextSize()) {
        paint.setTextSize(size);
    }

    if (count > 0) {
      // Draw the separator at the left edge of the first candidate.
      canvas.drawRect(
          candidateRect[0].left,
          candidateRect[0].top,
          candidateRect[0].left + 1,
          candidateRect[0].bottom,
          paintSeparator);
    }

    boolean hasPy = count > 0 && candPy[0].length() > 0;
    final int y =
        (int) (((getHeight() + (hasPy ? paintpy.getTextSize() : 0) - paint.getTextSize()) / 2) - paint.ascent());
    for (int i = 0; i < count; i++) {
      // Calculate a position where the text could be centered in the rectangle.
      String candidateHz = getCandDisplay(getCandidateHz(i));
      float x = (int) ((candidateRect[i].left + candidateRect[i].right -
          paint.measureText(candidateHz)) / 2);
      canvas.drawText(candidateHz, x, y, paint);
      if (hasPy) {
          String candidatePy = getCandidatePy(i);
          float x2 = (int) ((candidateRect[i].left + candidateRect[i].right -
              paintpy.measureText(candidatePy)) / 2);
          canvas.drawText(candidatePy, x2, - paintpy.ascent(), paintpy);
      }

      // Draw the separator at the right edge of each candidate.
      canvas.drawRect(
          candidateRect[i].right - 1,
          candidateRect[i].top,
          candidateRect[i].right,
          candidateRect[i].bottom,
          paintSeparator);
    }
  }

  @Override
  protected void onDraw(Canvas canvas) {
    if (canvas == null) {
      return;
    }
    super.onDraw(canvas);

    drawHighlight(canvas);
    drawCandidates(canvas);
  }

    private void updateCandidateWidth() {
        final int top = 0;
        final int bottom = getHeight();

        // Set the first candidate 1-pixel wider since it'd accommodate two
        // candidate-separators.
        int firstRight = getCandidateWidth(0) + 1;
        if (candidateRect[0] == null) candidateRect[0] = new Rect(0, top, firstRight, bottom);
        else candidateRect[0].set(0, top, firstRight, bottom);
        int x = firstRight;
        for (int i = 1; i < getCandNum(); i++) {
          int right = x + getCandidateWidth(i);
          if (candidateRect[i] == null) candidateRect[i] = new Rect(x, top, right, bottom);
          else candidateRect[i].set(x, top, right, bottom);
          x = right;
        }
    }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    updateCandidateWidth();
  }

  @Override
  public boolean onTouchEvent(MotionEvent me) {
    if (status != null || candidates == null) return true;
    int action = me.getAction();
    int x = (int) me.getX();
    int y = (int) me.getY();

    switch (action) {
      case MotionEvent.ACTION_DOWN:
      case MotionEvent.ACTION_MOVE:
        updateHighlight(x, y);
        break;
      case MotionEvent.ACTION_UP:
        if (updateHighlight(x, y)) {
          pickHighlighted(-1);
        }
        break;
    }
    return true;
  }

  /**
   * Returns the index of the candidate which the given coordinate points to.
   * 
   * @return -1 if no candidate is mapped to the given (x, y) coordinate.
   */
  private int getCandidateIndex(int x, int y) {
    Rect r = tmpRect;
    for (int i = 0; i < MAX_CANDIDATE_COUNT; i++) {
      if (candidateRect[i] != null) {
        // Enlarge the rectangle to be more responsive to user clicks.
        r.set(candidateRect[i]);
        r.inset(0, CANDIDATE_TOUCH_OFFSET);
        if (r.contains(x, y)) {
          // Returns -1 if there is no candidate in the hitting rectangle.
          return (candidates != null && i < candidates.length) ? i : -1;
        }
      }
    }
    return -1;
  }

  /**
   * Returns the candidate by the given candidate index.
   * 
   * @param index should be >= 0 and < candidates.length().
   */
  private String getCandidate(int index) {
    return (candidates!=null && candidates.length > index) ? candidates[index] : "\t";
  }

  private String getCandidateHz(int index) {
    if (candidates != null && index >= 0 && index < candidates.length && index < candHz.length) return candHz[index];
    return "";
  }

  private String getCandidatePy(int index) {
    if (candidates != null && index >= 0 && index < candidates.length && index < candPy.length) return candPy[index];
    return "";
  }

  public float len(String s) {
    int n = s.codePointCount(0, s.length());
    int m = getCandMaxPhrase();
    if ( n > m ) n = m;
    return n + 0.5f;
  }

  public float getCandFontSize() {
      return candFontSize;
  }

  public int getCandNum() {
      return candNum;
  }

  public int getCandMaxPhrase() {
      return candMaxPhrase;
  }

  public String getCandDisplay(String s) {
      int n = s.codePointCount(0, s.length());
      int m = getCandMaxPhrase();
      if (n > m) return s.substring(0, s.offsetByCodePoints(0, m - 1)) + "…";
      return s;
  }

  private int getCandidateWidth(int index) {
    return (int)(len(getCandidateHz(index)) * getCandFontSize());
  }

  public int getCandMaxLen() {
    return (int)(getWidth()/getCandFontSize());
  }
}
