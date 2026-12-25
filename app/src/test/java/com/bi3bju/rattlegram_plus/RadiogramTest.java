package com.bi3bju.rattlegram_plus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.Test;

public class RadiogramTest {
    private static Radiogram example() {
        Radiogram r = new Radiogram();
        r.number = "12";
        r.priority = Radiogram.PRIORITY;
        r.station = "OA2CBZ";
        r.place = "CAJAMARCA";
        r.time = "2407311825";
        r.addressee = "OA4O - RENER";
        r.message = "Las instalaciones han quedado resquebrajadas. Los rescatistas están interviniendo. "
                + "Se necesita frazadas y agua potable";
        r.sender = "OA3CAA";
        r.receivedFrom = "OA3CAA";
        r.receivedTime = "2407311840";
        r.sentTo = "OA4O";
        r.sentTime = "2407311850";
        return r;
    }

    private static String fields(Radiogram r) {
        return String.join("|", r.number, "" + r.priority, r.station, r.place, r.time, r.addressee, r.message,
                r.sender, r.receivedFrom, r.receivedTime, r.sentTo, r.sentTime);
    }

    /** Sends and receives, checking what must hold for every part; returns the parts. */
    private static List<String> roundTrip(Radiogram r, int limit) {
        r.normalize();
        List<String> parts = RadiogramParts.split(r, limit);
        assertNotNull(parts);
        for (String p : parts) {
            byte[] b = p.getBytes(StandardCharsets.UTF_8);
            assertTrue(p, b.length <= limit);
            assertEquals("characters stay whole", p, new String(b, StandardCharsets.UTF_8));
            assertEquals("nothing for the receiver to trim", p, p.trim());
        }
        List<String> shuffled = new ArrayList<>(parts);
        shuffled.addAll(parts);
        Collections.shuffle(shuffled, new Random(parts.size()));
        List<String> joined = RadiogramParts.match(shuffled, parts.size());
        assertEquals(parts, joined);
        assertEquals(fields(r), fields(RadiogramParts.read(joined)));
        return parts;
    }

    @Test
    public void theAgreedExample() {
        List<String> parts = roundTrip(example(), RadiogramParts.PLAIN_BYTES);
        assertEquals(2, parts.size());
        assertEquals("RG12 1/2 P OA2CBZ CAJAMARCA 2407311825\nA: OA4O - RENER\n"
                + "Las instalaciones han quedado resquebrajadas. Los rescatistas están interviniendo.", parts.get(0));
        // The only change to the example: the check line at the very end
        String second = "RG12 2/2\nSe necesita frazadas y agua potable\nDE: OA3CAA\nREC: OA3CAA 2407311840\nENV: OA4O 2407311850\n#";
        assertTrue(parts.get(1), parts.get(1).startsWith(second));
        assertEquals(138, RadiogramParts.utf8(parts.get(0)));
        assertEquals(99 + 6, RadiogramParts.utf8(parts.get(1)));
        assertEquals(15, example().wordCount());
    }

    @Test
    public void welfareTravelsAsW() {
        Radiogram r = example();
        r.priority = Radiogram.WELFARE;
        List<String> parts = roundTrip(r, RadiogramParts.PLAIN_BYTES);
        assertEquals(2, parts.size());
        assertTrue(parts.get(0), parts.get(0).startsWith("RG12 1/2 W OA2CBZ CAJAMARCA 2407311825\nA: "));
        // The same length as with any other priority
        assertEquals(138, RadiogramParts.utf8(parts.get(0)));

        // Received: known from the first part on, and still there after the list entry is stored and read
        RadiogramItem item = RadiogramItem.incoming("OA3CAA", RadiogramParts.parse(parts.get(0)), false);
        item.add(parts.get(0));
        assertEquals(Radiogram.WELFARE, item.priority());
        item.add(parts.get(1));
        assertTrue(item.complete);
        RadiogramItem stored = RadiogramItem.fromEntry("time - OA3CAA - Received:\n" + item.toBody());
        assertEquals(Radiogram.WELFARE, stored.priority());
        assertEquals(fields(r), fields(stored.radiogram()));

        // Another priority gives another check, so parts of the two are never joined
        List<String> priority = RadiogramParts.split(example(), RadiogramParts.PLAIN_BYTES);
        assertNotEquals(priority.get(1), parts.get(1));
        assertNull(RadiogramParts.match(java.util.Arrays.asList(parts.get(0), priority.get(1)), 2));
    }

