package com.bi3bju.rattlegram_plus;

import android.content.Context;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Buttons side by side, sharing the width by their weights. When the system font is so large that a label would not fit, the text
 * of all of them shrinks together, just enough for the longest one.
 */
public final class ButtonRow extends LinearLayout {
    /** The size asked for by the layout and the system font. */
    private float wanted;

    public ButtonRow(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int count = getChildCount();
        if (count > 0 && MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
            if (wanted == 0)
                wanted = ((TextView) getChildAt(0)).getTextSize();
            int free = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
            float weights = 0;
            for (int i = 0; i < count; ++i) {
                if (getChildAt(i).getVisibility() == GONE)
                    continue;
                LayoutParams p = (LayoutParams) getChildAt(i).getLayoutParams();
                free -= p.leftMargin + p.rightMargin;
                weights += p.weight;
            }
            float size = wanted;
            for (int i = 0; i < count; ++i) {
                TextView t = (TextView) getChildAt(i);
                if (t.getVisibility() == GONE)
                    continue;
                // Two pixels to spare for rounding
                float room = free * ((LayoutParams) t.getLayoutParams()).weight / weights - t.getPaddingLeft() - t.getPaddingRight() - 2;
                float needed = t.getPaint().measureText(t.getText().toString()) * wanted / t.getTextSize();
                size = Math.min(size, (float) Math.floor(wanted * room / needed));
            }
            for (int i = 0; i < count; ++i) {
                TextView t = (TextView) getChildAt(i);
                if (size > 0 && t.getTextSize() != size)
                    t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
