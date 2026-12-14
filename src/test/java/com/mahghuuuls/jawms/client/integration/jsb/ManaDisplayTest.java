package com.mahghuuuls.jawms.client.integration.jsb;

import com.mahghuuuls.jawms.api.client.ClientManaSnapshot;
import com.mahghuuuls.justsomebars.api.v1.Entry;
import com.mahghuuuls.justsomebars.api.v1.Hud;
import com.mahghuuuls.justsomebars.api.v1.Reading;
import com.mahghuuuls.justsomebars.api.v1.Registration;
import org.junit.jupiter.api.Test;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

public class ManaDisplayTest {
    @Test void current() throws Exception {
        isolated(Hud.class.getProtectionDomain().getCodeSource().getLocation(), "check");
        isolated(Hud.class.getProtectionDomain().getCodeSource().getLocation(), "failure");
    }

    @Test void absentOrMissingProbe() throws Exception {
        isolated(null, "absent");
    }

    @Test void warningsAreOnceAndIdleFramesAreQuiet() throws Exception {
        isolated(Hud.class.getProtectionDomain().getCodeSource().getLocation(), "logging");
    }

    public static void logging() {
        Fake hud = new Fake();
        hud.start();
        Logger log = (Logger) LogManager.getLogger("jawms.manaDisplay");
        java.util.List<String> messages = new java.util.ArrayList<>();
        AbstractAppender sink = new AbstractAppender("display-test", null, null, true) {
            @Override public void append(LogEvent event) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        };
        String previous = System.getProperty("jawms.debugHud");
        sink.start();
        log.addAppender(sink);
        try {
            for (boolean debug : new boolean[]{false, true}) {
                messages.clear();
                System.setProperty("jawms.debugHud", Boolean.toString(debug));
                ManaDisplay display = new ManaDisplay();
                hud.throwDisplay = false;
                hud.choice = Registration.Display.BARS;
                for (int frame = 0; frame < 4; frame++) {
                    display.connect("future", () -> hud.snapshot);
                    hud.reader.get();
                    display.useNative();
                }
                hud.throwDisplay = true;
                display.useNative();
                display.useNative();
                assertEquals(1, messages.stream().filter(m -> m.startsWith("Untested")).count());
                assertEquals(1, messages.stream().filter(m -> m.contains("display disabled")).count());
                assertEquals(debug ? 2 : 0, messages.stream().filter(m -> m.startsWith("Mana display control")).count());
                assertEquals(debug ? 1 : 0, messages.stream().filter(m -> m.startsWith("Mana reading")).count());
            }
        } finally {
            log.removeAppender(sink);
            sink.stop();
            if (previous == null) System.clearProperty("jawms.debugHud");
            else System.setProperty("jawms.debugHud", previous);
        }
    }

    @Test @EnabledIfSystemProperty(named = "jawms.legacyJsb", matches = ".+")
    void olderDisplayOnly() throws Exception {
        isolated(new File(System.getProperty("jawms.legacyJsb")).toURI().toURL(), "check");
    }