    @Test
    public void everyPriorityComesBack() {
        for (char p : new char[]{Radiogram.EMERGENCY, Radiogram.PRIORITY, Radiogram.WELFARE, Radiogram.ROUTINE})
            for (int limit : new int[]{RadiogramParts.PLAIN_BYTES, RadiogramParts.ENCRYPTED_BYTES}) {
                Radiogram r = example();
                r.priority = p;
                roundTrip(r, limit);
            }
        assertNull("an unknown priority is an ordinary message", RadiogramParts.parse("RG12 1/2 X OA2CBZ - -\nA: a"));
    }

    @Test
    public void shortOneIsASinglePart() {
        Radiogram r = new Radiogram();
        r.number = "7A";
        r.station = "OA4O";
        r.message = "Todo bien";
        List<String> parts = roundTrip(r, RadiogramParts.PLAIN_BYTES);
        assertEquals(1, parts.size());
        assertTrue(parts.get(0).startsWith("RG7A 1/1 R OA4O -\nA:\nTodo bien\nDE:\n#"));
    }

    @Test
    public void fieldsThatLookLikeLabelsOrTimes() {
        Radiogram r = example();
        r.number = "12 B/1";
        r.station = "OA4/OA2CBZ movil";
        r.place = "Villa María del Triunfo 2407311825 -";
        r.addressee = "A: DE: RENER";
        r.message = "A: uno\nDE: dos\nREC: tres 2401010101\nENV: cuatro -\n#ABCD\nRG12 2/2\n\nDE:";
        r.sender = "";
        r.receivedFrom = "REC: 2407311840";
        r.receivedTime = "";
        r.sentTo = "";
        for (int limit = 60; limit <= 170; ++limit)
            roundTrip(r, limit);
        r.receivedFrom = r.sentTime = "";
        roundTrip(r, 170);
        r.place = "";
        r.time = "";
        roundTrip(r, 170);
    }

    @Test
    public void accentsAndLongWordsAtEverySize() {
        Radiogram r = example();
        r.message = "Ñandú señaló: ¿qué? ¡Sí! " + new String(new char[80]).replace("\0", "ñ") + " fin 🚑🚒 é\n\nOtra línea.";
        for (int limit = 60; limit <= 170; ++limit)
            roundTrip(r, limit);
    }

    @Test
    public void randomRadiograms() {
        Random rnd = new Random(42);
        String[] bits = {"a", "ñ", "é", " ", " ", " ", "\n", "\n\n", ".", ". ", "DE:", "ENV: ", "#0000", "palabra", "🚑", "_", "+", "-", "RG1 1/2", "  "};
        for (int n = 0; n < 3000; ++n) {
            Radiogram r = new Radiogram();
            String[] f = new String[8];
            for (int i = 0; i < f.length; ++i) {
                StringBuilder sb = new StringBuilder();
                for (int k = rnd.nextInt(i == 0 ? 200 : 8); k > 0; --k)
                    sb.append(bits[rnd.nextInt(bits.length)]);
                f[i] = sb.toString();
            }
            r.message = f[0];
            r.station = "S" + f[1];
            r.place = f[2];
            r.addressee = f[3];
            r.sender = f[4];
            r.receivedFrom = f[5];
            r.sentTo = f[6];
            r.number = "" + n;
            r.time = rnd.nextBoolean() ? "" : "2407311825";
            r.sentTime = rnd.nextBoolean() ? "" : "2407311825";
            r.priority = "EPWR".charAt(rnd.nextInt(4));
            roundTrip(r, 74 + rnd.nextInt(97));
        }
    }

