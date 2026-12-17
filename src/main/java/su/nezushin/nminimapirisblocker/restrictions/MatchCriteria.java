package su.nezushin.nminimapirisblocker.restrictions;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class MatchCriteria {

    public static final MatchCriteria EMPTY = new MatchCriteria(List.of(), List.of(), List.of());

    private final List<String> translations;
    private final List<String> channels;
    private final List<String> brands;
    private final List<Pattern> brandPatterns;

    public MatchCriteria(List<String> translations, List<String> channels, List<String> brands) {
        this.translations = translations == null ? List.of() : List.copyOf(translations);
        this.channels = channels == null ? List.of() : List.copyOf(channels);
        this.brands = brands == null ? List.of() : List.copyOf(brands);
        this.brandPatterns = this.brands.stream()
                .map(MatchCriteria::compileWildcard)
                .toList();
    }

    public static MatchCriteria fromSection(ConfigurationSection section) {
        if (section == null) {
            return EMPTY;
        }
        return new MatchCriteria(
                section.getStringList("translations"),
                section.getStringList("channels"),
                section.getStringList("brands")
        );
    }

    public List<String> translations() {
        return translations;
    }

    public List<String> channels() {
        return channels;
    }

    public List<String> brands() {
        return brands;
    }

    public boolean isEmpty() {
        return translations.isEmpty() && channels.isEmpty() && brands.isEmpty();
    }

    public boolean hasTranslations() {
        return !translations.isEmpty();
    }

    public boolean hasChannels() {
        return !channels.isEmpty();
    }

    public boolean hasBrands() {
        return !brands.isEmpty();
    }

    public String matchTranslation(Map<String, String> resolvedTranslations) {
        if (resolvedTranslations == null || resolvedTranslations.isEmpty() || translations.isEmpty()) {
            return null;
        }
        for (String key : translations) {
            if (resolvedTranslations.containsKey(key)) {
                return key;
            }
        }
        return null;
    }

    public String matchChannel(Collection<String> playerChannels) {
        if (playerChannels == null || playerChannels.isEmpty() || channels.isEmpty()) {
            return null;
        }
        for (String channel : channels) {
            if (playerChannels.contains(channel)) {
                return channel;
            }
        }
        return null;
    }

    public String matchBrand(String playerBrand) {
        if (playerBrand == null || playerBrand.isEmpty() || brandPatterns.isEmpty()) {
            return null;
        }
        for (int i = 0; i < brandPatterns.size(); i++) {
            if (brandPatterns.get(i).matcher(playerBrand).matches()) {
                return playerBrand;
            }
        }
        return null;
    }

    public String matchAny(Map<String, String> resolvedTranslations, Collection<String> playerChannels, String playerBrand) {
        String brand = matchBrand(playerBrand);
        if (brand != null) {
            return "brand:" + brand;
        }
        String channel = matchChannel(playerChannels);
        if (channel != null) {
            return "channel:" + channel;
        }
        String translation = matchTranslation(resolvedTranslations);
        if (translation != null) {
            return "translation:" + translation;
        }
        return null;
    }

    public static Pattern compileWildcard(String pattern) {
        StringBuilder sb = new StringBuilder("^");
        String[] parts = pattern.split("\\*", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                sb.append(".*");
            }
            if (!parts[i].isEmpty()) {
                sb.append(Pattern.quote(parts[i]));
            }
        }
        sb.append("$");
        return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    }
}
