package com.bi3bju.rattlegram_plus;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cuts the text of a {@link Radiogram} into ordinary Rattlegram messages and joins them again.
 * <p>
 * Part 1 is "RG12 1/2 " and the start of the text. Every later part is "RG12 2/2", a line break and the
 * text that follows. The character at the cut is not sent; how the part starts says what it was:
 * nothing special = a space, an empty line = a line break, "RG12 2/2 +" = cut inside a word too long to fit.
 * No part starts or ends with white space, because receivers trim it.
 * Pure Java so it can be tested off the phone.
 */
final class RadiogramParts {
    /** Text bytes in a plain message. */
    static final int PLAIN_BYTES = 170;
    /**
     * Text bytes in an encrypted message: 98 + 12 (nonce) + 16 (tag) = 126 bytes are 168 Base64 characters.
     * One more byte needs 172, which does not fit in 170.
     */
    static final int ENCRYPTED_BYTES = 98;
    static final int MAX_PARTS = 99;
    /** Longest number, so that the start of a part always leaves room for text. */
    static final int MAX_NUMBER_CHARS = 12;

    private static final Pattern FIRST = Pattern.compile("RG(\\S{1,24}) 1/([1-9]\\d?) ([EPWR] .+)", Pattern.DOTALL);
    private static final Pattern LATER = Pattern.compile("RG(\\S{1,24}) ([1-9]\\d?)/([1-9]\\d?)( \\+)?\n(.*\\S.*)", Pattern.DOTALL);

    private RadiogramParts() {}

    /** One received part. joint is what stood before its text: "", " " or a line break. */
    static final class Part {
        String number, joint, text;
        int index, total;
    }

    /** Returns null if the message is not part of a radiogram. */
    static Part parse(String message) {
        if (message == null || !message.startsWith("RG"))
            return null;
        String raw = message.trim();
        Part p = new Part();
        Matcher m = FIRST.matcher(raw);
        if (m.matches()) {
            p.index = 1;
            p.total = Integer.parseInt(m.group(2));
            p.joint = "";
            p.text = m.group(3);
        } else {
            m = LATER.matcher(raw);
            if (!m.matches())
                return null;
            p.index = Integer.parseInt(m.group(2));
            p.total = Integer.parseInt(m.group(3));
            p.text = m.group(5);
            p.joint = m.group(4) != null ? "" : " ";
            if (m.group(4) == null && p.text.startsWith("\n")) {
                p.joint = "\n";
                p.text = p.text.substring(1);
            }
            if (p.index < 2 || p.index > p.total)
                return null;
        }
        p.number = m.group(1);
        return p;
    }

    /** Cuts the radiogram into as few parts as fit, or returns null if it needs more than MAX_PARTS. */
    static List<String> split(Radiogram r, int maxBytes) {
        String number = Radiogram.token(r.number);
        String text = r.toText();
        for (int total = 1; total <= MAX_PARTS; ++total) {
            if (countFrom(number, text, 0, 1, total, maxBytes) != total)
                continue;
            List<String> parts = new ArrayList<>();
            int start = 0;
            for (int i = 1; i <= total; ++i) {
                int cut = cut(number, text, start, i, total, maxBytes, true);
                parts.add(head(number, text, start, i, total) + text.substring(start, cut));
                start = next(text, cut);
            }
            return parts;
        }
        return null;
    }

    private static String head(String number, String text, int start, int index, int total) {
        String h = "RG" + number + " " + index + "/" + total;
        if (index == 1)
            return h + " ";
        char before = text.charAt(start - 1);
        return h + (before == ' ' ? "\n" : before == '\n' ? "\n\n" : " +\n");
    }

    /** Where the text goes on after a cut: the space or line break at the cut is not sent. */
    private static int next(String text, int cut) {
        return cut < text.length() && isBreak(text.charAt(cut)) ? cut + 1 : cut;
    }

    private static boolean isBreak(char c) {
        return c == ' ' || c == '\n';
    }

    /** Parts needed from start on when each one is filled as far as it goes; more than total means too many. */
    private static int countFrom(String number, String text, int start, int index, int total, int maxBytes) {
        int n = 0;
        while (start < text.length()) {
            if (index + n > total)
                return total + 1;
            start = next(text, cut(number, text, start, index + n, total, maxBytes, false));
            ++n;
        }
        return n;
    }

    /**
     * The end of the part that starts at start. With nice, a cut after a line or a sentence is preferred to
     * one between any two words, if the part stays at least half full and no extra part is needed.
     */
    private static int cut(String number, String text, int start, int index, int total, int maxBytes, boolean nice) {
        int room = maxBytes - utf8(head(number, text, start, index, total));
        int end = start;
        while (end < text.length()) {
            int next = end + Character.charCount(text.codePointAt(end));
            int size = utf8(text.substring(end, next));
            if (size > room)
                break;
            room -= size;
            end = next;
        }
        if (end == text.length())
            return end;
        int word = -1;
        for (int i = end; i > start; --i) {
            if (!isBreak(text.charAt(i)) || isBreak(text.charAt(i - 1)))
                continue;
            if (word < 0) {
                word = i;
                if (!nice)
                    break;
            }
            if (i - start < (end - start) / 2)
                break;
            if ((text.charAt(i) == '\n' || ".!?".indexOf(text.charAt(i - 1)) >= 0)
                    && index + countFrom(number, text, i + 1, index + 1, total, maxBytes) == total)
                return i;
        }
        // A word that does not fit in a part is cut between two characters
        if (word < 0)
            while (end - 1 > start && (isBreak(text.charAt(end - 1)) || isBreak(text.charAt(end))))
                --end;
        return word < 0 ? end : word;
    }

    static int utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8).length;
    }

    /**
     * Joins received parts (in any order, with repeats) into the parts of one radiogram whose check matches, in
     * order; null if there is none yet. Different texts for the same part can be there, when the sender corrected
     * the radiogram or another station uses the same number: the check tells which ones belong together.
     */
    static List<String> match(List<String> received, int total) {
        List<List<String>> choices = new ArrayList<>();
        for (int i = 0; i < total; ++i)
            choices.add(new ArrayList<>());
        // Newest first
        for (int i = received.size() - 1; i >= 0; --i) {
            Part p = parse(received.get(i));
            if (p != null && p.total == total && !choices.get(p.index - 1).contains(received.get(i)))
                choices.get(p.index - 1).add(received.get(i));
        }
        for (List<String> c : choices)
            if (c.isEmpty())
                return null;
        int[] tries = {512};
        return match(choices, new ArrayList<>(), tries);
    }

    private static List<String> match(List<List<String>> choices, List<String> chosen, int[] tries) {
        if (chosen.size() == choices.size())
            return tries[0]-- > 0 && read(chosen) != null ? new ArrayList<>(chosen) : null;
        for (String c : choices.get(chosen.size())) {
            if (tries[0] <= 0)
                return null;
            chosen.add(c);
            List<String> found = match(choices, chosen, tries);
            if (found != null)
                return found;
            chosen.remove(chosen.size() - 1);
        }
        return null;
    }

    /** The radiogram in a complete, ordered list of parts, or null. */
    static Radiogram read(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        String number = null;
        for (String raw : parts) {
            Part p = parse(raw);
            if (p == null)
                return null;
            number = p.number;
            sb.append(p.joint).append(p.text);
        }
        return number == null ? null : Radiogram.parse(number, sb.toString());
    }
}
