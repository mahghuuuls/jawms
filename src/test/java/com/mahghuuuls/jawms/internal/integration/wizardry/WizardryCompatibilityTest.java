package com.mahghuuuls.jawms.internal.integration.wizardry;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WizardryCompatibilityTest {
    public static class Original {
        public int getCost() { return 20; }
    }

    public static class Multiplied {
        public double manaConsumptionMultiplier;
        public int getCost() { return (int) (getBaseCost() * manaConsumptionMultiplier); }
        public int getBaseCost() { return 20; }
    }

    public static class Invalid {
        public static int getBaseCost() { return 20; }
    }

    @Test
    void readsOriginalValuesEvenWhenScalingLosesInformation() throws Exception {
        assertEquals(20, WizardryCompatibility.costReader(Original.class, Object.class).invoke(new Original()));
        Multiplied spell = new Multiplied();
        java.lang.reflect.Method reader = WizardryCompatibility.costReader(Multiplied.class, Multiplied.class);
        for (double factor : new double[]{0, 0.5, 1, 2}) {
            spell.manaConsumptionMultiplier = factor;
            assertEquals((int) (20 * factor), spell.getCost());
            assertEquals(20, reader.invoke(spell));
        }
    }

    @Test
    void rejectsScaledOnlyMissingAndStaticCostAccessors() {
        assertThrows(IllegalStateException.class,
                () -> WizardryCompatibility.costReader(Object.class, Object.class));
        for (Class<?> invalid : new Class<?>[]{Original.class, Object.class, Invalid.class}) {
            assertThrows(IllegalStateException.class,
                    () -> WizardryCompatibility.costReader(invalid, Multiplied.class));
        }
    }

    static class Legacy {
        public Legacy(Object player, String ring) {}
    }
    static class Tracked {
        public Tracked(Object player, List<?> entries) {}
    }
    static class Ambiguous {
        public Ambiguous(Object player, String ring) {}
        public Ambiguous(Object player, List<?> entries) {}
    }

    @Test
    void dispatchesOnlyRecognizedEventContracts() {
        assertFalse(tracked(Legacy.class));
        assertTrue(tracked(Tracked.class));
        for (Class<?> invalid : new Class<?>[]{Object.class, Ambiguous.class}) {
            IllegalStateException failure = assertThrows(IllegalStateException.class, () -> tracked(invalid));
            assertTrue(failure.getMessage().contains("ArtefactCheckEvent"));
        }
    }

    private static boolean tracked(Class<?> type) {
        return WizardryCompatibility.usesTrackedEvents(type, Object.class, String.class);
    }
}
