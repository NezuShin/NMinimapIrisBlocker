package su.nezushin.nminimapirisblocker.checker.records;

import org.jetbrains.annotations.Nullable;
import su.nezushin.nminimapirisblocker.checker.CheckResult;
import su.nezushin.nminimapirisblocker.restrictions.RuleEvaluation;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class CheckData {

    private final CheckResult result;
    private final Map<String, String> resolved;
    private final @Nullable String clientBrand;
    private final List<RuleEvaluation> evaluations;

    public CheckData(CheckResult result, Map<String, String> resolved) {
        this(result, resolved, null, List.of());
    }

    public CheckData(
            CheckResult result,
            Map<String, String> resolved,
            @Nullable String clientBrand,
            List<RuleEvaluation> evaluations
    ) {
        this.result = result;
        this.resolved = resolved == null ? Map.of() : Map.copyOf(resolved);
        this.clientBrand = clientBrand;
        this.evaluations = evaluations == null ? List.of() : List.copyOf(evaluations);
    }

    public CheckResult result() {
        return result;
    }

    public Map<String, String> resolved() {
        return resolved;
    }

    public @Nullable String clientBrand() {
        return clientBrand;
    }

    public List<RuleEvaluation> evaluations() {
        return evaluations;
    }

    public List<RuleEvaluation> activeRestrictions() {
        return evaluations.stream().filter(RuleEvaluation::isActive).toList();
    }

    public List<RuleEvaluation> neutralizedRestrictions() {
        return evaluations.stream().filter(RuleEvaluation::isNeutralized).toList();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CheckData that)) return false;
        return result == that.result
                && Objects.equals(resolved, that.resolved)
                && Objects.equals(clientBrand, that.clientBrand)
                && Objects.equals(evaluations, that.evaluations);
    }

    @Override
    public int hashCode() {
        return Objects.hash(result, resolved, clientBrand, evaluations);
    }

    @Override
    public String toString() {
        return "CheckData[" +
                "result=" + result +
                ", resolved=" + resolved +
                ", clientBrand=" + clientBrand +
                ", evaluations=" + evaluations +
                ']';
    }
}
