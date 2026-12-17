package su.nezushin.nminimapirisblocker.checker;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import su.nezushin.nminimapirisblocker.NMinimapIrisBlocker;
import su.nezushin.nminimapirisblocker.checker.impl.PacketeventsPacketHandler;
import su.nezushin.nminimapirisblocker.checker.interfaces.Callback;
import su.nezushin.nminimapirisblocker.checker.interfaces.PacketHandler;
import su.nezushin.nminimapirisblocker.checker.records.CheckData;
import su.nezushin.nminimapirisblocker.checker.records.PacketData;
import su.nezushin.nminimapirisblocker.restrictions.ClientBrandTracker;
import su.nezushin.nminimapirisblocker.util.RunningTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class SignChecker {

    private final Map<Player, RunningTask> timeouts = new ConcurrentHashMap<>();

    private final Map<Player, Callback<List<String>>> callbacks = new ConcurrentHashMap<>();

    private PacketHandler packetHandler;

    public boolean register() {
        return register(null);
    }

    public boolean register(ClientBrandTracker brandTracker) {
        if (!Bukkit.getPluginManager().isPluginEnabled("packetevents")) {
            return false;
        }

        packetHandler = PacketeventsPacketHandler.create();
        packetHandler.register(this::onAnvilPacketReceive, brandTracker);
        return true;
    }

    public boolean isProbing(Player p) {
        return callbacks.containsKey(p);
    }

    public void clearPlayer(Player p) {
        callbacks.remove(p);
        RunningTask timeout = timeouts.remove(p);
        if (timeout != null) {
            timeout.cancel();
        }
    }

    public void unregister() {
        if (packetHandler != null)
            packetHandler.unregister();
    }

    private void onAnvilPacketReceive(PacketData data) {
        var callback = callbacks.get(data.player());
        if (callback != null)
            callback.run(data.translations());
    }

    public CompletableFuture<CheckData> probe(Player p, List<String> checks) {
        if (checks == null || checks.isEmpty()) {
            return CompletableFuture.completedFuture(new CheckData(CheckResult.SUCCESS, Map.of()));
        }

        var callback = new CompletableFuture<CheckData>();

        List<String> remainingChecks = new ArrayList<>(checks);

        List<String> currentTranslations = new ArrayList<>();

        Map<String, String> resolved = new HashMap<>();

        Runnable timeoutCallback = () -> {
            callbacks.remove(p);
            timeouts.remove(p);
            packetHandler.closeAnvil(p);
            callback.complete(new CheckData(CheckResult.TIMEOUT, resolved));
        };

        Callback<List<String>> packetCallback = (List<String> translations) -> {
            var timeout = timeouts.remove(p);
            if (timeout != null) timeout.cancel();
            check(translations, currentTranslations, resolved);
            currentTranslations.clear();
            packetHandler.closeAnvil(p);
            if (!remainingChecks.isEmpty()) {
                timeouts.put(p, NMinimapIrisBlocker.getInstance().getScheduler().async(timeoutCallback, 40));
                openAnvilEditor(p, remainingChecks, currentTranslations);
                return;
            }

            callbacks.remove(p);

            if (checks.stream().anyMatch(resolved::containsKey)) {
                callback.complete(new CheckData(CheckResult.HAVE_RESTRICTED, resolved));
                return;
            }

            callback.complete(new CheckData(CheckResult.SUCCESS, resolved));
        };

        timeouts.put(p, NMinimapIrisBlocker.getInstance().getScheduler().async(timeoutCallback, 20));

        callbacks.put(p, packetCallback);

        openAnvilEditor(p, remainingChecks, currentTranslations);
        return callback;
    }

    private static void check(List<String> translations, List<String> currentTranslations, Map<String, String> resolved) {
        if (translations.isEmpty() || currentTranslations.isEmpty())
            return;

        String translation = translations.get(0);
        String current = currentTranslations.get(0);
        if (!translation.equalsIgnoreCase(current)) {
            resolved.put(current, translation);
        }
    }

    private void openAnvilEditor(Player p, List<String> remainingChecks, List<String> currentTranslations) {
        String s = remainingChecks.remove(0);
        currentTranslations.add(s);

        packetHandler.openAnvil(p, s);
    }
}
