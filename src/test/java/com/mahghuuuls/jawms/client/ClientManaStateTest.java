package com.mahghuuuls.jawms.client;

import com.mahghuuuls.jawms.api.client.ClientManaSnapshot;
import electroblob.wizardry.constants.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientManaStateTest {

    @Test void lateSubscriptionBindsOnlyMatchingReadyPublication() {
        Object handler = new Object(), world = new Object(), player = new Object();
        withClientSink(() -> ClientManaState.deliver(handler, world, player, () -> {
            ClientManaState.accept(12, 60, 2.4, 7);
            assertFalse(ClientManaState.publish(frame(1, new com.mahghuuuls.jawms.internal.mana.ManaStateMessage(
                    30, 60, 2.4, 6)), handler, handler));
            assertTrue(ClientManaState.publish(frame(1, new com.mahghuuuls.jawms.internal.mana.ManaStateMessage(
                    12, 60, 2.4, 7)), handler, handler));
            assertFalse(ClientManaState.publish(frame(2, managedView(1, 2, false, 0, 0)), handler, handler));
            assertFalse(ClientManaState.snapshot(handler).isAvailable());
            assertTrue(ClientManaState.publish(frame(3, managedView(2, 2, true, 0, 1)), handler, handler));
            assertFalse(ClientManaState.publish(frame(3, managedView(2, 2, true, 0, 1)), handler, handler));
            assertEquals(0, ClientManaState.snapshot(handler).getCurrentMana());
        }));
    }

    private static com.mahghuuuls.jawms.internal.mana.ShortageMessages.Publication frame(long context,
            net.minecraftforge.fml.common.network.simpleimpl.IMessage message) {
        io.netty.buffer.ByteBuf b = io.netty.buffer.Unpooled.buffer();
        try {
            b.writeLong(1).writeLong(context).writeBoolean(message instanceof com.mahghuuuls.jawms.internal.mana.ManaReadinessMessage);
            message.toBytes(b);
            com.mahghuuuls.jawms.internal.mana.ShortageMessages.Publication frame =
                    new com.mahghuuuls.jawms.internal.mana.ShortageMessages.Publication();
            frame.fromBytes(b);
            return frame;
        } finally { b.release(); }
    }

    @Test
    void ordinaryRespawnRetainsRevisionFloorAndAcceptsUnchangedZero() {
        Object handler = new Object(), world = new Object(), player = new Object(), clone = new Object();
        ClientManaState.deliver(handler, world, player, () -> ClientManaState.accept(0, 60, 2.4, 7));
        assertTrue(ClientManaState.snapshot(handler, world, player).isAvailable());
        assertFalse(ClientManaState.snapshot(handler, world, clone).isAvailable());
        assertFalse(ClientManaState.snapshot(handler, new Object(), player).isAvailable());
        ClientManaState.invalidateLifecycle(handler, handler);
        ClientManaState.invalidateLifecycle(handler, handler);
        assertFalse(ClientManaState.isManagedHeld(handler));
        assertTrue(ClientManaState.acceptsLegacy(handler, handler));
        ClientManaState.deliver(handler, world, clone, () -> ClientManaState.accept(12, 60, 2.4, 7));
        assertFalse(ClientManaState.snapshot(handler, world, clone).isAvailable());
        ClientManaState.deliver(handler, world, clone, () -> ClientManaState.accept(0, 60, 2.4, 8));
        ClientManaState.deliver(handler, world, player, () -> ClientManaState.accept(50, 60, 2.4, 99));
        ClientManaSnapshot fresh = ClientManaState.snapshot(handler, world, clone);
        assertTrue(fresh.isAvailable());
        assertEquals(0, fresh.getCurrentMana());
        assertEquals(8, fresh.getRevision());
    }

    @Test
    void twoQueuedTransfersRejectDelayedSourceEvenWithHigherRevision() {
        Object handler = new Object(), player = new Object();
        ManaDeliveryOrder order = new ManaDeliveryOrder();
        assertTrue(ClientManaState.acceptsLegacy(handler, handler));
        ClientManaState.accept(20, 60, 0, 1);
        Runnable source = order.guard(() -> ClientManaState.accept(47, 60, 0, 99));
        order.receivedRespawn();
        Runnable first = order.guard(() -> ClientManaState.deliver(handler, "nether", player,
                () -> ClientManaState.accept(20, 60, 0, 2)));
        order.receivedRespawn();
        Runnable second = order.guard(() -> ClientManaState.deliver(handler, "home", player,
                () -> ClientManaState.accept(30, 60, 0, 3)));
        order.retire();
        ClientManaState.invalidateLifecycle(handler, handler);
        source.run();
        assertFalse(ClientManaState.isAvailable());
        order.installedRespawn();
        source.run();
        assertFalse(ClientManaState.isAvailable());
        first.run();
        assertEquals(20, ClientManaState.snapshot(handler, "nether", player).getCurrentMana());
        order.retire();
        ClientManaState.invalidateLifecycle(handler, handler);
        order.installedRespawn();
        first.run();
        assertFalse(ClientManaState.isAvailable());
        second.run();
        source.run();
        assertEquals(30, ClientManaState.snapshot(handler, "home", player).getCurrentMana());
    }

    @Test
    void retiredManagedTaskCannotPoisonDestinationSequence() {
        Object handler = new Object();
        ManaDeliveryOrder order = new ManaDeliveryOrder();
        withClientSink(() -> {
            ClientManaState.acceptManaged(managedView(1, 1, true, 10, 9), handler, handler);
            Runnable stale = order.guard(() ->
                    ClientManaState.acceptManaged(managedView(99, 1, false, 0, 0), handler, handler));
            order.retire();
            ClientManaState.invalidateLifecycle(handler, handler);
            order.receivedRespawn();
            order.installedRespawn();
            stale.run();
            ClientManaState.acceptManaged(managedView(2, 2, false, 0, 0), handler, handler);
            assertFalse(ClientManaState.snapshot(handler).isAvailable());
            ClientManaState.acceptManaged(managedView(3, 2, true, 10, 1), handler, handler);
            stale.run();
            assertEquals(10, ClientManaState.snapshot(handler).getCurrentMana());
        });
    }

    @Test
    void snapshotIsUnavailableWhenTheConnectionDisappearsBeforeCleanup() {
        Object connection = new Object();
        assertTrue(ClientManaState.acceptsLegacy(connection, connection));
        ClientManaState.accept(110, 120, 0, 20);
        assertEquals(110, ClientManaState.snapshot(connection).getCurrentMana());

        assertEquals(ClientManaSnapshot.unavailable(), ClientManaState.snapshot(null));
        assertFalse(ClientManaState.snapshot(null).hasKnownRevision());
    }

    @Test
    void replacementConnectionCannotReadOrAcceptTheOldSnapshot() {
        Object previous = new Object();
        Object replacement = new Object();
        assertTrue(ClientManaState.acceptsLegacy(previous, previous));
        ClientManaState.accept(110, 120, 0, 20);

        assertEquals(ClientManaSnapshot.unavailable(), ClientManaState.snapshot(replacement));
        assertFalse(ClientManaState.acceptsLegacy(previous, replacement));
        ClientManaState.acceptManaged(managedView(21, true), previous, replacement);
        assertEquals(ClientManaSnapshot.unavailable(), ClientManaState.snapshot(replacement));

        assertTrue(ClientManaState.acceptsLegacy(replacement, replacement));
        ClientManaState.accept(100, 120, 0, 1);
        assertEquals(100, ClientManaState.snapshot(replacement).getCurrentMana());
        assertEquals(1L, ClientManaState.snapshot(replacement).getRevision());
        assertEquals(ClientManaSnapshot.unavailable(), ClientManaState.snapshot(previous));
    }

    @Test
    void managedHoldRejectsAnOlderViewAndAnObsoleteHandler() {
        Object old = new Object();
        Object active = new Object();
        com.mahghuuuls.jawms.internal.mana.ManaReadinessMessage pending = managedView(2, false);
        com.mahghuuuls.jawms.internal.mana.ManaReadinessMessage accepted = managedView(1, true);
        ClientManaState.accept(100, 100, 0, 1);

        ClientManaState.acceptManaged(pending, active, active);
        ClientManaState.acceptManaged(accepted, active, active);
        ClientManaState.acceptManaged(accepted, old, active);
        assertTrue(ClientManaState.isManagedHeld(active));
        assertFalse(ClientManaState.isAvailable());
        assertFalse(ClientManaState.acceptsLegacy(active, active));
        assertFalse(ClientManaState.acceptsLegacy(old, active));

        withClientSink(() -> {
            ClientManaState.acceptManaged(managedView(3, true), active, active);
            assertFalse(ClientManaState.isManagedHeld(active));
            assertTrue(ClientManaState.isAvailable());
            assertEquals(100, ClientManaState.getCurrentMana());
        });
        assertTrue(ClientManaState.acceptsLegacy(old, old));
    }

    @Test
    void sameConnectionLifecycleRejectsDelayedSourceReadyUntilTheDestinationCompletes() {
        Object active = new Object();
        Object obsolete = new Object();
        withClientSink(() -> {
            ClientManaState.acceptManaged(managedView(8, 1, true, 110, 20), active, active);
            assertEquals(110, ClientManaState.snapshot(active).getCurrentMana());
            ClientManaState.invalidateLifecycle(obsolete, active);
            assertTrue(ClientManaState.snapshot(active).isAvailable());

            ClientManaState.invalidateLifecycle(active, active);
            assertTrue(ClientManaState.isManagedHeld(active));
            assertFalse(ClientManaState.snapshot(active).isAvailable());
            assertEquals(1.0D, ClientManaState.getSpellCostMultiplier(Element.FIRE));
            ClientManaState.acceptManaged(managedView(7, 1, true, 110, 19), active, active);
            ClientManaState.acceptManaged(managedView(9, 1, true, 110, 21), active, active);
            assertFalse(ClientManaState.snapshot(active).isAvailable());

            ClientManaState.acceptManaged(managedView(10, 2, false, 0, 0), active, active);
            ClientManaState.acceptManaged(managedView(11, 1, true, 110, 22), active, active);
            assertFalse(ClientManaState.snapshot(active).isAvailable());
            ClientManaState.acceptManaged(managedView(12, 2, true, 100, 1), active, active);
            assertFalse(ClientManaState.isManagedHeld(active));
            assertEquals(100, ClientManaState.snapshot(active).getCurrentMana());
            assertEquals(1, ClientManaState.snapshot(active).getRevision());
        });
    }

    private static void withClientSink(Runnable action) {
        com.mahghuuuls.jawms.proxy.CommonProxy previous = com.mahghuuuls.jawms.JustAnotherWizardryManaSystemMod.proxy;
        com.mahghuuuls.jawms.JustAnotherWizardryManaSystemMod.proxy = new com.mahghuuuls.jawms.proxy.CommonProxy() {
            @Override
            public void acceptManaState(int current, int maximum, double regeneration, long revision,
                    double efficiency, java.util.Map<Element, Double> efficiencies,
                    double multiplier, java.util.Map<Element, Double> multipliers) {
                ClientManaState.accept(current, maximum, regeneration, revision, efficiency,
                        efficiencies, multiplier, multipliers);
            }
        };
        try {
            action.run();
        } finally {
            com.mahghuuuls.jawms.JustAnotherWizardryManaSystemMod.proxy = previous;
        }
    }

    private static com.mahghuuuls.jawms.internal.mana.ManaReadinessMessage managedView(long sequence, boolean ready) {
        return managedView(sequence, 1, ready, 100, 1);
    }

    private static com.mahghuuuls.jawms.internal.mana.ManaReadinessMessage managedView(
            long sequence, long generation, boolean ready, int current, long revision) {
        io.netty.buffer.ByteBuf buffer = io.netty.buffer.Unpooled.buffer();
        try {
            buffer.writeLong(sequence);
            buffer.writeLong(generation);
            buffer.writeLong(2);
            buffer.writeByte(ready ? 2 : 0);
            if (ready) new com.mahghuuuls.jawms.internal.mana.ManaStateMessage(current, 120, 0, revision).toBytes(buffer);
            com.mahghuuuls.jawms.internal.mana.ManaReadinessMessage view =
                    new com.mahghuuuls.jawms.internal.mana.ManaReadinessMessage();
            view.fromBytes(buffer);
            return view;
        } finally {
            buffer.release();
        }
    }

    @AfterEach
    void reset() {
        ClientManaState.clear();
    }

    @Test
    void acceptsOnlyNewerRevisionsWithinASession() {
        Object connection = new Object();
        assertTrue(ClientManaState.acceptsLegacy(connection, connection));
        ClientManaState.accept(40, 50, 2.0D, 4);
        ClientManaState.accept(30, 50, 3.0D, 3);

        assertTrue(ClientManaState.isAvailable());
        assertEquals(40, ClientManaState.getCurrentMana());
        assertEquals(2.0D, ClientManaState.getEffectiveRegeneration());
        ClientManaSnapshot first = ClientManaState.snapshot(connection);
        assertEquals(40, first.getCurrentMana());
        assertEquals(50, first.getMaximumMana());
        assertEquals(2.0D, first.getEffectiveRegeneration());
        assertTrue(first.hasKnownRevision());
        assertEquals(4L, first.getRevision());

        ClientManaState.accept(10, 50, 4.0D, 4);
        assertEquals(first, ClientManaState.snapshot(connection));

        ClientManaState.accept(20, 50, 3.0D, 5);
        assertEquals(20, ClientManaState.getCurrentMana());
        assertEquals(3.0D, ClientManaState.getEffectiveRegeneration());
        assertEquals(5L, ClientManaState.snapshot(connection).getRevision());
    }

    @Test
    void clearingAllowsARevisionResetOnReconnect() {
        Object connection = new Object();
        assertTrue(ClientManaState.acceptsLegacy(connection, connection));
        ClientManaState.accept(40, 50, 2.0D, 20);
        ClientManaState.clear();
        ClientManaState.accept(30, 50, 2.0D, 1);

        assertTrue(ClientManaState.isAvailable());
        assertEquals(30, ClientManaState.getCurrentMana());
        assertEquals(50, ClientManaState.getMaximumMana());
        assertEquals(1L, ClientManaState.snapshot(connection).getRevision());
    }

    @Test
    void clearRemovesDisplayState() {
        Object connection = new Object();
        assertTrue(ClientManaState.acceptsLegacy(connection, connection));
        ClientManaState.accept(40, 50, 2.0D, 1);

        ClientManaState.clear();

        assertFalse(ClientManaState.isAvailable());
        assertFalse(ClientManaState.snapshot(connection).isAvailable());
        assertFalse(ClientManaState.snapshot(connection).hasKnownRevision());
        assertEquals(ClientManaSnapshot.UNKNOWN_REVISION, ClientManaState.snapshot(connection).getRevision());
        assertEquals(1.0D, ClientManaState.getSpellCostMultiplier(Element.FIRE));
    }

    @Test
    void resolvesSynchronizedGlobalAndElementCostMultipliers() {
        EnumMap<Element, Double> elements = new EnumMap<>(Element.class);
        elements.put(Element.FIRE, 1.5D);
        ClientManaState.accept(
                40, 50, 2.0D, 1, 0.0D, Collections.emptyMap(), 0.5D, elements
        );

        assertEquals(1.5D, ClientManaState.getSpellCostMultiplier(Element.FIRE));
        assertEquals(0.5D, ClientManaState.getSpellCostMultiplier(Element.ICE));
    }
}