    @Test
    public void cutsBetweenWords() {
        Radiogram r = example();
        r.message = new String(new char[60]).replace("\0", "palabra ");
        for (String p : roundTrip(r, RadiogramParts.ENCRYPTED_BYTES))
            assertFalse(p, p.contains(" +\n"));
    }

    @Test
    public void encryptedPartsFitInAMessage() {
        // nonce + text + tag, in Base64
        assertTrue((12 + RadiogramParts.ENCRYPTED_BYTES + 16 + 2) / 3 * 4 <= 170);
        assertTrue((12 + RadiogramParts.ENCRYPTED_BYTES + 1 + 16 + 2) / 3 * 4 > 170);
        // The least room there is: longest hidden call sign, replay protection, longest number
        Radiogram r = example();
        r.number = "ÑÑÑÑÑÑÑÑÑÑÑÑ";
        roundTrip(r, RadiogramParts.ENCRYPTED_BYTES - HiddenCall.overhead("OA2CBZ123") - ReplayGuard.OVERHEAD);
    }

    @Test
    public void tooLongIsRefused() {
        Radiogram r = example();
        r.message = new String(new char[20000]).replace("\0", "a");
        assertNull(RadiogramParts.split(r, 170));
    }

    @Test
    public void ordinaryMessagesAreNotRadiograms() {
        for (String s : new String[]{"", "RG", "RG58 cable", "RG12 1/2", "RG12 2/2", "RG12 3/2\nx", "RG12 0/2\nx",
                "RG12 1/2\nx", "S 3 dismounted", "hola RG12 1/2 P x", "RG 12 1/2 P OA"})
            assertNull(s, RadiogramParts.parse(s));
        assertNull(RadiogramParts.parse(null));
    }

    private static RadiogramItem receive(RadiogramItem it, String station, String raw) {
        RadiogramParts.Part p = RadiogramParts.parse(raw);
        if (it == null)
            it = RadiogramItem.incoming(station, p, false);
        assertTrue(it.waitsFor(station, p, false));
        it.add(raw);
        return it;
    }

    @Test
    public void missingPartAndLateArrivalAfterARestart() {
        List<String> parts = roundTrip(example(), RadiogramParts.PLAIN_BYTES);
        RadiogramItem it = receive(null, "OA2CBZ", parts.get(0));
        assertFalse(it.complete);
        assertEquals(Arrays.asList(2), it.missing());
        assertEquals('P', it.priority());
        assertEquals("OA4O - RENER", it.addressee());
        // Stored in the list and read back
        it = RadiogramItem.fromEntry("2026-12-24 10:00:00 - OA2CBZ - Received:\n" + it.toBody());
        receive(it, "OA2CBZ", parts.get(1));
        assertTrue(it.complete);
        assertEquals(fields(example()), fields(it.radiogram()));
        assertTrue(it.alreadyHas("OA2CBZ", RadiogramParts.parse(parts.get(1)), false, parts.get(1)));
        assertFalse(it.alreadyHas("OA4O", RadiogramParts.parse(parts.get(1)), false, parts.get(1)));
    }

    @Test
    public void lastPartFirst() {
        List<String> parts = roundTrip(example(), RadiogramParts.PLAIN_BYTES);
        RadiogramItem it = receive(null, "OA2CBZ", parts.get(1));
        assertEquals(Arrays.asList(1), it.missing());
        assertEquals(0, it.priority());
        assertNull(it.addressee());
        assertTrue(receive(it, "OA2CBZ", parts.get(0)).complete);
    }

