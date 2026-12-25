package com.bi3bju.rattlegram_plus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.RelativeSizeSpan;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws a radiogram as the paper form (MODCOM - INDECI), black on white, A5 landscape. Measures in points
 * (1/72 inch), so the phone's font size does not change it. The labels are in the language of the app.
 * Values shrink and wrap to fit; a message too long for the sheet goes on on further sheets.
 */
final class RadiogramSheet {
    /** A5 landscape is half an A4 page. */
    static final int WIDTH = 595, HEIGHT = 421;
    private static final int A4_HEIGHT = 842;
    private static final float MARGIN = 28, INNER = WIDTH - 2 * MARGIN, PAD = 4;
    private static final float LINE_PITCH = 1.5f, MIN_MESSAGE_SIZE = 8.5f;
    /** Least room for the message on the first sheet. */
    private static final float MIN_MESSAGE_HEIGHT = 90;
    private static final float[] COLUMNS = {0.10f, 0.19f, 0.15f, 0.13f, 0.18f, 0.125f, 0.125f};
    private static final float[] BLOCK_COLUMNS = {0.5f, 0.25f, 0.25f};

    private final Context context;
    private final Radiogram r;
    private final String[] months;
    private final Paint rule = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float valueSize = 11, messageSize = 13;
    /** Message lines on each sheet. */
    private final List<List<String>> sheets = new ArrayList<>();

    RadiogramSheet(Context context, Radiogram r) {
        this.context = context;
        this.r = r;
        months = context.getResources().getStringArray(R.array.radiogram_months);
        rule.setColor(Color.BLACK);
        rule.setStyle(Paint.Style.STROKE);
        rule.setStrokeWidth(0.8f);
        while (valueSize > 3 && HEIGHT - 2 * MARGIN - top(null) - bottom(null, 0) < MIN_MESSAGE_HEIGHT)
            valueSize -= 0.5f;
        float room = HEIGHT - 2 * MARGIN - top(null) - bottom(null, 0);
        List<String> lines = messageLines();
        while (messageSize > MIN_MESSAGE_SIZE && lines.size() > linesIn(room)) {
            messageSize -= 0.5f;
            lines = messageLines();
        }
        int from = 0;
        do {
            int to = Math.min(lines.size(), from + linesIn(sheets.isEmpty() ? room : HEIGHT - 2 * MARGIN - 24));
            sheets.add(lines.subList(from, to));
            from = to;
        } while (from < lines.size());
    }

    int sheetCount() {
        return sheets.size();
    }

    private int linesIn(float height) {
        return Math.max(1, (int) (height / (messageSize * LINE_PITCH)));
    }

