package su.nezushin.nminimapirisblocker.restrictions;

public record RuleEvaluation(RestrictionRule rule, String detectedBy, String neutralizedBy) {

    public boolean isDetected() {
        return detectedBy != null;
    }

    public boolean isNeutralized() {
        return detectedBy != null && neutralizedBy != null;
    }

    public boolean isActive() {
        return detectedBy != null && neutralizedBy == null;
    }
}
