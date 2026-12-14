package com.mahghuuuls.jawms.client;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.mahghuuuls.jawms.client.ShortageBinding.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class ShortageBindingTest {
    @Test void withdrawalKeepsQueuedAndHeldDataButOnlyRenewalCanBindAgain() {
        ShortageBinding binding = new ShortageBinding();
        Object first = new Object(), next = new Object();
        assertEquals(1, binding.request(first));
        assertTrue(binding.begin(1, 1));
        assertTrue(binding.mayBind(first, 1));
        binding.request(null);
        assertTrue(binding.begin(1, 1));
        assertFalse(binding.mayBind(first, 1));
        assertTrue(binding.begin(1, 2));
        assertTrue(binding.begin(1, 3));
        assertEquals(2, binding.request(next));
        assertFalse(binding.mayBind(next, 1));
        assertTrue(binding.begin(2, 4));
        assertTrue(binding.mayBind(next, 2));
        assertFalse(binding.begin(1, 3));
        binding.failed();
        assertTrue(binding.attempted(next));
        assertFalse(binding.requested(next));
    }

    @Test void oldCallbacksNeverAcquireAFreshHandleAndDeclinesAreFinal() {
        ManaDeliveryOrder order = new ManaDeliveryOrder();
        ShortageBinding binding = order.feedback();
        List<Long> delivered = new ArrayList<>();
        Object token = new Object(), player = new Object(), world = new Object(), next = new Object();
        assertFalse(binding.begin(1, 1));
        binding.request(token);
        assertTrue(binding.begin(1, 1));
        binding.bind(player, world, () -> sequence -> { delivered.add(sequence); return sequence != 1; });
        assertTrue(binding.begin(1, 1));
        binding.bind(player, world, () -> fail("Same profile must retain its handle"));
        assertEquals(STALE, binding.deliver(next, player, world, 1, 0));
        assertEquals(STALE, binding.deliver(token, next, world, 1, 0));
        assertEquals(STALE, binding.deliver(token, player, next, 1, 0));
        assertEquals(ACCEPTED, binding.deliver(token, player, world, 1, 0));
        assertEquals(DECLINED, binding.deliver(token, player, world, 1, 1));
        assertEquals(STALE, binding.deliver(token, player, world, 1, 1));
        assertEquals(STALE, binding.deliver(token, player, world, 1, 0));
        Runnable old = order.guard(() -> fail("Old queued callback reached destination"));
        order.receivedRespawn();
        order.retire();
        order.installedRespawn();
        old.run();
        assertFalse(binding.begin(1, 1));
        assertTrue(binding.begin(1, 2));
        assertEquals(STALE, binding.deliver(token, next, world, 2, 2));
        binding.bind(next, world, () -> delivered::add);
        assertFalse(binding.begin(1, 1));
        assertEquals(STALE, binding.deliver(token, next, world, 1, 55));
        assertEquals(ACCEPTED, binding.deliver(token, next, world, 2, 2));
        binding.request(null);
        assertEquals(STALE, binding.deliver(token, next, world, 2, 3));
        assertEquals(Arrays.asList(0L, 1L, 2L), delivered);
    }
}
