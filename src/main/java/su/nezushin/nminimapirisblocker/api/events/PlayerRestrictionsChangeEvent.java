package su.nezushin.nminimapirisblocker.api.events;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import su.nezushin.nminimapirisblocker.api.RestrictionChangeCause;
import su.nezushin.nminimapirisblocker.restrictions.RestrictionRule;
import su.nezushin.nminimapirisblocker.restrictions.RuleEvaluation;

import java.util.List;

/**
 * Fired whenever a player's effective active restrictions change
 * (for example after a probe completes, a channel registers late,
 * a client brand arrives, or the plugin reloads).
 */
public class PlayerRestrictionsChangeEvent extends Event {

    private static final HandlerList handlerList = new HandlerList();

    private final Player player;
    private final List<RestrictionRule> previousRestrictions;
    private final List<RestrictionRule> activeRestrictions;
    private final List<RuleEvaluation> evaluations;
    private final RestrictionChangeCause cause;

    public PlayerRestrictionsChangeEvent(
            @NotNull Player player,
            @NotNull List<RestrictionRule> previousRestrictions,
            @NotNull List<RestrictionRule> activeRestrictions,
            @NotNull List<RuleEvaluation> evaluations,
            @NotNull RestrictionChangeCause cause
    ) {
        super(Bukkit.getServer() != null && !Bukkit.isPrimaryThread());
        this.player = player;
        this.previousRestrictions = List.copyOf(previousRestrictions);
        this.activeRestrictions = List.copyOf(activeRestrictions);
        this.evaluations = List.copyOf(evaluations);
        this.cause = cause;
    }

    public @NotNull Player getPlayer() {
        return player;
    }

    public @NotNull List<RestrictionRule> getPreviousRestrictions() {
        return previousRestrictions;
    }

    public @NotNull List<RestrictionRule> getActiveRestrictions() {
        return activeRestrictions;
    }

    public @NotNull List<RuleEvaluation> getEvaluations() {
        return evaluations;
    }

    public boolean isRestricted() {
        return !activeRestrictions.isEmpty();
    }

    public @NotNull RestrictionChangeCause getCause() {
        return cause;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlerList;
    }

    public static HandlerList getHandlerList() {
        return handlerList;
    }
}
