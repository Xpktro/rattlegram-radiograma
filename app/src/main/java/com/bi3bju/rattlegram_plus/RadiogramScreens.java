package com.bi3bju.rattlegram_plus;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * The radiogram screens: the form, the received or sent radiogram as large text, and the paper form as a
 * picture. The text scrolls, and what does not fit side by side goes one under the other, so nothing is cut
 * off at the largest system font size.
 */
final class RadiogramScreens {
    /** What the screens need from the app. */
    interface Host {
        /** Rough time on the air. */
        int seconds(int parts);

        /** True if it started sending. */
        boolean send(Radiogram r);

        void keepDraft(Radiogram r);

        /** Sends the parts (1, 2, ...) of the entry again. */
        void sendAgain(String entry, List<Integer> parts);

        /** The acknowledgments of the entry, in the language on screen. */
        String notes(String entry);

        boolean isSending(String entry);

        void stopSending();

        /** Asks what goes on the page and saves the PDF. */
        void exportPdf(Radiogram r);

        void saveImage(Radiogram r, Bitmap image);
    }

    private final Activity activity;
    private final Host host;
    /** While the form is open: its window, and what keeps its contents as the draft. */
    private Dialog form;
    private Runnable keepForm;

    RadiogramScreens(Activity activity, Host host) {
        this.activity = activity;
        this.host = host;
    }

    private String s(int id, Object... args) {
        return activity.getString(id, args);
    }

