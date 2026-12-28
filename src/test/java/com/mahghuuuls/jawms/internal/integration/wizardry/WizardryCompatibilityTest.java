package com.mahghuuuls.jawms.internal.integration.wizardry;

import electroblob.wizardry.event.ArtefactCheckEvent;
import electroblob.wizardry.item.ItemArtefact;
import electroblob.wizardry.spell.Spell;
import net.minecraft.entity.player.EntityPlayer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WizardryCompatibilityTest {
    static class ScaledOnly {
        public int getCost() { return 20; }
    }

    static class StaticCost {
        public static int getBaseCost() { return 20; }
    }

    static class WrongCost {
        public float getBaseCost() { return 20; }
    }

    static class InstanceQuery {
        public List<?> getActiveArtefacts(EntityPlayer player, ItemArtefact.Type... types) { return null; }
    }

    static class SingularEvent {
        public SingularEvent(EntityPlayer player, ItemArtefact artefact) {}
    }

    static class MissingList {
        public MissingList(EntityPlayer player, List<?> entries) {}
    }

    static class ExtendedEvent extends MissingList {
        public ExtendedEvent(EntityPlayer player, ItemArtefact artefact) { super(player, null); }
        public ExtendedEvent(EntityPlayer player, List<?> entries) { super(player, entries); }
        public List<?> getArtefacts() { return null; }
    }

    @Test
    void acceptsCurrentSignaturesAndCompatibleExtensions() {
        WizardryCompatibility.verifyContracts("4.3.20", Spell.class, ItemArtefact.class, ArtefactCheckEvent.class);
        WizardryCompatibility.verifyContracts("future", Spell.class, ItemArtefact.class, ExtendedEvent.class);
    }

    @Test
    void rejectsScaledOnlyStaticAndWrongCostTypes() {
        for (Class<?> invalid : new Class<?>[]{ScaledOnly.class, StaticCost.class, WrongCost.class}) {
            rejects(invalid, ItemArtefact.class, ArtefactCheckEvent.class, "getBaseCost");
        }
    }

    @Test
    void requiresStaticSelectionAndEditableListContract() {
        rejects(Spell.class, InstanceQuery.class, ArtefactCheckEvent.class, "Condensing");
        rejects(Spell.class, ItemArtefact.class, SingularEvent.class, "ArtefactCheckEvent");
        rejects(Spell.class, ItemArtefact.class, MissingList.class, "ArtefactCheckEvent");
    }

    @Test
    void missingEventClassReportsTheWizardryVersionAndAffectedFeature() throws Exception {
        Class<?> verifier = WizardryCompatibility.class;
        URL classes = verifier.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader isolated = new URLClassLoader(new URL[]{classes}, verifier.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.equals(ArtefactCheckEvent.class.getName())) {
                    throw new ClassNotFoundException(name);
                }
                if (name.equals(verifier.getName())) {
                    return findClass(name);
                }
                return super.loadClass(name, resolve);
            }
        }) {
            Method check = isolated.loadClass(verifier.getName()).getDeclaredMethod(
                    "verifyInstalledContracts", String.class);
            check.setAccessible(true);
            InvocationTargetException invocation = assertThrows(InvocationTargetException.class,
                    () -> check.invoke(null, "future"));
            Throwable failure = invocation.getCause();
            assertTrue(failure instanceof IllegalStateException);
            assertTrue(failure.getCause() instanceof NoClassDefFoundError);
            assertTrue(failure.getMessage().contains("Wizardry future"));
            assertTrue(failure.getMessage().contains("Condensing"));
        }
    }

    private static void rejects(Class<?> spell, Class<?> artefact, Class<?> event, String feature) {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> WizardryCompatibility.verifyContracts("future", spell, artefact, event));
        assertTrue(failure.getMessage().contains("Wizardry future"));
        assertTrue(failure.getMessage().contains(feature));
    }
}
