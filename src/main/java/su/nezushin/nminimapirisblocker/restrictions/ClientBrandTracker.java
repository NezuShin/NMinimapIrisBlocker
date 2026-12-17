package su.nezushin.nminimapirisblocker.restrictions;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;
import su.nezushin.nminimapirisblocker.NMinimapIrisBlocker;
import su.nezushin.nminimapirisblocker.util.config.Message;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class ClientBrandTracker implements PluginMessageListener {

    public static final String BRAND_CHANNEL = "minecraft:brand";

    private final Map<UUID, String> brands = new ConcurrentHashMap<>();
    private final Consumer<UUID> onBrandUpdate;

    public ClientBrandTracker(Consumer<UUID> onBrandUpdate) {
        this.onBrandUpdate = onBrandUpdate;
    }

    public void register(NMinimapIrisBlocker plugin) {
        try {
            Bukkit.getMessenger().registerIncomingPluginChannel(plugin, BRAND_CHANNEL, this);
        } catch (Exception ignored) {
        }
    }

    public void unregister(NMinimapIrisBlocker plugin) {
        try {
            Bukkit.getMessenger().unregisterIncomingPluginChannel(plugin, BRAND_CHANNEL, this);
        } catch (Exception ignored) {
        }
    }

    public void clear() {
        brands.clear();
    }

    public void recordBrand(UUID uuid, byte[] rawPayload) {
        if (uuid == null) {
            return;
        }
        String brand = decodeBrand(rawPayload);
        if (brand != null && !brand.isEmpty()) {
            recordBrand(uuid, brand);
        }
    }

    public void recordBrand(UUID uuid, String brand) {
        if (uuid == null || brand == null || brand.isEmpty()) {
            return;
        }
        String previous = brands.put(uuid, brand);
        if (!brand.equals(previous) && onBrandUpdate != null) {
            onBrandUpdate.accept(uuid);
        }
    }

    public String getBrand(Player player) {
        if (player == null) {
            return null;
        }
        String tracked = brands.get(player.getUniqueId());
        if (tracked != null && !tracked.isEmpty()) {
            return tracked;
        }
        if (Message.isPaper()) {
            try {
                String paperBrand = player.getClientBrandName();
                if (paperBrand != null && !paperBrand.isEmpty()) {
                    brands.put(player.getUniqueId(), paperBrand);
                    return paperBrand;
                }
            } catch (NoSuchMethodError ignored) {
            }
        }
        return null;
    }

    public void clearPlayer(Player player) {
        if (player != null) {
            brands.remove(player.getUniqueId());
        }
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player player, byte @NotNull [] message) {
        if (!BRAND_CHANNEL.equals(channel)) {
            return;
        }
        recordBrand(player.getUniqueId(), message);
    }

    public static String decodeBrand(byte[] data) {
        if (data == null || data.length == 0) {
            return null;
        }
        int length = 0;
        int shift = 0;
        int index = 0;
        while (index < data.length && index < 5) {
            byte b = data[index++];
            length |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                break;
            }
            shift += 7;
        }
        if (length >= 0 && index + length <= data.length) {
            return new String(data, index, length, StandardCharsets.UTF_8);
        }
        return new String(data, StandardCharsets.UTF_8);
    }
}
