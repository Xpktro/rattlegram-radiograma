package com.bi3bju.rattlegram_plus;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Two blocks of text side by side, each in half of the width; one under the other as soon as a text of
 * either needs more than its half.
 */
public final class FluidRow extends LinearLayout {
    /** Tag of a text that may be broken between its words to stay in its half, such as a date and time. */
    static final String MAY_WRAP = "may wrap";
    private final int gap;

    public FluidRow(Context context, AttributeSet attrs) {
        super(context, attrs);
        gap = Math.round(16 * getResources().getDisplayMetrics().density);
        setBaselineAligned(false);
    }

    /** Adds an empty block to put texts in. */
    LinearLayout addBlock() {
        LinearLayout block = new LinearLayout(getContext());
        block.setOrientation(VERTICAL);
        addView(block, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return block;
    }

    private static float widthNeeded(LinearLayout block) {
        float widest = 0;
        for (int i = 0; i < block.getChildCount(); ++i) {
            TextView t = (TextView) block.getChildAt(i);
            for (String piece : t.getText().toString().split(MAY_WRAP.equals(t.getTag()) ? "\\s+" : "\n"))
                widest = Math.max(widest, t.getPaint().measureText(piece) + t.getPaddingLeft() + t.getPaddingRight());
        }
        return widest;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int half = (MeasureSpec.getSize(widthSpec) - gap) / 2;
        boolean fits = true;
        for (int i = 0; i < getChildCount(); ++i)
            // A pixel to spare for rounding
            fits &= widthNeeded((LinearLayout) getChildAt(i)) + 1 <= half;
        setOrientation(fits ? HORIZONTAL : VERTICAL);
        for (int i = 0; i < getChildCount(); ++i) {
            View block = getChildAt(i);
            LayoutParams p = (LayoutParams) block.getLayoutParams();
            p.width = fits ? half : ViewGroup.LayoutParams.MATCH_PARENT;
            p.setMarginEnd(fits && i == 0 ? gap : 0);
            p.resolveLayoutDirection(getLayoutDirection());
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
