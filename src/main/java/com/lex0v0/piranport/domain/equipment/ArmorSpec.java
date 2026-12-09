package com.lex0v0.piranport.domain.equipment;

// 可选装甲扩展参数：覆写按 ArmorClass 推导的默认韧性、抗冲击点数与防雷进水减时比例。
public record ArmorSpec(double toughness, double impactPoints, double floodingDurationReduction) {
    public ArmorSpec {
        if (!Double.isFinite(toughness) || toughness < 0.0
                || !Double.isFinite(impactPoints) || impactPoints < 0.0
                || !Double.isFinite(floodingDurationReduction)
                || floodingDurationReduction < 0.0 || floodingDurationReduction > 0.90) {
            throw new IllegalArgumentException("Invalid ArmorSpec: " + toughness + "/" + impactPoints + "/" + floodingDurationReduction);
        }
    }
}
