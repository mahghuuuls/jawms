package com.mahghuuuls.jawms.client;

/**
 * One per play handler. The network thread may see several respawns before the
 * client runs even the first one. Never stamp a delivery from the rendered world.
 */
public final class ManaDeliveryOrder {
    public interface Owner {
        ManaDeliveryOrder jawms$manaOrder();
    }

    private volatile long received;
    private long installed;
    private boolean retired;
    private final ShortageBinding feedback = new ShortageBinding();

    public ShortageBinding feedback() { return feedback; }

    public void receivedRespawn() {
        received = Math.incrementExact(received);
    }

    public void retire() {
        feedback.retire();
        retired = true;
    }

    public void installedRespawn() {
        // A direct game-thread invocation has no queued network handoff.
        if (installed < received) installed++;
        retired = false;
    }

    /** Capture on receipt, validate only on the game thread. */
    public Runnable guard(Runnable delivery) {
        return guard(delivery, () -> {});
    }

    public Runnable guard(Runnable delivery, Runnable discarded) {
        long original = received;
        return () -> {
            if (!retired && original == installed) delivery.run();
            else discarded.run();
        };
    }
}
