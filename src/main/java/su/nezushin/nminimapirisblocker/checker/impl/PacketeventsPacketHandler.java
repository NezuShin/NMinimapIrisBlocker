package su.nezushin.nminimapirisblocker.checker.impl;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.configuration.client.WrapperConfigClientPluginMessage;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientNameItem;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPluginMessage;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCloseWindow;
import org.bukkit.entity.Player;
import su.nezushin.nminimapirisblocker.checker.interfaces.Callback;
import su.nezushin.nminimapirisblocker.checker.interfaces.PacketHandler;
import su.nezushin.nminimapirisblocker.checker.records.PacketData;
import su.nezushin.nminimapirisblocker.restrictions.ClientBrandTracker;
import su.nezushin.nminimapirisblocker.util.config.Message;

import java.util.List;

public abstract class PacketeventsPacketHandler implements PacketHandler {

    protected static final int ANVIL_MENU_TYPE = 8; // minecraft:anvil

    private PacketListenerCommon packetListener;

    public static PacketeventsPacketHandler create() {
        return Message.isPaper()
                ? new PaperPacketeventsPacketHandler()
                : new SpigotPacketeventsPacketHandler();
    }

    @Override
    public void closeAnvil(Player player) {
        PacketEvents.getAPI().getPlayerManager().sendPacket(player, new WrapperPlayServerCloseWindow(WINDOW_ID));
    }

    @Override
    public void register(Callback<PacketData> callback) {
        register(callback, null);
    }

    @Override
    public void register(Callback<PacketData> callback, ClientBrandTracker brandTracker) {
        packetListener = PacketEvents.getAPI().getEventManager().registerListener(new PacketListener() {
            @Override
            public void onPacketReceive(PacketReceiveEvent event) {
                var type = event.getPacketType();
                if (type.equals(PacketType.Play.Client.NAME_ITEM)) {
                    WrapperPlayClientNameItem packet = new WrapperPlayClientNameItem(event);
                    callback.run(new PacketData((Player) event.getPlayer(), List.of(packet.getItemName())));
                    return;
                }

                if (brandTracker == null || event.getUser() == null) {
                    return;
                }

                if (type.equals(PacketType.Configuration.Client.PLUGIN_MESSAGE)) {
                    WrapperConfigClientPluginMessage packet = new WrapperConfigClientPluginMessage(event);
                    if (ClientBrandTracker.BRAND_CHANNEL.equals(packet.getChannelName())) {
                        brandTracker.recordBrand(event.getUser().getUUID(), packet.getData());
                    }
                } else if (type.equals(PacketType.Play.Client.PLUGIN_MESSAGE)) {
                    WrapperPlayClientPluginMessage packet = new WrapperPlayClientPluginMessage(event);
                    if (ClientBrandTracker.BRAND_CHANNEL.equals(packet.getChannelName())) {
                        brandTracker.recordBrand(event.getUser().getUUID(), packet.getData());
                    }
                }
            }
        }, PacketListenerPriority.LOW);
    }

    @Override
    public void unregister() {
        if (packetListener != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
        }
    }
}
