package com.mahghuuuls.jawms.internal.mana;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Bootstrap;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShortageChannelTest {
    @Test void peerRegistrationCannotBeBorrowedAndSubscriptionIsIdempotent() {
        Bootstrap.register();
        ShortageChannel listener = new ShortageChannel();
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            NetworkManager manager = mock(NetworkManager.class);
            NetHandlerPlayServer handler = mock(NetHandlerPlayServer.class);
            EntityPlayerMP sender = mock(EntityPlayerMP.class);
            handler.player = sender;
            sender.connection = handler;
            when(handler.getNetworkManager()).thenReturn(manager);
            when(manager.getNetHandler()).thenReturn(handler);
            when(manager.channel()).thenReturn(channel);
            when(manager.isChannelOpen()).thenReturn(true);
            List<EntityPlayerMP> sync = new ArrayList<>();
            assertNull(ShortageChannel.advertisement(manager));
            ShortageChannel.activate(handler, manager, null, 1, sync::add);
            assertNull(ShortageChannel.session(sender));
            FMLNetworkEvent.CustomPacketRegistrationEvent<NetHandlerPlayServer> registered =
                    new FMLNetworkEvent.CustomPacketRegistrationEvent<>(manager,
                            Collections.singleton(ShortageChannel.NAME), "REGISTER", Side.SERVER, NetHandlerPlayServer.class);
            listener.registration(registered);
            Object token = ShortageChannel.advertisement(manager);
            assertNotNull(token);
            listener.registration(registered);
            assertSame(token, ShortageChannel.advertisement(manager));
            ShortageChannel.activate(handler, manager, new Object(), 1, sync::add);
            ShortageChannel.activate(handler, mock(NetworkManager.class), token, 1, sync::add);
            sender.connection = null;
            ShortageChannel.activate(handler, manager, token, 1, sync::add);
            sender.connection = handler;
            assertTrue(sync.isEmpty());
            ShortageChannel.activate(handler, manager, token, 1, sync::add);
            ShortageChannel.activate(handler, manager, token, 1, sync::add);
            assertEquals(Collections.singletonList(sender), sync);
            assertNotNull(ShortageChannel.session(sender));
            // PlayerList installs the clone before the handler field changes.
            EntityPlayerMP clone = mock(EntityPlayerMP.class);
            clone.connection = handler;
            net.minecraft.world.WorldServer world = mock(net.minecraft.world.WorldServer.class);
            net.minecraft.server.MinecraftServer server = mock(net.minecraft.server.MinecraftServer.class);
            net.minecraft.server.management.PlayerList players = mock(net.minecraft.server.management.PlayerList.class);
            java.util.UUID id = java.util.UUID.randomUUID();
            when(sender.getUniqueID()).thenReturn(id);
            when(clone.getUniqueID()).thenReturn(id);
            clone.world = world;
            when(clone.getServerWorld()).thenReturn(world);
            when(clone.getServer()).thenReturn(server);
            when(server.getWorld(0)).thenReturn(world);
            when(server.getPlayerList()).thenReturn(players);
            when(players.getPlayerByUUID(id)).thenReturn(sender);
            assertNull(ShortageChannel.session(clone));
            when(players.getPlayerByUUID(id)).thenReturn(clone);
            assertSame(ShortageChannel.session(sender), ShortageChannel.session(clone));
            when(clone.getUniqueID()).thenReturn(java.util.UUID.randomUUID());
            assertNull(ShortageChannel.session(clone));
            when(manager.isChannelOpen()).thenReturn(false);
            assertNull(ShortageChannel.session(sender));
            ShortageChannel.logout(sender);
            when(manager.isChannelOpen()).thenReturn(true);
            assertNull(ShortageChannel.session(sender));
            ShortageChannel.activate(handler, manager, token, 1, sync::add);
            assertNull(ShortageChannel.session(sender));
            listener.registration(registered);
            ShortageChannel.activate(handler, manager, ShortageChannel.advertisement(manager), 1, sync::add);
            assertNotNull(ShortageChannel.session(sender));
            ShortageChannel.clear();
            assertNull(ShortageChannel.session(sender));
        } finally {
            channel.finishAndReleaseAll();
            ShortageChannel.clear();
        }
    }
}
