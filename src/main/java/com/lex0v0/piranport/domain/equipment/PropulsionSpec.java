package com.lex0v0.piranport.domain.equipment;

// 动力设备扩展参数：承载变身巡航/待机/冲刺燃油消耗倍率（如 0.92 表示节油 8%）。
public record PropulsionSpec(double fuelConsumptionMultiplier) {
    public static final PropulsionSpec DEFAULT = new PropulsionSpec(1.0);

    public PropulsionSpec {
        if (!Double.isFinite(fuelConsumptionMultiplier)
                || fuelConsumptionMultiplier < 0.50 || fuelConsumptionMultiplier > 2.00) {
            throw new IllegalArgumentException("Invalid fuelConsumptionMultiplier: " + fuelConsumptionMultiplier);
        }
    }
}
