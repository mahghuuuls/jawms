package com.mahghuuuls.jawms.internal.mana;

import com.mahghuuuls.jawms.JustAnotherWizardryManaSystemMod;
import com.mahghuuuls.jawms.internal.casting.CastingDiagnostics;
import com.mahghuuuls.jawms.internal.mana.ShortageMessages.Publication;
import com.mahghuuuls.jawms.internal.mana.ShortageMessages.Signal;
import com.mahghuuuls.jawms.internal.mana.ShortageMessages.Subscribe;
import io.netty.util.AttributeKey;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

import java.util.HashMap;
import java.util.Map;

/** ManaNetwork's optional protocol. The advertisement belongs to a physical endpoint, not a UUID. */
public final class ShortageChannel {
    static final String NAME = "jawms:shortage1";
    private static final AttributeKey<Object> PEER = AttributeKey.valueOf(NAME);
    private static final SimpleNetworkWrapper WIRE = NetworkRegistry.INSTANCE.newSimpleChannel(NAME);
    private static final Map<NetworkManager, ShortageSession> SERVER = new HashMap<>();

    ShortageChannel() {}

    static void register() {
        MinecraftForge.EVENT_BUS.register(new ShortageChannel());
        WIRE.registerMessage(ShortageChannel::subscribe, Subscribe.class, 0, Side.SERVER);
        WIRE.registerMessage(ShortageChannel::publication, Publication.class, 1, Side.CLIENT);
        WIRE.registerMessage(ShortageChannel::signal, Signal.class, 2, Side.CLIENT);
    }

    @SubscribeEvent
    public void registration(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
        if (!event.getRegistrations().contains(NAME)) return;
        NetworkManager manager = event.getManager();
        if (manager == null || manager.channel() == null) return;
        if ("REGISTER".equals(event.getOperation())) manager.channel().attr(PEER).setIfAbsent(new Object());
        if ("UNREGISTER".equals(event.getOperation())) {
            Object removed = manager.channel().attr(PEER).getAndSet(null);
            if (removed != null && event.getSide() == Side.SERVER) {
                FMLCommonHandler.instance().getWorldThread(event.getHandler()).addScheduledTask(() -> {
                    ShortageSession session = SERVER.get(manager);
                    if (session != null && session.subscribed(removed)) session.retire();
                });
            }
        }
    }

    public static Object advertisement(NetworkManager manager) {
        if (manager == null || manager.channel() == null || !manager.isChannelOpen()) return null;
        return manager.channel().attr(PEER).get();
    }

    public static boolean request(NetworkManager manager, Object token, long request) {
        if (token == null || advertisement(manager) != token) return false;
        try {
            WIRE.sendToServer(new Subscribe(request));
            return true;
        } catch (RuntimeException error) {
            JustAnotherWizardryManaSystemMod.LOGGER.warn("Mana feedback subscription failed", error);
            return false;
        }
    }

    private static IMessage subscribe(Subscribe message, MessageContext context) {
        if (!message.valid) return null;
        NetHandlerPlayServer handler = context.getServerHandler();
        NetworkManager manager = handler.getNetworkManager();
        Object token = advertisement(manager);
        if (token == null) return null;
        FMLCommonHandler.instance().getWorldThread(handler).addScheduledTask(() ->
                activate(handler, manager, token, message.request, sender ->
                        ManaNetwork.synchronize(sender, ManaService.requireServerState(sender))));
        return null;
    }

    static void activate(NetHandlerPlayServer handler, NetworkManager manager, Object token, long request,
            java.util.function.Consumer<EntityPlayerMP> synchronize) {
        EntityPlayerMP sender = handler.player;
        if (sender == null || sender.connection != handler || handler.getNetworkManager() != manager
                || manager.getNetHandler() != handler || token == null || advertisement(manager) != token) return;
        ShortageSession session = SERVER.computeIfAbsent(manager, ignored -> new ShortageSession());
        if (session.subscribe(token, request)) synchronize.accept(sender);
    }

    private static IMessage publication(Publication message, MessageContext context) {
        if (message.valid) schedule(context, message);
        return null;
    }

    private static IMessage signal(Signal message, MessageContext context) {
        if (message.valid) schedule(context, message);
        return null;
    }

    private static void schedule(MessageContext context, IMessage message) {
        FMLCommonHandler.instance().getWorldThread(context.netHandler).addScheduledTask(
                JustAnotherWizardryManaSystemMod.proxy.guardShortage(context.netHandler, message));
    }

    static ShortageSession session(EntityPlayerMP player) {
        if (SERVER.isEmpty() || player.connection == null) return null;
        // Forge publishes the respawn event after installing the clone in PlayerList
        // but before NetHandlerPlayServer replaces its player field.
        EntityPlayerMP previous = player.connection.player;
        if (previous != player && (previous == null || previous.connection != player.connection
                || !player.getUniqueID().equals(previous.getUniqueID())
                || !ManaLifecycle.isListedInWorld(player, player.getServerWorld()))) return null;
        NetworkManager manager = player.connection.getNetworkManager();
        ShortageSession session = SERVER.get(manager);
        return session != null && session.subscribed(advertisement(manager)) ? session : null;
    }

    static boolean publish(EntityPlayerMP player, ManaState state, IMessage payload) {
        ShortageSession session = session(player);
        if (session == null) return false;
        long context = session.publish(player, player.world, state.readiness, !state.profileHeld());
        if (context == 0) return false;
        try {
            WIRE.sendTo(new Publication(session.request(), context, payload), player);
            return true;
        } catch (RuntimeException error) {
            session.retire();
            JustAnotherWizardryManaSystemMod.LOGGER.warn("Using ordinary mana synchronization", error);
            return false;
        }
    }

    static void refused(EntityPlayerMP player) {
        if (player.connection == null || player.connection.player != player) return;
        ShortageSession session = session(player);
        if (session == null) return;
        try {
            ManaState state = ManaService.requireServerState(player);
            if (state.profileHeld()) return;
            Signal signal = session.refusal(player, player.world, state.readiness);
            if (signal == null) return;
            WIRE.sendTo(signal, player);
            CastingDiagnostics.dispatched(player, signal.context(), signal.sequence());
        } catch (RuntimeException error) {
            session.retire();
            JustAnotherWizardryManaSystemMod.LOGGER.warn("Failed to send mana feedback", error);
        }
    }

    static void retire(EntityPlayerMP player) {
        ShortageSession session = session(player);
        if (session != null) session.retire();
    }

    static void logout(EntityPlayerMP player) {
        if (player.connection != null) {
            NetworkManager manager = player.connection.getNetworkManager();
            SERVER.remove(manager);
            if (manager != null && manager.channel() != null) manager.channel().attr(PEER).set(null);
        }
    }

    public static void clear() {
        for (NetworkManager manager : SERVER.keySet()) manager.channel().attr(PEER).set(null);
        SERVER.clear();
    }
}
