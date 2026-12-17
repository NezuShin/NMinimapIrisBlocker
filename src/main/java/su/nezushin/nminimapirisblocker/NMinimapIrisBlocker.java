package su.nezushin.nminimapirisblocker;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;
import su.nezushin.nminimapirisblocker.api.ProbeCause;
import su.nezushin.nminimapirisblocker.api.RestrictionChangeCause;
import su.nezushin.nminimapirisblocker.api.events.AsyncPlayerCheckDoneEvent;
import su.nezushin.nminimapirisblocker.api.events.PlayerRestrictionsChangeEvent;
import su.nezushin.nminimapirisblocker.bstats.Metrics;
import su.nezushin.nminimapirisblocker.checker.CheckResult;
import su.nezushin.nminimapirisblocker.checker.SignChecker;
import su.nezushin.nminimapirisblocker.checker.records.CheckData;
import su.nezushin.nminimapirisblocker.cmd.MibCommand;
import su.nezushin.nminimapirisblocker.listeners.CommandListener;
import su.nezushin.nminimapirisblocker.listeners.JoinQuitListener;
import su.nezushin.nminimapirisblocker.listeners.NMinimapRenderListener;
import su.nezushin.nminimapirisblocker.restrictions.ClientBrandTracker;
import su.nezushin.nminimapirisblocker.restrictions.RestrictionRule;
import su.nezushin.nminimapirisblocker.restrictions.RuleEvaluation;
import su.nezushin.nminimapirisblocker.util.Scheduler;
import su.nezushin.nminimapirisblocker.util.SchedulerUtil;
import su.nezushin.nminimapirisblocker.util.config.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class NMinimapIrisBlocker extends JavaPlugin {

    private static NMinimapIrisBlocker instance;

    private SignChecker checker;

    private Scheduler scheduler;

    private final ClientBrandTracker brandTracker = new ClientBrandTracker(this::onBrandReceived);

    private final Set<Player> blockedPlayers = ConcurrentHashMap.newKeySet();

    private final Map<Player, Map<String, String>> resolvedTranslations = new ConcurrentHashMap<>();

    private final Map<Player, Set<String>> probedTranslations = new ConcurrentHashMap<>();

    private final Map<Player, List<RuleEvaluation>> ruleEvaluations = new ConcurrentHashMap<>();

    private final Map<Player, List<RestrictionRule>> activeRestrictions = new ConcurrentHashMap<>();

    private record ProbeOutcome(Map<String, String> resolved, Set<String> probed, boolean timedOut) {
    }

    @Override
    public void onEnable() {
        instance = this;

        int pluginId = 32589;
        Metrics metrics = new Metrics(this, pluginId);
        load();
    }

    @Override
    public void onDisable() {
        unload();
        brandTracker.clear();
        blockedPlayers.clear();
        activeRestrictions.clear();
        ruleEvaluations.clear();
        resolvedTranslations.clear();
        probedTranslations.clear();
    }

    public void unload() {
        HandlerList.unregisterAll(this);
        if (scheduler != null)
            scheduler.cancelAllTasks();
        if (checker != null)
            checker.unregister();
        brandTracker.unregister(this);
    }

    public void load() {
        scheduler = SchedulerUtil.createScheduler();

        getCommand("mib").setExecutor(new MibCommand());
        Config.init();

        brandTracker.register(this);

        checker = new SignChecker();

        if (!checker.register(brandTracker)) {
            this.getLogger().severe("This plugin requires PacketEvents installed on server." +
                    " Please download PacketEvents from https://www.spigotmc.org/resources/packetevents-api.80279/");
            setEnabled(false);
            return;
        }

        if (Bukkit.getPluginManager().isPluginEnabled("NMinimap")) {
            Bukkit.getPluginManager().registerEvents(new NMinimapRenderListener(), getInstance());
        }
        Bukkit.getPluginManager().registerEvents(new JoinQuitListener(), getInstance());
        Bukkit.getPluginManager().registerEvents(new CommandListener(), getInstance());

        // Re-evaluate already-online players (e.g. after /mib reload)
        for (Player player : Bukkit.getOnlinePlayers()) {
            reEvaluatePlayer(player, false, false, RestrictionChangeCause.RELOAD);
        }
    }

    public void reload() {
        unload();
        load();
    }

    private void onBrandReceived(UUID uuid) {
        if (!Config.hasBrandRules()) {
            return;
        }
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) {
            reEvaluatePlayer(player, true, true, RestrictionChangeCause.BRAND_RECEIVED);
        }
    }

    /**
     * Check if player has restricted mods or clients
     *
     * @param p player
     */
    public CompletableFuture<CheckData> probe(Player p, ProbeCause cause) {
        var future = new CompletableFuture<CheckData>();

        String brand = brandTracker.getBrand(p);
        var channels = p.getListeningPluginChannels();

        // Phase 1: probe detection translations for rules not already matched by brand or channel
        LinkedHashSet<String> detectTranslations = new LinkedHashSet<>();
        for (RestrictionRule rule : Config.restrictions) {
            if (rule.detect().matchBrand(brand) != null || rule.detect().matchChannel(channels) != null) {
                continue;
            }
            detectTranslations.addAll(rule.detect().translations());
        }

        CompletableFuture<CheckData> phase1 = detectTranslations.isEmpty()
                ? CompletableFuture.completedFuture(new CheckData(CheckResult.SUCCESS, Map.of()))
                : checker.probe(p, new ArrayList<>(detectTranslations));

        phase1.thenCompose(phase1Data -> {
            Map<String, String> allResolved = new LinkedHashMap<>(phase1Data.resolved());
            Set<String> allProbed = new LinkedHashSet<>(detectTranslations);
            boolean phase1TimedOut = phase1Data.result() == CheckResult.TIMEOUT;

            if (phase1TimedOut || !p.isOnline()) {
                return CompletableFuture.completedFuture(new ProbeOutcome(allResolved, allProbed, phase1TimedOut));
            }

            // Phase 2: lazily probe neutralizer translations only for detected, not-yet-neutralized rules
            String currentBrand = brandTracker.getBrand(p);
            var currentChannels = p.getListeningPluginChannels();
            LinkedHashSet<String> neutralizerTranslations = new LinkedHashSet<>();
            for (RestrictionRule rule : Config.restrictions) {
                RuleEvaluation eval = rule.evaluate(allResolved, currentChannels, currentBrand);
                if (eval.isActive() && rule.neutralizedBy().hasTranslations()) {
                    for (String key : rule.neutralizedBy().translations()) {
                        if (!allProbed.contains(key)) {
                            neutralizerTranslations.add(key);
                        }
                    }
                }
            }

            if (neutralizerTranslations.isEmpty()) {
                return CompletableFuture.completedFuture(new ProbeOutcome(allResolved, allProbed, false));
            }

            allProbed.addAll(neutralizerTranslations);
            return checker.probe(p, new ArrayList<>(neutralizerTranslations))
                    .thenApply(phase2Data -> {
                        allResolved.putAll(phase2Data.resolved());
                        return new ProbeOutcome(allResolved, allProbed, phase2Data.result() == CheckResult.TIMEOUT);
                    });
        }).thenAccept(outcome -> {
            Runnable finish = () -> {
                try {
                    Map<String, String> allResolved = outcome.resolved();
                    if (p.isOnline()) {
                        resolvedTranslations.put(p, new ConcurrentHashMap<>(allResolved));
                        Set<String> trackedProbed = ConcurrentHashMap.newKeySet();
                        trackedProbed.addAll(outcome.probed());
                        probedTranslations.put(p, trackedProbed);
                    }

                    List<RuleEvaluation> evaluations = evaluateAndApply(p, allResolved, RestrictionChangeCause.PROBE);
                    List<RuleEvaluation> active = evaluations.stream().filter(RuleEvaluation::isActive).toList();
                    List<RuleEvaluation> neutralized = evaluations.stream().filter(RuleEvaluation::isNeutralized).toList();

                    CheckResult finalResult;
                    if (!active.isEmpty()) {
                        finalResult = CheckResult.HAVE_RESTRICTED;
                    } else if (outcome.timedOut()) {
                        finalResult = CheckResult.TIMEOUT;
                    } else {
                        finalResult = CheckResult.SUCCESS;
                    }

                    String currentBrand = brandTracker.getBrand(p);
                    CheckData checkData = new CheckData(finalResult, allResolved, currentBrand, evaluations);

                    getLogger().info("Check done for " + p.getName() + ": " + finalResult);
                    if (Config.logResolvedTranslations && !allResolved.isEmpty()) {
                        getLogger().info(p.getName() + "'s resolved translations: " +
                                allResolved.entrySet().stream()
                                        .map(i -> i.getKey() + "=" + i.getValue())
                                        .reduce("", (first, second) ->
                                                first + "\n" + second));
                    }
                    for (RuleEvaluation eval : neutralized) {
                        getLogger().info(p.getName() + " matched rule '" + eval.rule().id()
                                + "' (" + eval.detectedBy() + "), neutralized by " + eval.neutralizedBy());
                    }
                    for (RuleEvaluation eval : active) {
                        getLogger().info(p.getName() + " restricted by rule '" + eval.rule().id()
                                + "' (" + eval.detectedBy() + ")"
                                + (p.hasPermission("nminimap.skip-check") ? " [skipped by permission]" : ""));
                    }

                    Bukkit.getPluginManager().callEvent(new AsyncPlayerCheckDoneEvent(p, checkData, cause));
                    future.complete(checkData);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    future.completeExceptionally(ex);
                }
            };

            if (Bukkit.isPrimaryThread()) {
                scheduler.async(finish, 0);
            } else {
                finish.run();
            }
        });

        return future;
    }

    /**
     * Re-evaluates rules for a player using their current brand, listening channels, and cached translations.
     * If probeMissingNeutralizers is true and a newly active rule defines neutralizer translations
     * that have not been probed yet, probes them lazily.
     */
    public void reEvaluatePlayer(
            Player p,
            boolean logChanges,
            boolean probeMissingNeutralizers,
            RestrictionChangeCause cause
    ) {
        if (p == null || !p.isOnline()) {
            return;
        }
        Map<String, String> resolved = resolvedTranslations.getOrDefault(p, Map.of());
        Set<String> previouslyActiveIds = new LinkedHashSet<>();
        for (RestrictionRule rule : getActiveRestrictions(p)) {
            previouslyActiveIds.add(rule.id());
        }

        List<RuleEvaluation> evaluations = evaluateAndApply(p, resolved, cause);

        if (logChanges) {
            for (RuleEvaluation eval : evaluations) {
                String id = eval.rule().id();
                if (eval.isNeutralized() && previouslyActiveIds.contains(id)) {
                    getLogger().info(p.getName() + " restriction '" + id + "' neutralized by " + eval.neutralizedBy());
                } else if (eval.isActive() && !previouslyActiveIds.contains(id)) {
                    getLogger().info(p.getName() + " restricted by rule '" + id + "' (" + eval.detectedBy() + ")"
                            + (p.hasPermission("nminimap.skip-check") ? " [skipped by permission]" : ""));
                }
            }
        }

        // If any active rule has unprobed neutralizer translations, probe them lazily
        if (probeMissingNeutralizers && checker != null && !checker.isProbing(p)) {
            Set<String> alreadyProbed = probedTranslations.getOrDefault(p, Set.of());
            LinkedHashSet<String> missingNeutralizers = new LinkedHashSet<>();
            for (RuleEvaluation eval : evaluations) {
                if (eval.isActive() && eval.rule().neutralizedBy().hasTranslations()) {
                    for (String key : eval.rule().neutralizedBy().translations()) {
                        if (!alreadyProbed.contains(key) && !resolved.containsKey(key)) {
                            missingNeutralizers.add(key);
                        }
                    }
                }
            }
            if (!missingNeutralizers.isEmpty()) {
                probedTranslations.computeIfAbsent(p, k -> ConcurrentHashMap.newKeySet()).addAll(missingNeutralizers);
                checker.probe(p, new ArrayList<>(missingNeutralizers)).thenAccept(extra -> {
                    if (!p.isOnline() || extra.resolved().isEmpty()) {
                        return;
                    }
                    resolvedTranslations.computeIfAbsent(p, k -> new ConcurrentHashMap<>()).putAll(extra.resolved());
                    reEvaluatePlayer(p, true, false, RestrictionChangeCause.PROBE);
                });
            }
        }
    }

    private List<RuleEvaluation> evaluateAndApply(Player p, Map<String, String> resolved, RestrictionChangeCause cause) {
        String brand = brandTracker.getBrand(p);
        var channels = p.getListeningPluginChannels();

        List<RestrictionRule> previousActive = getActiveRestrictions(p);

        List<RuleEvaluation> evaluations = new ArrayList<>();
        List<RestrictionRule> detectedActive = new ArrayList<>();

        for (RestrictionRule rule : Config.restrictions) {
            RuleEvaluation eval = rule.evaluate(resolved, channels, brand);
            if (eval.isDetected()) {
                evaluations.add(eval);
                if (eval.isActive()) {
                    detectedActive.add(rule);
                }
            }
        }

        List<RuleEvaluation> immutableEvaluations = List.copyOf(evaluations);
        List<RestrictionRule> effectiveActive = (!detectedActive.isEmpty() && !p.hasPermission("nminimap.skip-check"))
                ? List.copyOf(detectedActive)
                : List.of();

        if (p.isOnline()) {
            ruleEvaluations.put(p, immutableEvaluations);
            if (!effectiveActive.isEmpty()) {
                activeRestrictions.put(p, effectiveActive);
                blockedPlayers.add(p);
            } else {
                activeRestrictions.remove(p);
                blockedPlayers.remove(p);
            }

            List<String> prevIds = previousActive.stream().map(RestrictionRule::id).toList();
            List<String> nextIds = effectiveActive.stream().map(RestrictionRule::id).toList();
            if (!prevIds.equals(nextIds)) {
                Bukkit.getPluginManager().callEvent(new PlayerRestrictionsChangeEvent(
                        p, previousActive, effectiveActive, immutableEvaluations, cause));
            }
        }
        return immutableEvaluations;
    }

    public void clearPlayer(Player p) {
        blockedPlayers.remove(p);
        activeRestrictions.remove(p);
        ruleEvaluations.remove(p);
        resolvedTranslations.remove(p);
        probedTranslations.remove(p);
        brandTracker.clearPlayer(p);
        if (checker != null) {
            checker.clearPlayer(p);
        }
    }

    /**
     * Get first plugin channel from bypass-channels / neutralizer channels the player listens on
     *
     * @param p player
     * @return channel or null
     */
    public String getBypassChannel(Player p) {
        return p.getListeningPluginChannels().stream()
                .filter(Config.bypassChannels::contains)
                .findFirst().orElse(null);
    }

    public boolean isRestricted(Player p) {
        return p != null && !getActiveRestrictions(p).isEmpty();
    }

    public boolean isRestrictedBy(Player p, String ruleId) {
        if (p == null || ruleId == null) {
            return false;
        }
        for (RestrictionRule rule : getActiveRestrictions(p)) {
            if (rule.id().equalsIgnoreCase(ruleId)) {
                return true;
            }
        }
        return false;
    }

    public List<RestrictionRule> getActiveRestrictions(Player p) {
        return p == null ? List.of() : activeRestrictions.getOrDefault(p, List.of());
    }

    public List<RuleEvaluation> getRuleEvaluations(Player p) {
        return p == null ? List.of() : ruleEvaluations.getOrDefault(p, List.of());
    }

    public List<RestrictionRule> getConfiguredRestrictions() {
        return Collections.unmodifiableList(Config.restrictions);
    }

    public String getClientBrand(Player p) {
        return brandTracker.getBrand(p);
    }

    public static NMinimapIrisBlocker getInstance() {
        return instance;
    }

    public Set<Player> getBlockedPlayers() {
        return blockedPlayers;
    }

    public SignChecker getChecker() {
        return checker;
    }

    public Scheduler getScheduler() {
        return scheduler;
    }
}
