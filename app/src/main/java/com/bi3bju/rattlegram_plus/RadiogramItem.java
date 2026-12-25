package com.bi3bju.rattlegram_plus;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * A sent or received radiogram as kept in the message list. List entries are plain strings, so it is one line:
 * a marker and JSON. Received parts are kept there from the first one on, so an incomplete radiogram can still
 * be completed after the app was closed. Pure Java so it can be tested off the phone.
 */
final class RadiogramItem {
    static final String MARKER = "📄[radiograma]";
    /** Parts kept while incomplete, in case they do not match each other. */
    private static final int MAX_KEPT = 200;

    boolean sent, encrypted;
    /** Call sign of the station that transmitted it. */
    String station = "";
    /** The number as it travels (see Radiogram.token). */
    String number = "";
    int total;
    /** Complete: its parts in order. Incomplete: whatever has arrived. */
    List<String> parts = new ArrayList<>();
    boolean complete;
    /** For a sent radiogram: which parts have gone out. */
    boolean[] gone = {};

    private Radiogram radiogram;

    static RadiogramItem outgoing(String station, Radiogram r, List<String> parts, boolean encrypted) {
        RadiogramItem it = new RadiogramItem();
        it.sent = true;
        it.encrypted = encrypted;
        it.station = station;
        it.number = Radiogram.token(r.number);
        it.replaceParts(parts);
        it.complete = true;
        return it;
    }

    static RadiogramItem incoming(String station, RadiogramParts.Part first, boolean encrypted) {
        RadiogramItem it = new RadiogramItem();
        it.station = station;
        it.encrypted = encrypted;
        it.number = first.number;
        it.total = first.total;
        return it;
    }

    /** Whether the part can belong to this received, still incomplete radiogram. */
    boolean waitsFor(String from, RadiogramParts.Part p, boolean encrypted) {
        return !sent && !complete && sameHeading(from, p, encrypted);
    }

    /** Whether this complete radiogram already has exactly this part. */
    boolean alreadyHas(String from, RadiogramParts.Part p, boolean encrypted, String raw) {
        return !sent && complete && sameHeading(from, p, encrypted) && parts.get(p.index - 1).equals(raw);
    }

    private boolean sameHeading(String from, RadiogramParts.Part p, boolean encrypted) {
        return station.equals(from) && number.equals(p.number) && total == p.total && this.encrypted == encrypted;
    }

    /** Adds a received part; complete is true afterwards if the radiogram can now be read. */
    void add(String raw) {
        parts.remove(raw);
        parts.add(raw);
        if (parts.size() > MAX_KEPT)
            parts.remove(0);
        List<String> found = RadiogramParts.match(parts, total);
        if (found != null) {
            parts = found;
            complete = true;
        }
    }

    void replaceParts(List<String> parts) {
        this.parts = new ArrayList<>(parts);
        total = parts.size();
        gone = new boolean[total];
        radiogram = null;
    }

    /** The parts that have not arrived. Empty but not complete: the ones that did do not match each other. */
    List<Integer> missing() {
        List<Integer> list = new ArrayList<>();
        for (int i = 1; i <= total && !complete; ++i)
            if (newest(i) == null)
                list.add(i);
        return list;
    }

    /** The latest text received for a part, or null. */
    RadiogramParts.Part newest(int index) {
        for (int i = parts.size() - 1; i >= 0; --i) {
            RadiogramParts.Part p = RadiogramParts.parse(parts.get(i));
            if (p != null && p.index == index)
                return p;
        }
        return null;
    }

    int goneCount() {
        int n = 0;
        for (boolean b : gone)
            if (b)
                ++n;
        return n;
    }

    /** The radiogram, or null while incomplete. */
    Radiogram radiogram() {
        if (radiogram == null && complete)
            radiogram = RadiogramParts.read(parts);
        return radiogram;
    }

    /** Priority letter, also from an incomplete radiogram; 0 while part 1 is missing. */
    char priority() {
        if (complete)
            return radiogram().priority;
        RadiogramParts.Part p = newest(1);
        return p == null ? 0 : p.text.charAt(0);
    }

    /** Addressee, also from an incomplete radiogram; null while it has not arrived whole. */
    String addressee() {
        if (complete)
            return radiogram().addressee;
        RadiogramParts.Part p = newest(1);
        String[] lines = p == null ? new String[0] : p.text.split("\n", 3);
        return lines.length == 3 && lines[1].startsWith("A:") ? lines[1].substring(2).trim() : null;
    }

    /**
     * The first line of the message, with "…" if more follows, also from an incomplete radiogram; null while
     * it has not arrived.
     */
    String messageStart() {
        if (complete) {
            String m = radiogram().message.trim();
            int nl = m.indexOf('\n');
            return nl < 0 ? m : m.substring(0, nl).trim() + " …";
        }
        RadiogramParts.Part p = newest(1);
        String[] lines = p == null ? new String[0] : p.text.split("\n", 4);
        return lines.length < 3 || !lines[1].startsWith("A:") ? null : lines[2].trim() + " …";
    }

    /** What an acknowledgment of the whole radiogram is computed from: both ends know it, encrypted or not. */
    String ackSource() {
        StringBuilder sb = new StringBuilder("RG");
        for (String p : parts)
            sb.append('\n').append(p);
        return sb.toString();
    }

    String toBody() {
        try {
            StringBuilder g = new StringBuilder();
            for (boolean b : gone)
                g.append(b ? '1' : '0');
            return MARKER + new JSONObject().put("sent", sent).put("enc", encrypted).put("from", station)
                    .put("no", number).put("total", total).put("done", complete).put("gone", g.toString())
                    .put("parts", new JSONArray(parts));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The radiogram in a list entry (title line, then body), or null. */
    static RadiogramItem fromEntry(String entry) {
        int nl = entry == null ? -1 : entry.indexOf('\n');
        if (nl < 0 || !entry.startsWith(MARKER, nl + 1))
            return null;
        int end = entry.indexOf('\n', nl + 1);
        try {
            JSONObject o = new JSONObject(entry.substring(nl + 1 + MARKER.length(), end < 0 ? entry.length() : end));
            RadiogramItem it = new RadiogramItem();
            it.sent = o.getBoolean("sent");
            it.encrypted = o.getBoolean("enc");
            it.station = o.getString("from");
            it.number = o.getString("no");
            it.total = o.getInt("total");
            it.complete = o.getBoolean("done");
            JSONArray a = o.getJSONArray("parts");
            for (int i = 0; i < a.length(); ++i)
                it.parts.add(a.getString(i));
            String g = o.getString("gone");
            it.gone = new boolean[g.length()];
            for (int i = 0; i < g.length(); ++i)
                it.gone[i] = g.charAt(i) == '1';
            // A message made to look like an entry must not crash the list
            boolean valid = it.total >= 1 && it.total <= RadiogramParts.MAX_PARTS && it.gone.length == (it.sent ? it.total : 0)
                    && (it.complete ? it.parts.size() == it.total && it.radiogram() != null : !it.sent);
            return valid ? it : null;
        } catch (JSONException e) {
            return null;
        }
    }

    /** The lines after the radiogram in a list entry ("✓ Acknowledged by ..."), or "". */
    static String notesIn(String entry) {
        int nl = entry.indexOf('\n');
        int end = nl < 0 ? -1 : entry.indexOf('\n', nl + 1);
        return end < 0 ? "" : entry.substring(end + 1);
    }
}
