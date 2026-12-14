package com.mahghuuuls.jawms.client;

import com.mahghuuuls.jawms.api.client.ClientManaSnapshot;
import com.mahghuuuls.jawms.internal.clientbridge.ClientManaViewBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.network.NetHandlerPlayClient;

public final class ClientManaViewAdapter implements ClientManaViewBridge.View {

    @Override
    public ClientManaSnapshot getSnapshot() {
        Minecraft client = Minecraft.getMinecraft();
        EntityPlayerSP player = client.player;
        NetHandlerPlayClient connection = player == null ? null : player.connection;
        return connection != null && client.world != null && player.world == client.world
                && connection.getNetworkManager().isChannelOpen()
                ? ClientManaState.snapshot(connection, client.world, player)
                : ClientManaSnapshot.unavailable();
    }
}
