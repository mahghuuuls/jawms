package com.mahghuuuls.jawms.internal.integration.wizardry;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WizardryCompatibilityTest {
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
