package com.mahghuuuls.jawms.testfixture.client;

import com.mahghuuuls.jawms.JustAnotherWizardryManaSystemMod;
import com.mahghuuuls.jawms.api.client.ClientManaApi;
import com.mahghuuuls.jawms.api.client.ClientManaSnapshot;
import com.mahghuuuls.jawms.client.ClientManaState;
import com.mahghuuuls.jawms.client.ManaDeliveryOrder;
import com.mahghuuuls.jawms.client.ShortageBinding;
import com.mahghuuuls.jawms.internal.mana.ShortageMessages;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Development only. Replays an inert callback through the real packet gate, never writes mana. */
public final class ManaViewObserver extends CommandBase {
    private static final ManaViewObserver INSTANCE = new ManaViewObserver();
    private static final Logger LOG = LogManager.getLogger("jawms.viewProbe");
    private Runnable captured;
    private Runnable duplicate;
    private Runnable older;
    private Runnable retired;
    private Object capturedHandler;
    private long capturedContext;
    private boolean reached;
    private String previous;

    public static void install() {
        ClientCommandHandler.instance.registerCommand(ManaViewObserver.INSTANCE);
        MinecraftForge.EVENT_BUS.register(INSTANCE);
    }

    @Override public String getName() { return "jawms-view"; }
    @Override public String getUsage(ICommandSender sender) { return "/jawms-view <arm|check|capture|replay|off>"; }
    @Override public int getRequiredPermissionLevel() { return 0; }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        Minecraft client = Minecraft.getMinecraft();
        if (args.length != 1) throw new CommandException(getUsage(sender));
        if ("off".equals(args[0])) {
            captured = null;
            duplicate = older = null;
            retired = null;
            capturedHandler = null;
            previous = null;
            LOG.info("VIEW_PROBE off");
            return;
        }
        if ("capture".equals(args[0])) {
            ShortageBinding binding = ((ManaDeliveryOrder.Owner) (Object) client.getConnection())
                    .jawms$manaOrder().feedback();
            long sequence = binding.lastSequence();
            if (sequence < 1) throw new CommandException("Trigger two mana shortages first");
            duplicate = replay(client, binding.context(), sequence);
            older = replay(client, binding.context(), sequence - 1);
            capturedHandler = client.getConnection();
            capturedContext = binding.context();
            retired = replay(client, capturedContext, Long.MAX_VALUE);
            LOG.info("VIEW_PROBE captured feedback context={} sequence={}", binding.context(), sequence);
            return;
        }
        if ("replay".equals(args[0]) && duplicate != null) {
            duplicate.run();
            older.run();
            ShortageBinding current = ((ManaDeliveryOrder.Owner) (Object) client.getConnection())
                    .jawms$manaOrder().feedback();
            if (client.getConnection() != capturedHandler || current.context() > capturedContext) {
                retired.run();
                LOG.info("VIEW_PROBE replayed retired context with unseen sequence");
            }
            LOG.info("VIEW_PROBE replayed duplicate and older feedback");
            return;
        }
        if ("arm".equals(args[0]) && ClientManaApi.getSnapshot().isAvailable()) {
            captured = JustAnotherWizardryManaSystemMod.proxy.guardManaDelivery(
                    client.getConnection(), () -> reached = true);
            previous = null;
        } else if (!"check".equals(args[0]) || captured == null) {
            throw new CommandException(getUsage(sender));
        }
        reached = false;
        captured.run();
        LOG.info("VIEW_PROBE {} callbackReached={} {}", args[0], reached, describe(client));
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (captured == null || event.phase != TickEvent.Phase.END) return;
        String next = describe(Minecraft.getMinecraft());
        if (!next.equals(previous)) LOG.info("VIEW_PROBE transition {}", next);
        previous = next;
    }

    private static Runnable replay(Minecraft client, long context, long sequence) {
        ByteBuf buffer = Unpooled.buffer(16);
        try {
            ShortageMessages.Signal signal = new ShortageMessages.Signal();
            signal.fromBytes(buffer.writeLong(context).writeLong(sequence));
            return JustAnotherWizardryManaSystemMod.proxy.guardShortage(client.getConnection(), signal);
        } finally {
            buffer.release();
        }
    }

    private static String describe(Minecraft client) {
        ClientManaSnapshot view = ClientManaApi.getSnapshot();
        return "handler=" + System.identityHashCode(client.getConnection())
                + " player=" + System.identityHashCode(client.player)
                + " world=" + System.identityHashCode(client.world)
                + " held=" + ClientManaState.isManagedHeld(client.getConnection())
                + " snapshot=" + view;
    }
}
