package com.lex0v0.piranport.attachment;

import com.lex0v0.piranport.domain.rigging.RiggingMountLayout;
import com.lex0v0.piranport.domain.rigging.RiggingMountSlot;
import com.lex0v0.piranport.domain.ship.ShipDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// 双端共享纯数学炮口坐标解析器：基于玩家位置、躯干朝向、挂点机械限位与视线方向计算世界炮口，严禁读取客户端渲染骨骼。
public final class MuzzleResolver {
    private static final double CROUCH_Y_OFFSET = -0.25;

    public record MuzzlePose(Vec3 worldPos, Vec3 aimDirection, boolean withinTraverseLimits) {}

    private MuzzleResolver() {}

    public static MuzzlePose resolve(Player player, @Nullable ShipDefinition ship, int weaponSlot, float partialTick) {
        float clampedTick = Mth.clamp(partialTick, 0.0F, 1.0F);
        Vec3 aim = player.getViewVector(clampedTick).normalize();
        Vec3 basePos = player.getPosition(clampedTick);
        float bodyYawDeg = Mth.rotLerp(clampedTick, player.yBodyRotO, player.yBodyRot);
        var slotOpt = RiggingMountLayout.slotFor(ship, weaponSlot);
        if (slotOpt.isEmpty()) {
            Vec3 fallbackOrigin = player.getEyePosition(clampedTick).add(aim.scale(0.5));
            return new MuzzlePose(fallbackOrigin, aim, true);
        }
        return resolveFromValues(basePos, bodyYawDeg, player.isCrouching(), aim, slotOpt.get());
    }

    // 纯数值重载：按挂点机械偏航/俯仰限位钳制炮口朝向，确保服务端炮口与客户端视觉炮塔指向严格一致。
    public static MuzzlePose resolveFromValues(Vec3 playerPos, float bodyYawDeg, boolean crouching,
                                               Vec3 aimDirection, RiggingMountSlot slot) {
        Vec3 aim = aimDirection.lengthSqr() > 1.0E-8 ? aimDirection.normalize() : new Vec3(0.0, 0.0, 1.0);
        // Minecraft 实体 yaw=0 面朝 +Z，向左旋转角度减小：forward=(-sin, 0, cos)，left=(cos, 0, sin)。
        float worldAimYaw = (float) Math.toDegrees(Math.atan2(-aim.x, aim.z));
        float worldAimPitch = (float) Math.toDegrees(-Math.asin(Mth.clamp(aim.y, -1.0, 1.0)));
        float relYaw = Mth.wrapDegrees(worldAimYaw - bodyYawDeg);
        float clampedRelYaw = slot.clampYaw(relYaw);
        float clampedPitch = slot.clampPitch(worldAimPitch);
        boolean withinLimits = Math.abs(clampedRelYaw - relYaw) <= 1.0E-3F
                && Math.abs(clampedPitch - worldAimPitch) <= 1.0E-3F;

        float effectiveYawRad = (bodyYawDeg + clampedRelYaw) * Mth.DEG_TO_RAD;
        float effectivePitchRad = clampedPitch * Mth.DEG_TO_RAD;
        double cosPitch = Math.cos(effectivePitchRad);
        Vec3 effectiveDir = new Vec3(
                -Math.sin(effectiveYawRad) * cosPitch,
                -Math.sin(effectivePitchRad),
                Math.cos(effectiveYawRad) * cosPitch).normalize();

        double bodyRad = bodyYawDeg * Mth.DEG_TO_RAD;
        double sin = Math.sin(bodyRad);
        double cos = Math.cos(bodyRad);
        double worldDx = slot.offsetX() * cos - slot.offsetZ() * sin;
        double worldDz = slot.offsetX() * sin + slot.offsetZ() * cos;
        double worldDy = slot.offsetY() + (crouching ? CROUCH_Y_OFFSET : 0.0);
        Vec3 mountPos = playerPos.add(worldDx, worldDy, worldDz);
        Vec3 muzzlePos = mountPos.add(effectiveDir.scale(slot.barrelLength()));
        return new MuzzlePose(muzzlePos, effectiveDir, withinLimits);
    }
}
