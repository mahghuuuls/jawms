package com.mahghuuuls.jawms.internal.integration.wizardry;

import com.mahghuuuls.jawms.JustAnotherWizardryManaSystemMod;
import electroblob.wizardry.event.ArtefactCheckEvent;
import electroblob.wizardry.item.ItemArtefact;
import electroblob.wizardry.spell.Spell;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.fml.common.Loader;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Check the required public signatures once, before any player or rule snapshot. */
public final class WizardryCompatibility {
    private WizardryCompatibility() {}

    public static void verify() {
        String version = Loader.instance().getIndexedModList().get("ebwizardry").getVersion();
        if (!"4.3.20".equals(version)) {
            JustAnotherWizardryManaSystemMod.LOGGER.warn(
                    "Untested Wizardry version {}. Checking required JAWMS integrations.", version);
        }
        verifyInstalledContracts(version);
    }

    static void verifyInstalledContracts(String version) {
        try {
            verifyContracts(version, Spell.class, ItemArtefact.class, ArtefactCheckEvent.class);
        } catch (LinkageError failure) {
            throw incompatible(version, "original spell costs or Ring of Condensing (missing Wizardry class)", failure);
        }
    }

    static void verifyContracts(String version, Class<?> spell, Class<?> artefact, Class<?> event) {
        try {
            requireMethod(spell, "getBaseCost", int.class, false);
        } catch (NoSuchMethodException | LinkageError failure) {
            throw incompatible(version, "original spell costs (Spell.getBaseCost)", failure);
        }
        try {
            requireMethod(artefact, "getActiveArtefacts", List.class, true,
                    EntityPlayer.class, ItemArtefact.Type[].class);
            event.getConstructor(EntityPlayer.class, List.class);
            requireMethod(event, "getArtefacts", List.class, false);
        } catch (NoSuchMethodException | LinkageError failure) {
            throw incompatible(version, "Ring of Condensing (active artefacts and ArtefactCheckEvent)", failure);
        }
    }

    private static void requireMethod(Class<?> owner, String name, Class<?> result, boolean isStatic,
                                      Class<?>... arguments) throws NoSuchMethodException {
        Method method = owner.getMethod(name, arguments);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()) != isStatic) {
            throw new NoSuchMethodException(owner.getName() + "." + name + " has an incompatible signature");
        }
    }

    private static IllegalStateException incompatible(String version, String feature, Throwable cause) {
        return new IllegalStateException("JAWMS cannot use Wizardry " + version + " for " + feature
                + ". Install Wizardry 4.3.20 or a compatible newer release.", cause);
    }
}
