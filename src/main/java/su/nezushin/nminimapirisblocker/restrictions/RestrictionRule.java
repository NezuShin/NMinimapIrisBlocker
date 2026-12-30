package su.nezushin.nminimapirisblocker.restrictions;

import org.bukkit.command.CommandSender;
import su.nezushin.nminimapirisblocker.util.config.Message;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class RestrictionRule {

    private final String id;
    private final boolean enabled;
    private final MatchCriteria detect;
    private final MatchCriteria neutralizedBy;
    private final List<String> blockedCommands;
    private final List<String> message;

    public RestrictionRule(
            String id,
            MatchCriteria detect,
            MatchCriteria neutralizedBy,
            List<String> blockedCommands,
            List<String> message
    ) {
        this(id, true, detect, neutralizedBy, blockedCommands, message);
    }

    public RestrictionRule(
            String id,
            boolean enabled,
            MatchCriteria detect,
            MatchCriteria neutralizedBy,
            List<String> blockedCommands,
            List<String> message
    ) {
        this.id = id;
        this.enabled = enabled;
        this.detect = detect == null ? MatchCriteria.EMPTY : detect;
        this.neutralizedBy = neutralizedBy == null ? MatchCriteria.EMPTY : neutralizedBy;
        this.blockedCommands = blockedCommands == null
                ? List.of()
                : blockedCommands.stream().map(cmd -> cmd.toLowerCase(Locale.ROOT)).toList();
        this.message = message == null ? List.of() : List.copyOf(message);
    }

    public String id() {
        return id;
    }

    public boolean enabled() {
        return enabled;
    }

    public MatchCriteria detect() {
        return detect;
    }

    public MatchCriteria neutralizedBy() {
        return neutralizedBy;
    }

    public List<String> blockedCommands() {
        return blockedCommands;
    }

    public List<String> message() {
        return message;
    }

    public boolean blocksCommand(String commandName) {
        if (commandName == null) {
            return false;
        }
        return blockedCommands.contains(commandName.toLowerCase(Locale.ROOT));
    }

    public void sendBlockedMessage(CommandSender sender) {
        if (!message.isEmpty()) {
            new Message.Sender(message).send(sender);
        } else {
            Message.delete_mods_to_access_the_command.send(sender);
        }
    }

    public RuleEvaluation evaluate(
            Map<String, String> resolvedTranslations,
            Collection<String> playerChannels,
            String playerBrand
    ) {
        String detected = detect.matchAny(resolvedTranslations, playerChannels, playerBrand);
        if (detected == null) {
            return new RuleEvaluation(this, null, null);
        }
        String neutralized = neutralizedBy.matchAny(resolvedTranslations, playerChannels, playerBrand);
        return new RuleEvaluation(this, detected, neutralized);
    }
}
