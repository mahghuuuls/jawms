package com.mahghuuuls.jawms.internal.mana;

import com.mahghuuuls.jawms.api.ManaProfileReadiness;
import com.mahghuuuls.jawms.internal.mana.ShortageMessages.*;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ShortageSessionTest {
    @Test void optInIsScopedAndIdsSurviveReplacementHoldsAndReadvertisement() throws Exception {
        ShortageSession session = new ShortageSession();
        Object token = new Object(), player = new Object(), world = new Object(), next = new Object();
        assertFalse(session.subscribe(null, 1));
        assertEquals(0, session.publish(player, world, null, true));
        assertNull(session.refusal(player, world, null));
        assertTrue(session.subscribe(token, 1));
        assertFalse(session.subscribe(token, 1));
        assertFalse(session.subscribed(new Object()));
        assertNull(session.refusal(player, world, null));
        long first = session.publish(player, world, null, true);
        assertTrue(first > 0);
        assertEquals(first, session.publish(player, world, null, true));
        assertNull(session.refusal(next, world, null));
        assertNull(session.refusal(player, next, null));
        assertNull(session.refusal(player, world, next));
        assertEquals(0, session.refusal(player, world, null).sequence());
        assertEquals(1, session.refusal(player, world, null).sequence());
        session.retire();
        assertNull(session.refusal(player, world, null));
        long held = session.publish(next, world, token, false);
        assertTrue(held > first);
        assertNull(session.refusal(next, world, token));
        long ready = session.publish(next, world, token, true);
        assertTrue(ready > held);
        Signal signal = session.refusal(next, world, token);
        assertEquals(ready, signal.context());
        assertEquals(2, signal.sequence());
        assertTrue(session.subscribe(new Object(), 2));
        assertNull(session.refusal(next, world, token));
        assertTrue(session.publish(next, world, token, true) > ready);
        assertEquals(3, session.refusal(next, world, token).sequence());
        Object renewed = new Object();
        assertTrue(session.subscribe(renewed, 3));
        long fresh = session.publish(next, world, token, true);
        assertTrue(session.subscribe(renewed, 4));
        assertFalse(session.subscribe(renewed, 4));
        assertFalse(session.subscribe(renewed, 3));
        assertTrue(session.publish(next, world, token, true) > fresh);
        java.lang.reflect.Field last = ShortageSession.class.getDeclaredField("last");
        last.setAccessible(true);
        last.setLong(session, Long.MAX_VALUE - 1);
        assertEquals(Long.MAX_VALUE, session.refusal(next, world, token).sequence());
        assertNull(session.refusal(next, world, token));
    }

    @Test void codecsRejectPartialExtraAndInvalidFields() {
        ByteBuf b = Unpooled.buffer();
        try {
            Subscribe request = new Subscribe();
            request.fromBytes(b);
            assertFalse(request.valid);
            request.fromBytes(b.clear().writeShort(1));
            assertFalse(request.valid);
            request.fromBytes(b.clear().writeLong(1));
            assertTrue(request.valid);
            Signal signal = new Signal();
            for (int n = 0; n <= 17; n++) {
                signal.fromBytes(b.clear().writeLong(1).writeLong(0).writeByte(0).writerIndex(n));
                assertEquals(n == 16, signal.valid);
            }
            signal.fromBytes(b.clear().writeLong(1).writeLong(-1));
            assertFalse(signal.valid);
            signal.fromBytes(b.clear().writeLong(0).writeLong(1));
            assertFalse(signal.valid);
            ManaStateMessage payload = new ManaStateMessage(0, 60, 2.4, 6);
            for (Publication frame : new Publication[]{
                    new Publication(1, 1, payload),
                    new Publication(1, 2, new ManaReadinessMessage(2, UUID.randomUUID(), ManaProfileReadiness.PENDING, null)),
                    new Publication(1, 3, new ManaReadinessMessage(3, UUID.randomUUID(), ManaProfileReadiness.READY, payload))}) {
                frame.toBytes(b.clear());
                int size = b.readableBytes();
                b.writeByte(0);
                for (int length = 0; length <= size + 1; length++) {
                    Publication decoded = new Publication();
                    decoded.fromBytes(b.slice(0, length));
                    assertEquals(length == size, decoded.valid);
                }
            }
        } finally { b.release(); }
    }
}
