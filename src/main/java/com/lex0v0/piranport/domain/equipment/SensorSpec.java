package com.lex0v0.piranport.domain.equipment;

// 雷达/声呐单件强度权重：配合降序加权边际递减 E(w) = sum(w_(i) * 2^(1-i))，单件 w=1.0 与旧版零断层等价。
public record SensorSpec(
        double rangeWeight,
        double convergeWeight,
        double secondaryRangeWeight,
        double underwaterWeight) {
    public static final SensorSpec DEFAULT_RADAR = new SensorSpec(1.0, 1.0, 1.0, 0.0);
    public static final SensorSpec DEFAULT_SONAR = new SensorSpec(0.0, 0.0, 0.0, 1.0);

    public SensorSpec {
        if (!Double.isFinite(rangeWeight) || rangeWeight < 0.0
                || !Double.isFinite(convergeWeight) || convergeWeight < 0.0
                || !Double.isFinite(secondaryRangeWeight) || secondaryRangeWeight < 0.0
                || !Double.isFinite(underwaterWeight) || underwaterWeight < 0.0) {
            throw new IllegalArgumentException("Invalid SensorSpec weights");
        }
    }

    public boolean isRadarCapable() {
        return rangeWeight > 0.0 || convergeWeight > 0.0 || secondaryRangeWeight > 0.0;
    }

    public boolean isSonarCapable() {
        return underwaterWeight > 0.0;
    }
}
