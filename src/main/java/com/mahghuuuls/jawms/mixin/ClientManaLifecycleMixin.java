package com.mahghuuuls.jawms.mixin;

import com.mahghuuuls.jawms.client.ClientManaState;
import com.mahghuuuls.jawms.client.ManaDeliveryOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.play.server.SPacketChangeGameState;
import net.minecraft.network.play.server.SPacketCombatEvent;
import net.minecraft.network.play.server.SPacketRespawn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NetHandlerPlayClient.class)
public abstract class ClientManaLifecycleMixin implements ManaDeliveryOrder.Owner {
    @Unique private final ManaDeliveryOrder jawms$order = new ManaDeliveryOrder();

    @Override
    public ManaDeliveryOrder jawms$manaOrder() {
        return jawms$order;
    }

    @Unique
    private static final String AFTER_HANDOFF =
            "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V";

    @Inject(method = "handleCombatEvent", at = @At(value = "INVOKE", target = AFTER_HANDOFF,
            shift = At.Shift.AFTER), require = 1)
    private void jawms$hideManaOnDeath(SPacketCombatEvent packet, CallbackInfo callback) {
        Minecraft client = Minecraft.getMinecraft();
        if (packet.eventType == SPacketCombatEvent.Event.ENTITY_DIED && client.player != null && client.world != null
                && client.world.getEntityByID(packet.playerId) == client.player) {
            jawms$invalidateManaView();
        }
    }

    @Inject(method = "handleChangeGameState", at = @At(value = "INVOKE", target = AFTER_HANDOFF,
            shift = At.Shift.AFTER), require = 1)
    private void jawms$hideManaOnEndExit(SPacketChangeGameState packet, CallbackInfo callback) {
        if (packet.getGameState() == 4) jawms$invalidateManaView();
    }

    // PacketThreadUtil invokes this handler twice: first on the connection's
    // event loop, then on the main thread with the same packet.
    @Inject(method = "handleRespawn", at = @At("HEAD"), require = 1)
    private void jawms$receiveRespawn(SPacketRespawn packet, CallbackInfo callback) {
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) jawms$order.receivedRespawn();
    }

    @Inject(method = "handleRespawn", at = @At(value = "INVOKE", target = AFTER_HANDOFF,
            shift = At.Shift.AFTER), require = 1)
    private void jawms$hideManaOnRespawn(SPacketRespawn packet, CallbackInfo callback) {
        jawms$invalidateManaView();
    }

    @Inject(method = "handleRespawn", at = @At("RETURN"), require = 1)
    private void jawms$installedRespawn(SPacketRespawn packet, CallbackInfo callback) {
        jawms$order.installedRespawn();
    }

    @Unique
    private void jawms$invalidateManaView() {
        jawms$order.retire();
        ClientManaState.invalidateLifecycle(this, Minecraft.getMinecraft().getConnection());
    }
}
