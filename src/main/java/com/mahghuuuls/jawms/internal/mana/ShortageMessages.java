package com.mahghuuuls.jawms.internal.mana;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;

/** Only negotiated peers receive the envelope. The enclosed mana codecs are unchanged. */
public final class ShortageMessages {
    private ShortageMessages() {}

    public static final class Subscribe implements IMessage {
        boolean valid;
        long request;
        public Subscribe() {}
        Subscribe(long request) { this.request = request; }
        @Override public void toBytes(ByteBuf out) { out.writeLong(request); }
        @Override public void fromBytes(ByteBuf in) {
            valid = in.readableBytes() == 8 && (request = in.readLong()) > 0;
        }
    }

    public static final class Signal implements IMessage {
        private long context;
        private long sequence;
        boolean valid;

        public Signal() {}
        Signal(long context, long sequence) {
            this.context = context;
            this.sequence = sequence;
        }
        public long context() { return context; }
        public long sequence() { return sequence; }

        @Override public void toBytes(ByteBuf out) {
            out.writeLong(context).writeLong(sequence);
        }
        @Override public void fromBytes(ByteBuf in) {
            valid = in.readableBytes() == 16 && (context = in.readLong()) > 0 && (sequence = in.readLong()) >= 0;
        }
    }

    public static final class Publication implements IMessage {
        private long context;
        private long request;
        private ManaStateMessage ordinary;
        private ManaReadinessMessage managed;
        boolean valid;

        public Publication() {}
        Publication(long request, long context, IMessage payload) {
            this.request = request;
            this.context = context;
            if (payload instanceof ManaReadinessMessage) managed = (ManaReadinessMessage) payload;
            else ordinary = (ManaStateMessage) payload;
        }
        public long context() { return context; }
        public long request() { return request; }
        public ManaStateMessage ordinary() { return ordinary; }
        public ManaReadinessMessage managed() { return managed; }

        @Override public void toBytes(ByteBuf out) {
            out.writeLong(request).writeLong(context).writeBoolean(managed != null);
            if (managed != null) managed.toBytes(out);
            else ordinary.toBytes(out);
        }

        @Override public void fromBytes(ByteBuf in) {
            valid = false;
            if (in.readableBytes() < 17 || (request = in.readLong()) <= 0 || (context = in.readLong()) <= 0) return;
            // Nested codecs bound both element maps by the Wizardry element count.
            try {
                switch (in.readUnsignedByte()) {
                    case 0:
                        ordinary = new ManaStateMessage();
                        ordinary.fromBytes(in);
                        valid = !in.isReadable() && ordinary.isValid();
                        break;
                    case 1:
                        managed = new ManaReadinessMessage();
                        managed.fromBytes(in);
                        valid = !in.isReadable() && managed.isValid();
                        break;
                    default: break;
                }
            } catch (IndexOutOfBoundsException | IllegalArgumentException malformed) {
                valid = false;
            }
        }
    }
}
