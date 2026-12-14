package com.mahghuuuls.jawms.client;

import com.mahghuuuls.jawms.client.integration.jsb.ManaDisplay;
import com.mahghuuuls.jawms.internal.mana.ShortageChannel;
import com.mahghuuuls.jawms.internal.mana.ShortageMessages.Publication;
import com.mahghuuuls.jawms.internal.mana.ShortageMessages.Signal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.NetworkManager;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.EnumMap;
import java.util.Map;

/** Client tick joins the two independent readiness signals: local profile and remote registration. */
public final class ClientShortages {
    private static final Logger LOG = LogManager.getLogger("jawms.feedback");
    private final boolean debug = Boolean.getBoolean("jawms.debugHud");
    private final Map<ShortageBinding.Result, Long> totals = new EnumMap<>(ShortageBinding.Result.class);
    private final ManaDisplay display;
    private String previousSupport;

    public ClientShortages(ManaDisplay display) { this.display = display; }

    private static ManaDeliveryOrder order(Object handler) {
        return ((ManaDeliveryOrder.Owner) handler).jawms$manaOrder();
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!totals.isEmpty()) {
            LOG.info("Mana feedback counts {}", totals);
            totals.clear();
        }
        Minecraft client = Minecraft.getMinecraft();
        NetHandlerPlayClient handler = client.getConnection();
        if (handler == null) {
            previousSupport = null;
            return;
        }
        NetworkManager manager = handler.getNetworkManager();
        Object token = ShortageChannel.advertisement(manager);
        ShortageBinding binding = order(handler).feedback();
        if (token == null) {
            binding.request(null);
            status("not advertised");
            return;
        }
        if (binding.attempted(token)) return;
        if (!ClientManaState.snapshot(handler, client.world, client.player).isAvailable()) {
            status("waiting for profile");
            return;
        }
        if (display.bindShortages() == null) {
            status("no local handle");
            return;
        }
        boolean sent = ShortageChannel.request(manager, token, binding.request(token));
        if (!sent) binding.failed();
        status(sent ? "subscription sent" : "subscription failed until reconnect or new advertisement");
    }

    private void status(String value) {
        if (debug && !value.equals(previousSupport)) {
            LOG.info("Mana feedback {}", value);
            previousSupport = value;
        }
    }

    public Runnable receive(Object handler, IMessage message) {
        NetworkManager manager = ((NetHandlerPlayClient) handler).getNetworkManager();
        Object token = ShortageChannel.advertisement(manager);
        ManaDeliveryOrder order = order(handler);
        return order.guard(() -> {
            Minecraft client = Minecraft.getMinecraft();
            ShortageBinding binding = order.feedback();
            if (handler != client.getConnection() || client.player == null || client.world == null
                    || client.player.world != client.world || !manager.isChannelOpen()) {
                if (message instanceof Signal) report((Signal) message, ShortageBinding.Result.STALE);
                return;
            }
            if (message instanceof Publication) {
                Publication frame = (Publication) message;
                if (!binding.begin(frame.request(), frame.context())) return;
                ClientManaState.deliver(handler, client.world, client.player, () -> {
                    if (ClientManaState.publish(frame, handler, client.getConnection())
                            && token == ShortageChannel.advertisement(manager)
                            && binding.mayBind(token, frame.request())) {
                        binding.bind(client.player, client.world, display::bindShortages);
                        status(binding.bound() ? "bound" : "no local handle");
                    } else if (!ClientManaState.isAvailable()) status("waiting for profile");
                });
            } else {
                Signal signal = (Signal) message;
                ShortageBinding.Result result = token == ShortageChannel.advertisement(manager)
                        && ClientManaState.snapshot(handler, client.world, client.player).isAvailable()
                        ? binding.deliver(token, client.player, client.world, signal.context(), signal.sequence())
                        : ShortageBinding.Result.STALE;
                report(signal, result);
            }
        }, () -> {
            if (message instanceof Signal) report((Signal) message, ShortageBinding.Result.STALE);
        });
    }

    private void report(Signal signal, ShortageBinding.Result result) {
        if (debug && totals.merge(result, 1L, Long::sum) == 1L)
            LOG.info("Mana feedback {} context={} firstSequence={}", result, signal.context(), signal.sequence());
    }
}
