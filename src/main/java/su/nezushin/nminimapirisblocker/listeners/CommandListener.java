package su.nezushin.nminimapirisblocker.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import su.nezushin.nminimapirisblocker.NMinimapIrisBlocker;
import su.nezushin.nminimapirisblocker.restrictions.RestrictionRule;

import java.util.List;
import java.util.Locale;

public class CommandListener implements Listener {

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        var p = e.getPlayer();
        List<RestrictionRule> activeRules = NMinimapIrisBlocker.getInstance().getActiveRestrictions(p);
        if (activeRules.isEmpty())
            return;

        var msg = e.getMessage();
        msg = msg.startsWith("/") ? msg.substring(1) : msg; // /command arg1 arg2 -> command arg1 arg2
        msg = msg.contains(" ") ? msg.split(" ")[0] : msg; // command arg1 arg2 -> command
        msg = msg.contains(":") ? msg.substring(msg.indexOf(":") + 1) : msg; // namespace:command -> command
        var cmd = msg.toLowerCase(Locale.ROOT);

        for (RestrictionRule rule : activeRules) {
            if (rule.blocksCommand(cmd)) {
                rule.sendBlockedMessage(p);
                e.setCancelled(true);
                return;
            }
        }
    }
}