    private void isolated(URL api, String method) throws Exception {
        URL test = getClass().getProtectionDomain().getCodeSource().getLocation();
        URL main = ManaDisplay.class.getProtectionDomain().getCodeSource().getLocation();
        URL[] urls = api == null ? new URL[]{test, main} : new URL[]{test, main, api};
        try (URLClassLoader loader = new URLClassLoader(urls, getClass().getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.startsWith("com.mahghuuuls.justsomebars.")
                        && !name.startsWith("com.mahghuuuls.jawms.client.integration.jsb.")) {
                    return super.loadClass(name, resolve);
                }
                Class<?> type = findLoadedClass(name);
                if (type == null) type = findClass(name);
                if (resolve) resolveClass(type);
                return type;
            }
        }) {
            loader.loadClass(getClass().getName()).getMethod(method).invoke(null);
        }
    }

    public static void absent() {
        ManaDisplay display = new ManaDisplay();
        assertNull(display.bindShortages());
        display.getClass().getMethods();
        assertTrue(display.useNative());
        display.connect("unknown", ClientManaSnapshot::unavailable);
        assertTrue(display.useNative());
    }

    public static void failure() {
        SignalHud hud = new SignalHud();
        hud.start();
        hud.choice = Registration.Display.BARS;
        ManaDisplay display = new ManaDisplay();
        display.connect("1.0.0", () -> hud.snapshot);
        java.util.function.LongPredicate bound = display.bindShortages();
        assertNotNull(bound);
        assertTrue(bound.test(1));
        assertFalse(bound.test(2));
        assertFalse(bound.test(3));
        assertEquals(2, hud.signals);
        assertNull(display.bindShortages());
        assertFalse(display.useNative());
    }

    public static void check() {
        Fake hud = new Fake();
        hud.start();
        ManaDisplay display = new ManaDisplay();
        display.connect("future", () -> hud.snapshot);
        display.connect("future", () -> null);
        assertEquals(1, hud.calls);
        assertNull(display.bindShortages());
        assertEquals("jawms:mana", hud.entry.id);
        assertEquals("Mana", hud.entry.label);
        assertEquals("jawms:textures/gui/mana.png", hud.entry.icon);
        assertSame(Reading.PENDING, hud.reader.get());
        for (int current : new int[]{0, 30, 60}) {
            hud.snapshot = ClientManaSnapshot.available(current, 60, 2.4);
            Reading reading = hud.reader.get();
            assertNotSame(Reading.PENDING, reading);
            assertEquals((double) current, reading.value);
            assertEquals(60.0, reading.high);
        }
        hud.snapshot = ClientManaSnapshot.unavailable();
        assertSame(Reading.PENDING, hud.reader.get());
        for (Registration.Display choice : Registration.Display.values()) {
            hud.choice = choice;
            assertEquals(choice == Registration.Display.ORIGINAL, display.useNative());
        }
        hud.throwDisplay = true;
        assertFalse(display.useNative());
        assertEquals(0, hud.releases);
        assertTrue(display.useNative());
        assertSame(Reading.PENDING, hud.reader.get());
        display.retireFailedRegistration();
        display.retireFailedRegistration();
        assertEquals(1, hud.releases);

        hud.throwDisplay = false;
        hud.choice = Registration.Display.BARS;
        ManaDisplay broken = new ManaDisplay();
        broken.connect("1.0.0", () -> { throw new LinkageError(); });
        assertSame(Reading.PENDING, hud.reader.get());
        assertTrue(broken.useNative());
        hud.reject = true;
        ManaDisplay declined = new ManaDisplay();
        declined.connect("1.0.0", ClientManaSnapshot::unavailable);
        assertTrue(declined.useNative());
    }

    static final class SignalHud extends Fake implements com.mahghuuuls.justsomebars.api.v1.Feedback {
        int signals;
        @Override public com.mahghuuuls.justsomebars.api.v1.Feedback feedback() { return this; }
        @Override public boolean confirmedShortage(long sequence) {
            signals++;
            if (sequence == 2) throw new LinkageError();
            return true;
        }
        @Override public boolean request(Effect effect) { throw new AssertionError(); }
    }

    static class Fake extends Hud implements Registration {
        int calls, releases;
        boolean reject, throwDisplay;
        Entry entry;
        Supplier<Reading> reader;
        Display choice = Display.ORIGINAL;
        ClientManaSnapshot snapshot = ClientManaSnapshot.unavailable();

        void start() { install(); }
        @Override protected Double attributeValue(String name) { throw new AssertionError(); }
        @Override protected Registration accept(String owner, Entry entry, Supplier<Reading> reader) {
            assertEquals("jawms", owner);
            calls++;
            this.entry = entry;
            this.reader = reader;
            return this;
        }
        @Override public Result result() { return reject ? Result.INVALID : Result.ACCEPTED; }
        @Override public Display display() {
            if (throwDisplay) throw new IllegalStateException();
            return choice;
        }
        @Override public void release() { releases++; }
    }
}
