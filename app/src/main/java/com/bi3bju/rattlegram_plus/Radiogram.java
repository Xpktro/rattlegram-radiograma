package com.bi3bju.rattlegram_plus;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * One emergency radiogram (the MODCOM - INDECI paper form) and its text form. {@link RadiogramParts} cuts the
 * text into messages. The text, after the "RG12 1/2 " that starts every message:
 * <pre>
 * P OA2CBZ CAJAMARCA 2407311825      priority, station of origin, place of origin, reception time
 * A: OA4O - RENER                    addressee
 * Las instalaciones han quedado ...  the message; may have several lines
 * DE: OA3CAA                         sender
 * REC: OA3CAA 2407311840             received from (left out when empty)
 * ENV: OA4O 2407311850               sent to (left out when empty)
 * #4F7A                              check of everything above
 * </pre>
 * Why free text cannot confuse the parser: a line is found by its position, never by searching for a label.
 * The first line starts with the priority and ends with the time, both always present ("-" when empty). The
 * station cannot contain a space (it travels as "_"), so whatever is left is the place. "A:" is always line 2.
 * The end is read backwards: check, ENV, REC, and then "DE:", which is always sent even when empty, so a
 * message line that looks like a label stays part of the message.
 * Pure Java so it can be tested off the phone.
 */
final class Radiogram {
    /** Welfare is not on the original paper form. */
    static final char EMERGENCY = 'E', PRIORITY = 'P', WELFARE = 'W', ROUTINE = 'R';
    private static final Pattern FIRST_LINE = Pattern.compile("([EPWR]) (\\S+) (?:(.*) )?(\\d{10}|-)");
    private static final Pattern BLOCK = Pattern.compile("(?:(.*) )?(\\d{10}|-)");

    String number = "";
    char priority = ROUTINE;
    String station = "";
    String place = "";
    /** Times are the 10 digits YYMMDDHHMM as written on the form, or "" when not filled in. */
    String time = "";
    String addressee = "";
    String message = "";
    String sender = "";
    String receivedFrom = "", receivedTime = "";
    String sentTo = "", sentTime = "";

    /** Brings every field to the exact form the other station will read, so both ends show the same. */
    void normalize() {
        number = fromToken(token(number));
        station = fromToken(token(station));
        place = oneLine(place);
        addressee = oneLine(addressee);
        message = multiLine(message);
        sender = oneLine(sender);
        receivedFrom = oneLine(receivedFrom);
        sentTo = oneLine(sentTo);
    }

    /** The whole text, ending with the check line. Call normalize() first. */
    String toText() {
        StringBuilder sb = new StringBuilder();
        sb.append(priority).append(' ').append(station.isEmpty() ? "-" : token(station)).append(' ');
        if (!place.isEmpty())
            sb.append(place).append(' ');
        sb.append(time.isEmpty() ? "-" : time);
        line(sb, "A:", addressee);
        if (!message.isEmpty())
            sb.append('\n').append(message);
        line(sb, "DE:", sender);
        block(sb, "REC:", receivedFrom, receivedTime);
        block(sb, "ENV:", sentTo, sentTime);
        String text = sb.toString();
        return text + "\n" + check(token(number), text);
    }

    private static void line(StringBuilder sb, String label, String value) {
        sb.append('\n').append(label);
        if (!value.isEmpty())
            sb.append(' ').append(value);
    }

    private static void block(StringBuilder sb, String label, String who, String when) {
        if (!who.isEmpty() || !when.isEmpty())
            line(sb, label, (who.isEmpty() ? "" : who + " ") + (when.isEmpty() ? "-" : when));
    }

