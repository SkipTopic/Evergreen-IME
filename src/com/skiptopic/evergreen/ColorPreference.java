package com.skiptopic.evergreen;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.preference.Preference;
import android.util.AttributeSet;
import android.view.View;

/** Preference row that shows a color swatch on the right side. */
public class ColorPreference extends Preference {

    private Drawable swatch;

    public ColorPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWidgetLayoutResource(R.layout.pref_swatch);
    }

    public ColorPreference(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        setWidgetLayoutResource(R.layout.pref_swatch);
    }

    public ColorPreference(Context context) {
        super(context);
        setWidgetLayoutResource(R.layout.pref_swatch);
    }

    public void setSwatch(Drawable d) {
        swatch = d;
        notifyChanged();
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        View v = view.findViewById(R.id.pref_swatch);
        if (v != null) {
            v.setBackgroundDrawable(swatch);
        }
    }
}
