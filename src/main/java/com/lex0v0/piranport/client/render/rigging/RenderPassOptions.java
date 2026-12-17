package com.lex0v0.piranport.client.render.rigging;

import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;

// 单次舰装渲染通道的不可变选项：承载透明度、游泳水平补偿、局部隐骨白名单与槽位过滤，绝不污染共享模型。
public record RenderPassOptions(
        float alpha,
        @Nullable Matrix3f deckLeveling,
        float swimAmount,
        Set<String> hiddenBoneCubes,
        Set<Integer> hiddenWeaponSlots,
        Set<String> hiddenSubtrees,
        boolean applyBreathBob,
        boolean applyCruiseTilt,
        boolean firstPersonPass) {

    public static final RenderPassOptions GUI_PREVIEW = new RenderPassOptions(
            1.0F, null, 0.0F, Set.of(), Set.of(), Set.of(), true, false, false);

    public RenderPassOptions {
        hiddenBoneCubes = Set.copyOf(hiddenBoneCubes);
        hiddenWeaponSlots = Set.copyOf(hiddenWeaponSlots);
        hiddenSubtrees = Set.copyOf(hiddenSubtrees);
    }

    public static RenderPassOptions worldThirdPerson(float alpha, @Nullable Matrix3f deckLeveling, float swimAmount) {
        return new RenderPassOptions(alpha, deckLeveling, swimAmount, Set.of(), Set.of(), Set.of(), true, true, false);
    }

    public static RenderPassOptions firstPerson(float alpha, Set<String> hiddenBoneCubes, Set<Integer> hiddenWeaponSlots,
                                               Set<String> hiddenSubtrees) {
        return new RenderPassOptions(alpha, null, 0.0F, hiddenBoneCubes, hiddenWeaponSlots, hiddenSubtrees, false, false, true);
    }
}