    private Dialog screen(View view) {
        Dialog d = new Dialog(activity, R.style.Theme_Radiogram);
        // The screen itself keeps clear of the system bars and the keyboard. Android 15 no longer does it for the
        // app, and this way it is the same on every version: the view inside gets smaller, and full size again
        FrameLayout frame = new FrameLayout(activity);
        frame.setBackgroundColor(Color.BLACK);
        view.setBackgroundColor(activity.getResources().getColor(R.color.radiogram_background));
        frame.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ViewCompat.setOnApplyWindowInsetsListener(frame, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            int keyboard = insets.isVisible(WindowInsetsCompat.Type.ime()) ? insets.getInsets(WindowInsetsCompat.Type.ime()).bottom : 0;
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard));
            return WindowInsetsCompat.CONSUMED;
        });
        // Coming back from another window, such as the date picker, the keyboard may have gone meanwhile
        frame.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> ViewCompat.requestApplyInsets(frame));
        d.setContentView(frame);
        if (d.getWindow() != null) {
            WindowCompat.setDecorFitsSystemWindows(d.getWindow(), false);
            // The bars show the black frame. Android 15 ignores the theme's bar colours and, with Home and Back
            // buttons, tints that bar with the window's background, which is white in the light theme
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            d.getWindow().setStatusBarColor(Color.TRANSPARENT);
            d.getWindow().setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                d.getWindow().setStatusBarContrastEnforced(false);
                d.getWindow().setNavigationBarContrastEnforced(false);
            }
            WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(d.getWindow(), frame);
            bars.setAppearanceLightStatusBars(false);
            bars.setAppearanceLightNavigationBars(false);
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            // The app lock also keeps the app's windows out of screenshots
            if ((activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0)
                d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        return d;
    }

    // ---- Form

    boolean isFormOpen() {
        return form != null;
    }

    /** Keeps what is typed so far: Android may close the app or rebuild the screen without a word. */
    void keepOpenForm() {
        if (form != null)
            keepForm.run();
    }

    /** The activity is going away; its form must not outlive it. */
    void closeForm() {
        if (form != null)
            form.dismiss();
    }

    /** A date and time that can be set, set to now, or left empty. */
    private final class TimeField {
        final TextView text;
        final View clear;
        String value = "";

        TimeField(View row) {
            text = row.findViewById(R.id.radiogram_time_text);
            clear = row.findViewById(R.id.radiogram_time_clear);
            row.findViewById(R.id.radiogram_time_set).setOnClickListener(v -> pick());
            row.findViewById(R.id.radiogram_time_now).setOnClickListener(v -> set(Radiogram.timeOf(Calendar.getInstance())));
            clear.setOnClickListener(v -> set(""));
        }

        void set(String time) {
            value = time;
            text.setText(time.isEmpty() ? s(R.string.radiogram_no_time) : when(time));
            // It keeps its place, so the other two buttons do not move
            clear.setEnabled(!time.isEmpty());
            clear.setAlpha(time.isEmpty() ? 0.4f : 1);
        }

        private void pick() {
            Calendar c = Radiogram.calendarOf(value);
            int theme = activity.getResources().getConfiguration().fontScale > 1.3f
                    ? R.style.Theme_Radiogram_Picker_Wheels : R.style.Theme_Radiogram_Picker;
            new DatePickerDialog(activity, theme, (dv, year, month, day) ->
                    new TimePickerDialog(activity, theme, (tv, hour, minute) -> {
                        c.set(year, month, day, hour, minute);
                        set(Radiogram.timeOf(c));
                    }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show(),
                    c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        }
    }

    Dialog showForm(Radiogram start) {
        View view = activity.getLayoutInflater().inflate(R.layout.radiogram_form, null);
        EditText number = view.findViewById(R.id.radiogram_number);
        RadioGroup priority = view.findViewById(R.id.radiogram_priority);
        EditText station = view.findViewById(R.id.radiogram_station);
        EditText place = view.findViewById(R.id.radiogram_place);
        TimeField time = new TimeField(view.findViewById(R.id.radiogram_time));
        EditText addressee = view.findViewById(R.id.radiogram_addressee);
        EditText message = view.findViewById(R.id.radiogram_message);
        TextView words = view.findViewById(R.id.radiogram_words);
        EditText sender = view.findViewById(R.id.radiogram_sender);
        EditText receivedFrom = view.findViewById(R.id.radiogram_received_from);
        TimeField receivedTime = new TimeField(view.findViewById(R.id.radiogram_received_time));
        EditText sentTo = view.findViewById(R.id.radiogram_sent_to);
        TimeField sentTime = new TimeField(view.findViewById(R.id.radiogram_sent_time));
        TextView size = view.findViewById(R.id.radiogram_size);
        Button send = view.findViewById(R.id.radiogram_send);

        number.setFilters(new InputFilter[]{new InputFilter.LengthFilter(RadiogramParts.MAX_NUMBER_CHARS)});
        number.setText(start.number);
        priority.check(start.priority == Radiogram.EMERGENCY ? R.id.radiogram_emergency
                : start.priority == Radiogram.PRIORITY ? R.id.radiogram_urgent
                : start.priority == Radiogram.WELFARE ? R.id.radiogram_welfare : R.id.radiogram_routine);
        station.setText(start.station);
        place.setText(start.place);
        time.set(start.time);
        addressee.setText(start.addressee);
        message.setText(start.message);
        sender.setText(start.sender);
        receivedFrom.setText(start.receivedFrom);
        receivedTime.set(start.receivedTime);
        sentTo.setText(start.sentTo);
        sentTime.set(start.sentTime);

        java.util.concurrent.Callable<Radiogram> read = () -> {
            Radiogram r = new Radiogram();
            r.number = number.getText().toString();
            int id = priority.getCheckedRadioButtonId();
            r.priority = id == R.id.radiogram_emergency ? Radiogram.EMERGENCY
                    : id == R.id.radiogram_urgent ? Radiogram.PRIORITY
                    : id == R.id.radiogram_welfare ? Radiogram.WELFARE : Radiogram.ROUTINE;
            r.station = station.getText().toString();
            r.place = place.getText().toString();
            r.time = time.value;
            r.addressee = addressee.getText().toString();
            r.message = message.getText().toString();
            r.sender = sender.getText().toString();
            r.receivedFrom = receivedFrom.getText().toString();
            r.receivedTime = receivedTime.value;
            r.sentTo = sentTo.getText().toString();
            r.sentTime = sentTime.value;
            r.normalize();
            return r;
        };
        View numberMissing = view.findViewById(R.id.radiogram_number_missing);
        View stationMissing = view.findViewById(R.id.radiogram_station_missing);
        View messageMissing = view.findViewById(R.id.radiogram_message_missing);
        Runnable update = () -> {
            Radiogram r = call(read);
            if (!r.number.isEmpty())
                numberMissing.setVisibility(View.GONE);
            if (!r.station.isEmpty())
                stationMissing.setVisibility(View.GONE);
            if (!r.message.isEmpty())
                messageMissing.setVisibility(View.GONE);
            words.setText(activity.getResources().getQuantityString(R.plurals.radiogram_words, r.wordCount(), r.wordCount()));
            List<String> parts = RadiogramParts.split(r, RadiogramParts.PLAIN_BYTES);
            size.setText(parts == null ? s(R.string.radiogram_too_long)
                    : activity.getResources().getQuantityString(R.plurals.radiogram_size, parts.size(), parts.size(), host.seconds(parts.size())));
            send.setEnabled(parts != null);
        };
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                update.run();
            }
        };
        for (EditText e : new EditText[]{number, station, place, addressee, message, sender, receivedFrom, sentTo})
            e.addTextChangedListener(watcher);
        update.run();

        // The keyboard opened or closed: the field being typed in stays in view
        view.addOnLayoutChangeListener((v, l, t, right, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot)
                view.post(() -> showField(view, view.findFocus()));
        });

        Dialog dialog = screen(view);
        // Leaving in any way but sending keeps what was typed
        boolean[] done = {false};
        form = dialog;
        keepForm = () -> host.keepDraft(call(read));
        dialog.setOnDismissListener(d -> {
            form = null;
            if (!done[0])
                host.keepDraft(call(read));
        });
        view.findViewById(R.id.radiogram_cancel).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.radiogram_clear).setOnClickListener(v -> new AlertDialog.Builder(activity, R.style.Theme_AlertDialog)
                .setMessage(R.string.radiogram_clear_prompt)
                .setPositiveButton(R.string.radiogram_clear, (d, w) -> {
                    done[0] = true;
                    host.keepDraft(null);
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.radiogram_back, null)
                .show());
        send.setOnClickListener(v -> {
            Radiogram r = call(read);
            // Only what makes the radiogram usable is required
            if (missing(numberMissing, r.number) | missing(stationMissing, r.station) | missing(messageMissing, r.message)) {
                EditText first = r.number.isEmpty() ? number : r.station.isEmpty() ? station : message;
                first.requestFocus();
                view.post(() -> showField(view, first));
                Toast.makeText(activity, R.string.radiogram_fill_in, Toast.LENGTH_LONG).show();
                return;
            }
            if (host.send(r)) {
                done[0] = true;
                host.keepDraft(null);
                dialog.dismiss();
            }
        });
        dialog.show();
        return dialog;
    }

    /**
     * Says under the field that it is needed. Not with EditText.setError: its bubble is a window of its own that
     * takes part in where the keyboard goes, and on some phones the field could then not be typed in.
     */
    private static boolean missing(View note, String value) {
        note.setVisibility(value.isEmpty() ? View.VISIBLE : View.GONE);
        return value.isEmpty();
    }

    /** Scrolls to a field with its label and note, or to the line being typed if all that does not fit. */
    private static void showField(View scroll, View field) {
        if (!(field instanceof EditText) || !(field.getParent() instanceof LinearLayout))
            return;
        LinearLayout box = (LinearLayout) field.getParent();
        int i = box.indexOfChild(field);
        Rect r = new Rect(0, 0, field.getWidth(), field.getHeight());
        if (i > 0)
            r.top = box.getChildAt(i - 1).getTop() - field.getTop();
        View next = box.getChildAt(i + 1);
        if (next != null && next.getVisibility() == View.VISIBLE && next instanceof TextView && !(next instanceof Button))
            r.bottom = next.getBottom() - field.getTop();
        if (r.height() > scroll.getHeight()) {
            EditText e = (EditText) field;
            if (e.getLayout() == null)
                return;
            int line = e.getLayout().getLineForOffset(Math.max(0, e.getSelectionEnd()));
            r.top = e.getTotalPaddingTop() + e.getLayout().getLineTop(line);
            r.bottom = e.getTotalPaddingTop() + e.getLayout().getLineBottom(line);
        }
        // Not "immediate": that would leave ScrollView's own animation running, which then undoes it
        field.requestRectangleOnScreen(r, false);
    }

    private static Radiogram call(java.util.concurrent.Callable<Radiogram> c) {
        try {
            return c.call();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- List preview

    /** Fills the small paper form in the message list. */
    void fillPreview(View v, String entry, RadiogramItem it) {
        // With very large text the name of the form needs the whole width
        v.findViewById(R.id.radiogram_item_icon).setVisibility(
                activity.getResources().getConfiguration().fontScale > 1.3f ? View.GONE : View.VISIBLE);
        TextView title = v.findViewById(R.id.radiogram_item_title);
        TextView number = v.findViewById(R.id.radiogram_item_number);
        TextView priority = v.findViewById(R.id.radiogram_item_priority);
        TextView addressee = v.findViewById(R.id.radiogram_item_addressee);
        TextView status = v.findViewById(R.id.radiogram_item_status);
        String first = entry.substring(0, entry.indexOf('\n'));
        // Time and station; "Received" or "Transmitted" is said by the status below
        int dash = first.indexOf(" - ");
        title.setText((dash < 0 ? "" : first.substring(0, dash) + " - ") + it.station + (it.encrypted ? " 🔒" : ""));
        number.setText(s(R.string.radiogram_number_value, Radiogram.fromToken(it.number)));
        char p = it.priority();
        priority.setText(priorityName(p));
        priority.setBackgroundTintList(ColorStateList.valueOf(priorityColor(p)));
        String to = it.addressee();
        addressee.setText(s(R.string.radiogram_addressee_value, to == null ? "…" : to.isEmpty() ? "—" : to));
        String start = it.messageStart();
        ((TextView) v.findViewById(R.id.radiogram_item_message)).setText(start == null ? "…" : start);
        String notes = host.notes(entry);
        status.setText(notes.isEmpty() ? status(entry, it) : status(entry, it) + "\n" + notes);
        status.setTextColor(activity.getResources().getColor(it.complete ? R.color.gray : R.color.radiogram_missing));
    }

    private String priorityName(char p) {
        return p == 0 ? "…" : s(p == Radiogram.EMERGENCY ? R.string.radiogram_emergency
                : p == Radiogram.PRIORITY ? R.string.radiogram_urgent
                : p == Radiogram.WELFARE ? R.string.radiogram_welfare : R.string.radiogram_routine);
    }

    private int priorityColor(char p) {
        return activity.getResources().getColor(p == 0 ? R.color.radiogram_unknown : p == Radiogram.EMERGENCY ? R.color.radiogram_emergency
                : p == Radiogram.PRIORITY ? R.color.radiogram_urgent
                : p == Radiogram.WELFARE ? R.color.radiogram_welfare : R.color.radiogram_routine);
    }

    String status(String entry, RadiogramItem it) {
        if (it.sent) {
            int gone = it.goneCount();
            if (host.isSending(entry))
                return s(R.string.radiogram_sending, gone, it.total);
            return gone == it.total ? s(R.string.radiogram_sent) : s(R.string.radiogram_interrupted, gone, it.total);
        }
        if (it.complete)
            return s(R.string.radiogram_complete);
        List<Integer> missing = it.missing();
        if (missing.isEmpty())
            return s(R.string.radiogram_mixed);
        return activity.getResources().getQuantityString(R.plurals.radiogram_missing, missing.size(), list(missing), it.total);
    }

    private static String list(List<Integer> numbers) {
        String l = numbers.toString();
        return l.substring(1, l.length() - 1);
    }

    // ---- Radiogram as large text

    void show(String entry, RadiogramItem it) {
        View view = activity.getLayoutInflater().inflate(R.layout.radiogram_view, null);
        LinearLayout box = view.findViewById(R.id.radiogram_content);
        Dialog dialog = screen(view);
        add(box, s(R.string.radiogram_heading), 26, true, 0);
        add(box, status(entry, it), 18, false, 4);
        if (!host.notes(entry).isEmpty())
            add(box, host.notes(entry), 18, false, 4);
        if (it.complete)
            fields(box, it.radiogram());
        else
            incomplete(box, it);
        View actions = view.findViewById(R.id.radiogram_actions);
        view.findViewById(R.id.radiogram_files).setVisibility(it.complete ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.radiogram_view_image).setOnClickListener(v -> showImage(it.radiogram()));
        view.findViewById(R.id.radiogram_view_pdf).setOnClickListener(v -> host.exportPdf(it.radiogram()));
        view.findViewById(R.id.radiogram_close).setOnClickListener(v -> dialog.dismiss());
        if (it.sent) {
            Button send = view.findViewById(R.id.radiogram_view_send);
            boolean sending = host.isSending(entry);
            send.setVisibility(View.VISIBLE);
            send.setText(sending ? R.string.radiogram_stop : R.string.radiogram_send_again);
            send.setOnClickListener(v -> {
                if (sending) {
                    host.stopSending();
                    dialog.dismiss();
                } else {
                    sendAgain(dialog, entry, it.total);
                }
            });
        }
        // On a low screen (phone on its side) the buttons would leave little room to read: they go after the text
        if (activity.getResources().getConfiguration().screenHeightDp < 480) {
            ((ViewGroup) actions.getParent()).removeView(actions);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            // Its rows have the same margin at the sides as the text
            p.setMargins(-dp(16), dp(16), -dp(16), 0);
            box.addView(actions, p);
        }
        dialog.show();
    }

    /** Sends all of it again; if it has several parts, asks whether all or only one of them. */
    private void sendAgain(Dialog dialog, String entry, int total) {
        List<Integer> all = new ArrayList<>();
        List<String> names = new ArrayList<>();
        names.add(s(R.string.radiogram_send_all));
        for (int i = 1; i <= total; ++i) {
            all.add(i);
            names.add(s(R.string.radiogram_part, i, total));
        }
        if (total == 1) {
            dialog.dismiss();
            host.sendAgain(entry, all);
            return;
        }
        new AlertDialog.Builder(activity, R.style.Theme_AlertDialog)
                .setTitle(R.string.radiogram_send_again)
                .setItems(names.toArray(new String[0]), (d, which) -> {
                    dialog.dismiss();
                    host.sendAgain(entry, which == 0 ? all : Collections.singletonList(which));
                })
                .setNegativeButton(R.string.radiogram_back, null)
                .show();
    }

    /** In about the order of the paper form. */
    private void fields(LinearLayout box, Radiogram r) {
        FluidRow first = row(box);
        field(first.addBlock(), R.string.radiogram_number, r.number);
        TextView p = field(first.addBlock(), R.string.radiogram_priority, priorityName(r.priority));
        p.setTextColor(activity.getResources().getColor(R.color.white));
        p.setBackgroundColor(priorityColor(r.priority));
        int pad = dp(8);
        p.setPadding(pad, pad / 2, pad, pad / 2);
        FluidRow origin = row(box);
        field(origin.addBlock(), R.string.radiogram_station, r.station);
        field(origin.addBlock(), R.string.radiogram_place, r.place);
        FluidRow count = row(box);
        field(count.addBlock(), R.string.radiogram_word_count, String.valueOf(r.wordCount()));
        field(count.addBlock(), R.string.radiogram_view_time, when(r.time)).setTag(FluidRow.MAY_WRAP);
        field(box, R.string.radiogram_addressee, r.addressee);
        field(box, R.string.radiogram_message, r.message);
        field(box, R.string.radiogram_sender, r.sender);
        FluidRow last = row(box);
        station(last.addBlock(), R.string.radiogram_received_from, r.receivedFrom, when(r.receivedTime));
        station(last.addBlock(), R.string.radiogram_sent_to, r.sentTo, when(r.sentTime));
    }

    private void incomplete(LinearLayout box, RadiogramItem it) {
        add(box, s(R.string.radiogram_ask_again, it.station, Radiogram.fromToken(it.number)), 18, false, 12);
        for (int i = 1; i <= it.total; ++i) {
            RadiogramParts.Part p = it.newest(i);
            add(box, s(R.string.radiogram_part, i, it.total), 16, true, 16);
            add(box, p == null ? s(R.string.radiogram_not_arrived) : p.text.trim(), 22, false, 2);
        }
    }

    private String when(String time) {
        return time.isEmpty() ? "" : Radiogram.dateText(time, activity.getResources().getStringArray(R.array.radiogram_months))
                + "  " + Radiogram.hourText(time);
    }

    /** Who it came from or went to, with the date and time below. */
    private void station(LinearLayout block, int label, String name, String time) {
        TextView first = field(block, label, name.isEmpty() ? time : name);
        if (name.isEmpty())
            first.setTag(FluidRow.MAY_WRAP);
        else if (!time.isEmpty())
            add(block, time, 22, false, 2).setTag(FluidRow.MAY_WRAP);
    }

    private FluidRow row(LinearLayout box) {
        FluidRow row = new FluidRow(activity, null);
        box.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private TextView field(LinearLayout box, int label, String value) {
        add(box, s(label), 16, true, 16);
        return add(box, value.isEmpty() ? "—" : value, 22, false, 2);
    }

    private TextView add(LinearLayout box, String text, int sp, boolean bold, int topDp) {
        TextView t = new TextView(activity);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(activity.getResources().getColor(R.color.radiogram_text));
        t.setTextIsSelectable(!bold);
        if (bold)
            t.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(topDp);
        box.addView(t, p);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }

    // ---- Paper form as a picture

    void showImage(Radiogram r) {
        View view = activity.getLayoutInflater().inflate(R.layout.radiogram_image, null);
        Bitmap picture = new RadiogramSheet(activity, r).image();
        ZoomImageView image = new ZoomImageView(activity, picture);
        image.setContentDescription(s(R.string.radiogram_image_description));
        ((ViewGroup) view.findViewById(R.id.radiogram_image)).addView(image);
        Dialog dialog = screen(view);
        view.findViewById(R.id.radiogram_zoom_in).setOnClickListener(v -> image.zoom(1.5f));
        view.findViewById(R.id.radiogram_zoom_out).setOnClickListener(v -> image.zoom(1 / 1.5f));
        view.findViewById(R.id.radiogram_save_image).setOnClickListener(v -> host.saveImage(r, picture));
        view.findViewById(R.id.radiogram_close).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }
}
