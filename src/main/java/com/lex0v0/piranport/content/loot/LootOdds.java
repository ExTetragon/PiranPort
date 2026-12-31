package com.lex0v0.piranport.content.loot;

// 概率只用于预览。NaN 表示结果依赖运行时条件，0 表示不会出现。
final class LootOdds {
    private LootOdds() {}

    // 固定次数或均匀整数次数。用等比数列求未命中的期望，不按数据包的次数上限循环。
    static double atLeastOnce(double chance, int min, int max) {
        if (max <= 0 || chance == 0) return 0;
        if (min == 1 && max == 1) return chance;
        if (chance >= 1) return min > 0 ? 1 : 1 - 1.0 / (max + 1.0);
        double logMiss = Math.log1p(-chance);
        if (min == max) return -Math.expm1(min * logMiss);
        double count = max - (double) min + 1;
        double miss = Math.exp(min * logMiss) * -Math.expm1(count * logMiss) / (chance * count);
        return Math.clamp(1 - miss, 0, 1);
    }

    // 每次抽取先筛选满足条件的条目，再按剩余总权重选择。空条目和其他模组的物品同样占权重。
    static double[] shares(double[] weights, double[] eligible) {
        int conditional = 0;
        for (double p : eligible) if (p != 0 && p != 1) conditional++;
        double[] result = new double[weights.length];
        if (conditional > 8 || java.util.Arrays.stream(eligible).anyMatch(Double::isNaN)) {
            for (int i = 0; i < weights.length; i++) {
                if (weights[i] > 0 && eligible[i] != 0) result[i] = Double.NaN;
            }
            return result;
        }
        double[] active = new double[weights.length];
        for (int mask = 0; mask < (1 << conditional); mask++) {
            double probability = 1, total = 0;
            int bit = 1;
            for (int i = 0; i < weights.length; i++) {
                double p = eligible[i];
                active[i] = weights[i];
                if (p == 0) active[i] = 0;
                else if (p != 1) {
                    boolean include = (mask & bit) != 0;
                    bit <<= 1;
                    probability *= include ? p : 1 - p;
                    if (!include) active[i] = 0;
                }
                total += active[i];
            }
            if (total == 0) continue;
            for (int i = 0; i < weights.length; i++) {
                result[i] += probability * active[i] / total;
            }
        }
        return result;
    }
}
