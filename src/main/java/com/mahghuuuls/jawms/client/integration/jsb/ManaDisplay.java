package com.mahghuuuls.jawms.client.integration.jsb;

import com.mahghuuuls.jawms.api.client.ClientManaApi;
import com.mahghuuuls.jawms.api.client.ClientManaSnapshot;
import com.mahghuuuls.justsomebars.api.JustSomeBars;
import com.mahghuuuls.justsomebars.api.v1.Entry;
import com.mahghuuuls.justsomebars.api.v1.Hud;
import com.mahghuuuls.justsomebars.api.v1.Reading;
import com.mahghuuuls.justsomebars.api.v1.Registration;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.EnumSet;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.LongPredicate;

/** One installation per physical client, independent of world and player lifetime. */
public final class ManaDisplay {
    private static final Logger LOG = LogManager.getLogger("jawms.manaDisplay");
    private final boolean debug = Boolean.getBoolean("jawms.debugHud");
    private Supplier<String> ownership;
    private Supplier<LongPredicate> feedback;
    private boolean feedbackFailed;
    private boolean missingHandle;
    private Runnable release;
    private boolean attempted;
    private boolean failed;
    private String previousOwner;
    private String previousReading;

    public void install() {
        if (Loader.isModLoaded("justsomebars")) {
            connect(Loader.instance().getIndexedModList().get("justsomebars").getVersion(),
                    ClientManaApi::getSnapshot);
        }
    }

    void connect(String version, Supplier<ClientManaSnapshot> snapshots) {
        if (attempted) return;
        attempted = true;
        if (!"1.0.0".equals(version)) {
            LOG.warn("Untested Just Some Bars version {}. Checking mana display support.", version);
        }
        try {
            if (Probe.generation() != 1) {
                disable("unsupported API generation");
                return;
            }
            V1.register(this, snapshots);
        } catch (RuntimeException | LinkageError failure) {
            disable(failure);
        }
    }

    /** Bind only on the client thread, while a synchronized local profile is present. */
    public LongPredicate bindShortages() {
        if (failed || feedbackFailed || feedback == null) return null;
        try {
            LongPredicate bound = feedback.get();
            if (bound == null) {
                if (debug && !missingHandle) LOG.info("Mana feedback unavailable for this session");
                missingHandle = true;
                return null;
            }
            missingHandle = false;
            return sequence -> {
                if (failed || feedbackFailed) return false;
                try {
                    return bound.test(sequence);
                } catch (RuntimeException | LinkageError failure) {
                    disableFeedback(failure);
                    return false;
                }
            };
        } catch (RuntimeException | LinkageError failure) {
            disableFeedback(failure);
            return null;
        }
    }

    private void disableFeedback(Throwable failure) {
        feedbackFailed = true;
        LOG.warn("JSB mana feedback disabled: {}", failure.toString());
    }

    public boolean useNative() {
        String owner = "ORIGINAL";
        if (ownership != null) {
            try {
                owner = ownership.get();
            } catch (RuntimeException | LinkageError failure) {
                // JSB may already have captured this pass. Never draw a second bar over it.
                disable(failure);
                return false;
            }
        }
        if (debug && !owner.equals(previousOwner)) {
            LOG.info("Mana display control {}", owner);
            previousOwner = owner;
        }
        return "ORIGINAL".equals(owner);
    }

    private void disable(Object reason) {
        ownership = null;
        if (!failed) {
            failed = true;
            LOG.warn("JSB mana display disabled. Returning to native settings. Reason: {}", reason.toString());
        }
    }

    @SubscribeEvent
    public void afterFrame(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) retireFailedRegistration();
    }

    void retireFailedRegistration() {
        if (!failed || release == null) return;
        Runnable retire = release;
        release = null;
        try {
            retire.run();
        } catch (RuntimeException | LinkageError ignored) {
            // Already warned. Even if removal fails the reader stays pending.
        }
    }

    private static final class Probe {
        static int generation() {
            return JustSomeBars.generation();
        }
    }

    // Keep all references to the optional extension out of the display-only v1 class.
    private static final class Signals {
        static LongPredicate bind(Registration registration) {
            com.mahghuuuls.justsomebars.api.v1.Feedback handle = registration.feedback();
            return handle == com.mahghuuuls.justsomebars.api.v1.Feedback.NONE ? null : handle::confirmedShortage;
        }
    }

    private static final class V1 {
        private static final String ICON = "jawms:textures/gui/mana.png";

        static void register(ManaDisplay display, Supplier<ClientManaSnapshot> snapshots) {
            Registration handle = Hud.register(1, "jawms", entry(), () -> read(display, snapshots));
            Registration.Result result = handle.result();
            if (result != Registration.Result.ACCEPTED) {
                display.disable("registration " + result);
                return;
            }
            display.release = handle::release;
            display.feedback = () -> Signals.bind(handle);
            if (!display.failed) display.ownership = () -> {
                Registration.Display choice = Objects.requireNonNull(handle.display());
                if (choice != Registration.Display.ORIGINAL && choice != Registration.Display.BARS
                        && choice != Registration.Display.HIDDEN) {
                    throw new IllegalStateException("Unknown JSB ownership " + choice);
                }
                return choice.name();
            };
        }

        private static Reading read(ManaDisplay display, Supplier<ClientManaSnapshot> snapshots) {
            if (display.failed) return Reading.PENDING;
            try {
                ClientManaSnapshot snapshot = snapshots.get();
                Reading reading = snapshot.isAvailable()
                        ? Reading.resource(snapshot.getCurrentMana(), snapshot.getMaximumMana())
                        : Reading.PENDING;
                if (display.debug && !reading.state.name().equals(display.previousReading)) {
                    display.previousReading = reading.state.name();
                    LOG.info("Mana reading {}", display.previousReading);
                }
                return reading;
            } catch (RuntimeException | LinkageError failure) {
                display.disable(failure);
                return Reading.PENDING;
            }
        }

        private static Entry entry() {
            EnumSet<Entry.Mode> modes = EnumSet.allOf(Entry.Mode.class);
            try {
                return new Entry("jawms:mana", "Mana", ICON, modes, Entry.Mode.INSIDE,
                        Entry.Side.RIGHT, 20, 0x2F7BFF, 10, true);
            } catch (NoSuchMethodError legacy) {
                return new Entry("jawms:mana", "Mana", ICON, modes, Entry.Mode.INSIDE,
                        Entry.Side.RIGHT, 20, 0x2F7BFF, 10);
            }
        }
    }
}
