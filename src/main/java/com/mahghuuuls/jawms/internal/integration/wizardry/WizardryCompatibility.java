package com.mahghuuuls.jawms.internal.integration.wizardry;

import com.mahghuuuls.jawms.JustAnotherWizardryManaSystemMod;
import electroblob.wizardry.Settings;
import electroblob.wizardry.spell.Spell;
import electroblob.wizardry.event.ArtefactCheckEvent;
import electroblob.wizardry.item.ItemArtefact;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.eventhandler.Event;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Resolve Wizardry contracts once, before the first player or rules snapshot. */
public final class WizardryCompatibility {
    private WizardryCompatibility() {}

    private static final class Contracts {
        static final Method ORIGINAL_COST = costReader(Spell.class, Settings.class);
        static final boolean TRACKED = usesTrackedEvents(
                ArtefactCheckEvent.class, EntityPlayer.class, ItemArtefact.class);
    }

    public static void verify() {
        String version = Loader.instance().getIndexedModList().get("ebwizardry").getVersion();
        if (!"4.3.19".equals(version) && !"4.3.20".equals(version)) {
            JustAnotherWizardryManaSystemMod.LOGGER.warn(
                    "Untested Wizardry version {}. Checking required JAWMS integrations.", version);
        }
        if ("4.3.20".equals(version) && !"getBaseCost".equals(Contracts.ORIGINAL_COST.getName())) {
            throw missingCost(null);
        }
        boolean tracked = Contracts.TRACKED;
        JustAnotherWizardryManaSystemMod.LOGGER.debug("Wizardry tracked artefact events: {}", tracked);
    }

    /** Read the current spell data. Only the accessor is cached across rules reloads. */
    public static int originalCost(Spell spell) {
        try {
            return (int) Contracts.ORIGINAL_COST.invoke(spell);
        } catch (IllegalAccessException failure) {
            throw missingCost(failure);
        } catch (InvocationTargetException failure) {
            throw new IllegalStateException("Wizardry failed to read the original spell cost.", failure.getCause());
        }
    }

    static Method costReader(Class<?> spell, Class<?> settings) {
        Method reader;
        try {
            reader = spell.getMethod("getBaseCost");
        } catch (NoSuchMethodException legacy) {
            reader = legacyCostReader(spell, settings);
        }
        if (reader.getReturnType() != int.class || Modifier.isStatic(reader.getModifiers())) {
            throw missingCost(null);
        }
        return reader;
    }

    private static Method legacyCostReader(Class<?> spell, Class<?> settings) {
        // A scaled getter cannot recover the raw cost after rounding or a zero multiplier.
        try {
            settings.getField("manaConsumptionMultiplier");
            throw missingCost(null);
        } catch (NoSuchFieldException unscaled) {
            try {
                return spell.getMethod("getCost");
            } catch (NoSuchMethodException missing) {
                throw missingCost(missing);
            }
        }
    }

    private static IllegalStateException missingCost(Exception cause) {
        return new IllegalStateException("JAWMS cannot read Wizardry original spell costs. "
                + "Use Wizardry 4.3.19 or 4.3.20.", cause);
    }

    static boolean usesTrackedEvents(Class<?> event, Class<?> player, Class<?> artefact) {
        boolean legacy = hasConstructor(event, player, artefact);
        boolean tracked = hasConstructor(event, player, List.class);
        if (legacy == tracked) {
            throw new IllegalStateException("JAWMS cannot determine the Wizardry ArtefactCheckEvent "
                    + "contract for Ring of Condensing. Use Wizardry 4.3.19 or 4.3.20.");
        }
        return tracked;
    }

    private static boolean hasConstructor(Class<?> event, Class<?> player, Class<?> argument) {
        try {
            event.getConstructor(player, argument);
            return true;
        } catch (NoSuchMethodException absent) {
            return false;
        }
    }

    static int activeRings(EntityPlayer player, ItemArtefact ring) {
        // 4.3.20 already posts the editable list event inside getActiveArtefacts.
        if (Contracts.TRACKED) {
            return selectedRings(player, ring);
        }
        return LegacyEvents.activeRings(player, ring);
    }

    private static int selectedRings(EntityPlayer player, ItemArtefact ring) {
        int count = 0;
        for (ItemArtefact selected : ItemArtefact.getActiveArtefacts(player, ItemArtefact.Type.RING)) {
            if (selected == ring) {
                count++;
            }
        }
        return count;
    }

    // Keep the removed constructor out of the class loaded on 4.3.20.
    private static final class LegacyEvents {
        static int activeRings(EntityPlayer player, ItemArtefact ring) {
            ArtefactCheckEvent event = new ArtefactCheckEvent(player, ring);
            if (MinecraftForge.EVENT_BUS.post(event)) {
                return 0;
            }
            int count = selectedRings(player, ring);
            return event.getResult() == Event.Result.ALLOW ? Math.max(1, count) : count;
        }
    }
}