    @Test
    public void partsOfTwoVersionsAreNeverMixed() {
        List<String> old = roundTrip(example(), RadiogramParts.PLAIN_BYTES);
        Radiogram corrected = example();
        corrected.message = corrected.message.replace("frazadas", "medicinas");
        List<String> fresh = roundTrip(corrected, RadiogramParts.PLAIN_BYTES);
        corrected.priority = Radiogram.EMERGENCY;
        fresh = roundTrip(corrected, RadiogramParts.PLAIN_BYTES);
        RadiogramItem it = receive(null, "ANONYMOUS", old.get(0));
        receive(it, "ANONYMOUS", fresh.get(1));
        assertFalse(it.complete);
        assertTrue("all there, but they do not match", it.missing().isEmpty());
        receive(it, "ANONYMOUS", fresh.get(0));
        assertTrue(it.complete);
        assertEquals(fields(corrected), fields(it.radiogram()));
    }

    @Test
    public void listEntryKeepsStateAndNotes() {
        Radiogram r = example();
        RadiogramItem it = RadiogramItem.outgoing("OA2CBZ", r, roundTrip(r, 170), true);
        it.gone[1] = true;
        String entry = "t - OA2CBZ - Transmitted:\n" + it.toBody() + "\n✓ uno\n✓ dos";
        assertEquals(3, entry.split("\n").length - 1);
        RadiogramItem back = RadiogramItem.fromEntry(entry);
        assertTrue(back.sent && back.encrypted && back.complete);
        assertEquals(1, back.goneCount());
        assertEquals("✓ uno\n✓ dos", RadiogramItem.notesIn(entry));
        assertEquals(it.ackSource(), back.ackSource());
        assertNull(RadiogramItem.fromEntry("t:\nhola"));
        assertNull(RadiogramItem.fromEntry("t:\n" + RadiogramItem.MARKER + "{}"));
        assertNull(RadiogramItem.fromEntry(null));
    }

    @Test
    public void timesAndWords() {
        String[] months = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(" ");
        assertEquals("01Dec26", Radiogram.dateText("2612010000", months));
        assertEquals("31Jul24", Radiogram.dateText("2407311825", months));
        assertEquals("18:25", Radiogram.hourText("2407311825"));
        assertEquals("", Radiogram.dateText("", months));
        assertEquals("249931", Radiogram.dateText("2499311825", months));
        assertEquals("2407311825", Radiogram.timeOf(Radiogram.calendarOf("2407311825")));
        Radiogram r = new Radiogram();
        assertEquals(0, r.wordCount());
        r.message = "Hay 12 heridos - urgente\n\n¿Ambulancia? ...";
        assertEquals(5, r.wordCount());
        // Accents typed as letter + mark travel in the short form
        assertEquals("está", Radiogram.oneLine(" esta\u0301\t"));
    }

    /** The one line of the message shown in the list, complete or not. */
    @Test
    public void messageStart() {
        Radiogram r = new Radiogram();
        r.number = "7";
        r.station = "OA2CBZ";
        r.message = "Una sola línea";
        assertEquals("Una sola línea", RadiogramItem.outgoing("OA2CBZ", r, RadiogramParts.split(r, 170), false).messageStart());
        r.message = "Primera\nSegunda";
        assertEquals("Primera …", RadiogramItem.outgoing("OA2CBZ", r, RadiogramParts.split(r, 170), false).messageStart());

        StringBuilder text = new StringBuilder("Comienzo");
        for (int i = 0; i < 40; ++i)
            text.append(" palabra").append(i);
        r.message = text.toString();
        java.util.List<String> parts = RadiogramParts.split(r, 170);
        RadiogramItem it = RadiogramItem.incoming("OA2CBZ", RadiogramParts.parse(parts.get(0)), false);
        it.add(parts.get(1));
        assertNull(it.messageStart());
        it.add(parts.get(0));
        String start = it.messageStart();
        assertTrue(start, start.startsWith("Comienzo palabra0") && start.endsWith(" …") && !start.contains("+"));
    }
}