    private List<String> messageLines() {
        StaticLayout l = layout(r.message, INNER - 2 * PAD, paint(messageSize, false), Layout.Alignment.ALIGN_NORMAL);
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < l.getLineCount(); ++i)
            lines.add(r.message.substring(l.getLineStart(i), l.getLineEnd(i)).trim());
        return lines;
    }

    /** Draws one sheet with its top left corner at 0, 0. */
    void draw(Canvas c, int sheet) {
        c.save();
        c.translate(MARGIN, MARGIN);
        float inner = HEIGHT - 2 * MARGIN;
        float y;
        float end;
        if (sheet == 0) {
            y = top(c);
            float height = bottom(null, 0);
            end = inner - height;
            bottom(c, end);
        } else {
            text(c, context.getString(R.string.radiogram_sheet_continued, r.number, sheet + 1, sheets.size()),
                    0, 0, INNER, paint(12, true), Layout.Alignment.ALIGN_CENTER);
            y = 24;
            end = inner;
        }
        float pitch = messageSize * LINE_PITCH;
        int count = Math.max(sheets.get(sheet).size(), (int) ((end - y) / pitch));
        TextPaint p = paint(messageSize, false);
        for (int i = 0; i < count; ++i) {
            float line = y + (i + 1) * pitch;
            c.drawLine(0, line, INNER, line, rule);
            if (i < sheets.get(sheet).size())
                c.drawText(sheets.get(sheet).get(i), PAD, line - messageSize * 0.3f, p);
        }
        c.restore();
    }

    /** Title, table and addressee. Draws unless c is null; returns the height. */
    private float top(Canvas c) {
        float y = text(c, context.getString(R.string.radiogram_sheet_title), 0, 0, INNER, paint(17, true), Layout.Alignment.ALIGN_CENTER) + 6;
        String[] headings = context.getResources().getStringArray(R.array.radiogram_sheet_headings);
        String[] values = {r.number, null, r.station, String.valueOf(r.wordCount()), r.place,
                Radiogram.hourText(r.time), Radiogram.dateText(r.time, months)};
        y += table(c, 0, y, INNER, COLUMNS, headings, values) + 8;
        y += labelled(c, context.getString(R.string.radiogram_addressee) + ":", r.addressee, y, false) + 2;
        return y;
    }

    /** Sender and the operator's blocks, starting at y. Draws unless c is null; returns the height. */
    private float bottom(Canvas c, float y) {
        float start = y;
        y += 6;
        if (sheets.size() > 1)
            text(c, context.getString(R.string.radiogram_sheet_continues), 0, y - 5, INNER, paint(7, false), Layout.Alignment.ALIGN_OPPOSITE);
        y += labelled(c, context.getString(R.string.radiogram_sender) + ":", r.sender, y, true) + 6;
        y += text(c, context.getString(R.string.radiogram_operator), 0, y, INNER, paint(7.5f, false), Layout.Alignment.ALIGN_NORMAL) + 3;
        float gap = 16, width = (INNER - gap) / 2;
        String[] left = {r.receivedFrom, Radiogram.dateText(r.receivedTime, months), Radiogram.hourText(r.receivedTime)};
        String[] right = {r.sentTo, Radiogram.dateText(r.sentTime, months), Radiogram.hourText(r.sentTime)};
        String date = context.getString(R.string.radiogram_sheet_date), hour = context.getString(R.string.radiogram_sheet_hour);
        String[] leftHeadings = {context.getString(R.string.radiogram_received_from).toUpperCase(Locale.ROOT), date, hour};
        String[] rightHeadings = {context.getString(R.string.radiogram_sent_to).toUpperCase(Locale.ROOT), date, hour};
        float height = Math.max(table(null, 0, y, width, BLOCK_COLUMNS, leftHeadings, left),
                table(null, 0, y, width, BLOCK_COLUMNS, rightHeadings, right));
        table(c, 0, y, width, BLOCK_COLUMNS, leftHeadings, left, height);
        table(c, width + gap, y, width, BLOCK_COLUMNS, rightHeadings, right, height);
        return y + height - start;
    }

    private float labelled(Canvas c, String label, String value, float y, boolean underline) {
        TextPaint bold = paint(11, true);
        float x = bold.measureText(label) + 6;
        float height = Math.max(text(c, label, 0, y, x, bold, Layout.Alignment.ALIGN_NORMAL),
                text(c, value, x, y, INNER - x, fitting(value, INNER - x), Layout.Alignment.ALIGN_NORMAL));
        if (underline && c != null)
            c.drawLine(0, y + height + 1, INNER, y + height + 1, rule);
        return height + (underline ? 1 : 0);
    }

    private float table(Canvas c, float x, float y, float width, float[] columns, String[] headings, String[] values) {
        return table(c, x, y, width, columns, headings, values, 0);
    }

    /** One row of boxes, heading above value; a null value is the priority choice. Returns the height. */
    private float table(Canvas c, float x, float y, float width, float[] columns, String[] headings, String[] values, float height) {
        for (int pass = 0; pass < 2; ++pass) {
            Canvas target = pass == 0 ? null : c;
            float left = x;
            for (int i = 0; i < columns.length; ++i) {
                float w = width * columns[i], inside = w - 2 * PAD;
                CharSequence heading = smallCaps(headings[i]);
                float h = PAD + text(target, heading, left + PAD, y + PAD, inside, headingPaint(headings[i], inside), Layout.Alignment.ALIGN_CENTER);
                if (values[i] == null) {
                    h += text(target, context.getString(R.string.radiogram_sheet_mark_one), left + PAD, y + h, inside, paint(6, false), Layout.Alignment.ALIGN_CENTER) + 1;
                    h += option(target, context.getString(R.string.radiogram_emergency), r.priority == Radiogram.EMERGENCY, left + PAD, y + h, inside);
                    h += option(target, context.getString(R.string.radiogram_urgent), r.priority == Radiogram.PRIORITY, left + PAD, y + h, inside);
                    h += option(target, context.getString(R.string.radiogram_welfare), r.priority == Radiogram.WELFARE, left + PAD, y + h, inside);
                    h += option(target, context.getString(R.string.radiogram_routine), r.priority == Radiogram.ROUTINE, left + PAD, y + h, inside);
                } else {
                    h += 4 + text(target, values[i], left + PAD, y + h + 4, inside, fitting(values[i], inside), Layout.Alignment.ALIGN_CENTER);
                }
                height = Math.max(height, h + PAD);
                left += w;
            }
            if (c == null)
                break;
        }
        if (c != null) {
            float left = x;
            for (float column : columns) {
                c.drawRect(left, y, left + width * column, y + height, rule);
                left += width * column;
            }
        }
        return height;
    }

    private float option(Canvas c, String name, boolean chosen, float x, float y, float width) {
        TextPaint p = paint(8.5f, chosen);
        if (c != null) {
            c.drawText("(", x + 2, y + 9, p);
            if (chosen)
                c.drawText("X", x + 6, y + 9, p);
            c.drawText(")", x + 13, y + 9, p);
        }
        return text(c, name, x + 19, y, width - 19, p, Layout.Alignment.ALIGN_NORMAL);
    }

    /** Draws wrapped text unless c is null; returns its height. */
    private static float text(Canvas c, CharSequence s, float x, float y, float width, TextPaint p, Layout.Alignment align) {
        StaticLayout l = layout(s, width, p, align);
        if (c != null) {
            c.save();
            c.translate(x, y);
            l.draw(c);
            c.restore();
        }
        return l.getHeight();
    }

    private static StaticLayout layout(CharSequence s, float width, TextPaint p, Layout.Alignment align) {
        return StaticLayout.Builder.obtain(s, 0, s.length(), p, (int) width)
                .setAlignment(align).setIncludePad(false).build();
    }

    /** The value size, smaller if a word would otherwise be broken. */
    private TextPaint fitting(String value, float width) {
        TextPaint p = paint(valueSize, false);
        for (String word : value.split(" "))
            while (p.getTextSize() > 6 && p.measureText(word) > (int) width)
                p.setTextSize(p.getTextSize() - 0.5f);
        return p;
    }

    private static TextPaint headingPaint(String heading, float width) {
        TextPaint p = paint(8, true);
        for (String word : heading.split(" "))
            while (p.getTextSize() > 4 && p.measureText(word) > (int) width)
                p.setTextSize(p.getTextSize() - 0.25f);
        return p;
    }

    /** Capitals with a larger first letter in each word: not every phone font has real small caps. */
    private static CharSequence smallCaps(String s) {
        SpannableStringBuilder sb = new SpannableStringBuilder(s);
        for (int i = 1; i < s.length(); ++i)
            if (s.charAt(i) != ' ' && s.charAt(i - 1) != ' ')
                sb.setSpan(new RelativeSizeSpan(0.82f), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private static TextPaint paint(float size, boolean bold) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
        p.setColor(Color.BLACK);
        p.setTextSize(size);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL));
        return p;
    }

    /** All its sheets, one below the other. */
    Bitmap image() {
        float scale = Math.min(3f, (float) Math.sqrt(12e6 / (WIDTH * HEIGHT * (double) sheetCount())));
        Bitmap b = Bitmap.createBitmap(Math.round(WIDTH * scale), Math.round(HEIGHT * scale * sheetCount()), Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        Canvas c = new Canvas(b);
        c.scale(scale, scale);
        for (int i = 0; i < sheetCount(); ++i) {
            draw(c, i);
            c.translate(0, HEIGHT);
        }
        return b;
    }

    /** One radiogram: A5 landscape. Several (or two copies): A4 pages with two sheets on each. */
    static byte[] pdf(Context context, List<Radiogram> radiograms) throws IOException {
        boolean a4 = radiograms.size() > 1;
        PdfDocument doc = new PdfDocument();
        try {
            PdfDocument.Page page = null;
            int pages = 0;
            boolean lowerHalf = false;
            for (Radiogram r : radiograms) {
                RadiogramSheet s = new RadiogramSheet(context, r);
                for (int i = 0; i < s.sheetCount(); ++i) {
                    if (page == null) {
                        page = doc.startPage(new PdfDocument.PageInfo.Builder(WIDTH, a4 ? A4_HEIGHT : HEIGHT, ++pages).create());
                        page.getCanvas().drawColor(Color.WHITE);
                    }
                    Canvas c = page.getCanvas();
                    c.save();
                    c.translate(0, lowerHalf ? HEIGHT : 0);
                    s.draw(c, i);
                    c.restore();
                    if (a4 && !lowerHalf) {
                        lowerHalf = true;
                    } else {
                        lowerHalf = false;
                        doc.finishPage(page);
                        page = null;
                    }
                }
            }
            if (page != null)
                doc.finishPage(page);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.writeTo(out);
            return out.toByteArray();
        } finally {
            doc.close();
        }
    }
}