    /** Reads a complete text back; null if its check does not match or it is not a radiogram. */
    static Radiogram parse(String numberToken, String text) {
        int last = text.lastIndexOf('\n');
        if (last < 0 || !text.substring(last + 1).equals(check(numberToken, text.substring(0, last))))
            return null;
        String[] lines = text.substring(0, last).split("\n", -1);
        Matcher first = FIRST_LINE.matcher(lines[0]);
        if (!first.matches() || lines.length < 3 || !isLabel(lines[1], "A:"))
            return null;
        Radiogram r = new Radiogram();
        r.number = fromToken(numberToken);
        r.priority = first.group(1).charAt(0);
        r.station = fromToken(blankDash(first.group(2)));
        r.place = first.group(3) == null ? "" : first.group(3);
        r.time = blankDash(first.group(4));
        r.addressee = value(lines[1], "A:");
        int end = lines.length - 1;
        if (isLabel(lines[end], "ENV:")) {
            Matcher m = BLOCK.matcher(value(lines[end--], "ENV:"));
            if (!m.matches())
                return null;
            r.sentTo = m.group(1) == null ? "" : m.group(1);
            r.sentTime = blankDash(m.group(2));
        }
        if (isLabel(lines[end], "REC:")) {
            Matcher m = BLOCK.matcher(value(lines[end--], "REC:"));
            if (!m.matches())
                return null;
            r.receivedFrom = m.group(1) == null ? "" : m.group(1);
            r.receivedTime = blankDash(m.group(2));
        }
        if (end < 2 || !isLabel(lines[end], "DE:"))
            return null;
        r.sender = value(lines[end], "DE:");
        StringBuilder body = new StringBuilder();
        for (int i = 2; i < end; ++i)
            body.append(i > 2 ? "\n" : "").append(lines[i]);
        r.message = body.toString();
        return r;
    }

    private static boolean isLabel(String line, String label) {
        return line.equals(label) || line.startsWith(label + " ");
    }

    private static String value(String line, String label) {
        return line.length() <= label.length() ? "" : line.substring(label.length() + 1);
    }

    private static String blankDash(String s) {
        return s.equals("-") ? "" : s;
    }

    /** "#" and the low 16 bits of the CRC-32 of the number and the text: tells mixed-up parts apart. */
    static String check(String numberToken, String text) {
        CRC32 crc = new CRC32();
        crc.update((numberToken + "\n" + text).getBytes(StandardCharsets.UTF_8));
        return String.format(Locale.US, "#%04X", crc.getValue() & 0xffff);
    }


    /** Cantidad de palabras: the words of the message; a lone dash or other sign is not a word. */
    int wordCount() {
        int n = 0;
        for (String w : message.split("\\s+"))
            for (int i = 0; i < w.length(); ++i)
                if (Character.isLetterOrDigit(w.charAt(i))) {
                    ++n;
                    break;
                }
        return n;
    }

    // ---- Text clean-up

    /** One line, single spaces, accents in their short (composed) form. */
    static String oneLine(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFC)
                .replaceAll("[\\p{Z}\\p{Cc}]+", " ").trim();
    }

    /** Keeps line breaks, and at most one empty line in a row; no spaces around a line break. */
    static String multiLine(String s) {
        if (s == null)
            return "";
        StringBuilder sb = new StringBuilder();
        for (String line : s.replace("\r\n", "\n").replaceAll("[\\r\\u2028\\u2029]", "\n").split("\n", -1))
            sb.append(oneLine(line)).append('\n');
        return sb.toString().replaceAll("\n{3,}", "\n\n").trim();
    }

    /** A field that must stay in one piece on the air: its spaces travel as "_". */
    static String token(String s) {
        return oneLine(s.replace('_', ' ')).replace(' ', '_');
    }

    static String fromToken(String s) {
        return s.replace('_', ' ');
    }

    // ---- Times

    static String timeOf(Calendar c) {
        return String.format(Locale.US, "%02d%02d%02d%02d%02d", c.get(Calendar.YEAR) % 100, c.get(Calendar.MONTH) + 1,
                c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    /** The time on a calendar; now if there is none or it is not a real date. */
    static Calendar calendarOf(String time) {
        Calendar c = Calendar.getInstance();
        if (!isRealTime(time))
            return c;
        c.clear();
        c.set(2000 + two(time, 0), two(time, 2) - 1, two(time, 4), two(time, 6), two(time, 8));
        return c;
    }

    /** "31Jul24", with the month names of the language on screen; the digits as they came if they are not a date. */
    static String dateText(String time, String[] months) {
        if (time.isEmpty())
            return "";
        return isRealTime(time) ? time.substring(4, 6) + months[two(time, 2) - 1] + time.substring(0, 2) : time.substring(0, 6);
    }

    /** "18:25". */
    static String hourText(String time) {
        return time.isEmpty() ? "" : time.substring(6, 8) + ":" + time.substring(8);
    }

    private static boolean isRealTime(String t) {
        return t != null && t.matches("[0-9]{10}") && two(t, 2) >= 1 && two(t, 2) <= 12
                && two(t, 4) >= 1 && two(t, 4) <= 31 && two(t, 6) < 24 && two(t, 8) < 60;
    }

    private static int two(String s, int at) {
        return (s.charAt(at) - '0') * 10 + s.charAt(at + 1) - '0';
    }
}
