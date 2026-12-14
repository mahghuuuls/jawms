package com.mahghuuuls.jawms.internal.mana;

/** Server thread. One publication context and one refusal counter per play connection. */
final class ShortageSession {
    private long context;
    private long last = -1;
    private Object player;
    private Object world;
    private Object generation;
    private boolean ready;
    private Object subscription;
    private long request;

    long request() { return request; }

    boolean subscribe(Object advertisement, long incoming) {
        if (advertisement == null || incoming <= request) return false;
        retire();
        request = incoming;
        subscription = advertisement;
        return true;
    }

    boolean subscribed(Object advertisement) { return advertisement != null && subscription == advertisement; }

    void retire() {
        ready = false;
        player = world = generation = null;
    }

    long publish(Object recipient, Object destination, Object profile, boolean available) {
        if (subscription == null) return 0;
        if (player != recipient || world != destination || generation != profile || ready != available) {
            if (context == Long.MAX_VALUE) {
                retire();
                return 0;
            }
            context++;
            player = recipient;
            world = destination;
            generation = profile;
            ready = available;
        }
        return context;
    }

    ShortageMessages.Signal refusal(Object recipient, Object destination, Object profile) {
        if (!ready || player != recipient || world != destination || generation != profile
                || last == Long.MAX_VALUE) return null;
        return new ShortageMessages.Signal(context, ++last);
    }
}
