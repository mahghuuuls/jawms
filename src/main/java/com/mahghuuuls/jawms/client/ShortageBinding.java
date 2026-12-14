package com.mahghuuuls.jawms.client;

import java.util.function.LongPredicate;
import java.util.function.Supplier;

/** Client thread, owned by a single play handler. Never rebind while handling a refusal. */
public final class ShortageBinding {
    private Object requested;
    private Object attempted;
    private long requestId;
    private long context;
    private long last = -1;
    private boolean retired;
    private Object player;
    private Object world;
    private LongPredicate notify;

    public boolean requested(Object token) { return token != null && requested == token; }
    public boolean attempted(Object token) { return attempted == token || requestId == Long.MAX_VALUE; }

    public long context() { return context; }
    public long lastSequence() { return last; }
    public boolean bound() { return notify != null && !retired; }

    public long request(Object token) {
        if (attempted == token) return requestId;
        attempted = token;
        requested = token;
        notify = null;
        player = world = null;
        if (token != null && requestId < Long.MAX_VALUE) requestId++;
        return requestId;
    }

    public void failed() { requested = null; }

    public void retire() {
        retired = true;
        notify = null;
        player = world = null;
    }

    /** A withdrawn feedback token must not discard a valid, already negotiated balance. */
    public boolean begin(long request, long incoming) {
        if (request <= 0 || request > requestId || incoming <= 0 || incoming < context
                || incoming == context && retired) return false;
        if (incoming != context) {
            retire();
            context = incoming;
            retired = false;
        }
        return true;
    }

    public boolean mayBind(Object token, long request) {
        return requested(token) && requestId == request && !retired;
    }

    public void bind(Object owner, Object destination, Supplier<LongPredicate> acquire) {
        if (retired || player != null || context == 0) return;
        player = owner;
        world = destination;
        notify = acquire.get();
    }

    public enum Result { STALE, ACCEPTED, DECLINED }

    public Result deliver(Object token, Object owner, Object destination, long incoming, long sequence) {
        if (!requested(token) || retired || player != owner || world != destination
                || incoming != context || notify == null || sequence <= last) return Result.STALE;
        last = sequence;
        return notify.test(sequence) ? Result.ACCEPTED : Result.DECLINED;
    }
}
