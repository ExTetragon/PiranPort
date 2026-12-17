package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.ClientConfig;
import com.lex0v0.piranport.client.ClientRiggingCache;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import software.bernie.geckolib.cache.GeckoLibCache;

// 第一人称极简舰装渲染：在世界管线 AFTER_ENTITIES 阶段绘制侧翼与武器局部，零污染隐去中轴背架并避让墙体与 FirstPersonModel。
@EventBusSubscriber(modid = PiranPort.MODID, value = Dist.CLIENT)
public final class RiggingFirstPersonRenderer {
    private static final float INVISIBLE_TEAMMATE_ALPHA = 0.15F;
    private static final float MAX_PITCH_DEG = 62.0F;
    private static final double WING_SIDE_REACH = 1.48;
    private static final double WING_FORWARD_TIP = 0.55;
    private static final double WALL_PROBE_DOWN = 0.35;

    private static long lastWallProbeTick = Long.MIN_VALUE;
    private static int lastWallProbePlayerId = -1;
    private static boolean cachedLeftBlocked;
    private static boolean cachedRightBlocked;

    private static final class Compatibility {
        private static final boolean FIRST_PERSON_MODEL_LOADED =
                ModList.get().isLoaded("firstperson") || ModList.get().isLoaded("firstpersonmod");
    }

    private RiggingFirstPersonRenderer() {}

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        if (Compatibility.FIRST_PERSON_MODEL_LOADED) return;
        if (!ClientConfig.RENDER_SELF_RIGGING.get() || !ClientConfig.RENDER_FIRST_PERSON_RIGGING.get()) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        var camera = event.getCamera();
        if (player == null || camera.getEntity() != player || camera.isDetached()) return;
        if (!mc.options.getCameraType().isFirstPerson() || mc.options.hideGui) return;
        if (!player.isAlive() || player.isSpectator() || player.isFallFlying() || player.getPose() == Pose.SLEEPING) {
            return;
        }

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (player.getSwimAmount(partialTick) > 0.05F) return;
        if (Mth.lerp(partialTick, player.xRotO, player.getXRot()) > MAX_PITCH_DEG) return;

        float alpha = 1.0F;
        if (player.isInvisible()) {
            if (player.isInvisibleTo(player)) {
                return;
            }
            alpha = INVISIBLE_TEAMMATE_ALPHA;
        }

        RiggingRenderState state = RiggingRenderState.fromAppearance(ClientRiggingCache.appearance(player.getId()));
        if (!state.visible()) return;

        RiggingAssetRegistry.HullVisualDef visual = RiggingAssetRegistry.INSTANCE.resolveAvailableHull(
                state.shipId(), state.shipType(), state.shipSize(),
                geoId -> GeckoLibCache.getBakedModels().containsKey(geoId));
        if (visual == null) return;

        RiggingAssetRegistry.FirstPersonVisualDef baseFp = visual.firstPerson();
        if (!baseFp.enabled()) return;
        RiggingAssetRegistry.FirstPersonVisualDef fp = new RiggingAssetRegistry.FirstPersonVisualDef(
                true,
                baseFp.offsetX() + ClientConfig.FIRST_PERSON_RIGGING_OFFSET_X.get().floatValue(),
                baseFp.offsetY() + ClientConfig.FIRST_PERSON_RIGGING_OFFSET_Y.get().floatValue(),
                baseFp.offsetZ() + ClientConfig.FIRST_PERSON_RIGGING_OFFSET_Z.get().floatValue(),
                Math.clamp(baseFp.scale() * ClientConfig.FIRST_PERSON_RIGGING_SCALE.get().floatValue(), 0.2F, 2.5F),
                baseFp.hiddenBones(),
                baseFp.hiddenSlots());

        Vec3 camPos = camera.getPosition();
        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float entityScale = player.getScale();
        long gameTick = player.level().getGameTime();
        if (gameTick != lastWallProbeTick || player.getId() != lastWallProbePlayerId) {
            Vec3 leftDir = leftProbeDirection(bodyYaw, visual.yawOffset());
            Vec3 bodyForward = forwardProbeDirection(bodyYaw, 0.0F);
            Vec3 wingForward = forwardProbeDirection(bodyYaw, visual.yawOffset());
            // 按翼臂外展与前伸武器真实包络探测墙体，按客户端 tick 缓存避免高刷屏每帧 8 次 clip。
            cachedLeftBlocked = isWingBlockedByWall(player, camPos, leftDir, bodyForward, wingForward, fp, entityScale);
            cachedRightBlocked = isWingBlockedByWall(player, camPos, leftDir.scale(-1.0), bodyForward, wingForward, fp, entityScale);
            lastWallProbeTick = gameTick;
            lastWallProbePlayerId = player.getId();
        }
        boolean leftBlocked = cachedLeftBlocked;
        boolean rightBlocked = cachedRightBlocked;
        if (leftBlocked && rightBlocked) return;
        Set<String> hiddenSubtrees = leftBlocked ? Set.of("arm_left") : rightBlocked ? Set.of("arm_right") : Set.of();
        RenderPassOptions options = RenderPassOptions.firstPerson(alpha, fp.hiddenBones(), fp.hiddenSlots(), hiddenSubtrees);
        RiggingAnimationState animState = RiggingAnimationManager.getOrEmpty(player.getId());
        Vec3 playerPos = new Vec3(
                Mth.lerp(partialTick, player.xOld, player.getX()),
                Mth.lerp(partialTick, player.yOld, player.getY()),
                Mth.lerp(partialTick, player.zOld, player.getZ()));
        var dispatcher = mc.getEntityRenderDispatcher();
        Vec3 renderOffset = dispatcher.getRenderer(player).getRenderOffset(player, partialTick);
        int packedLight = dispatcher.getPackedLightCoords(player, partialTick);

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        poseStack.pushPose();
        try {
            // 使用原版实体插值、潜行偏移和比例；结构件只随躯干偏航，不随视线俯仰。
            Vec3 origin = playerPos.add(renderOffset).subtract(camPos);
            poseStack.translate(origin.x, origin.y, origin.z);
            poseStack.scale(entityScale, entityScale, entityScale);
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            poseStack.scale(-1.0F, -1.0F, 1.0F);
            poseStack.translate(0.0F, -1.501F, 0.0F);

            boolean rendered = RiggingBodyRenderer.INSTANCE.renderAnchored(
                    poseStack, bufferSource, packedLight, partialTick,
                    player, state, animState, visual, options,
                    fp.offsetX(), fp.offsetY(), fp.offsetZ(), fp.scale());
            if (rendered) {
                // Standalone GeckoLib weapon textures use the shared non-fixed buffer.
                bufferSource.endLastBatch();
                var activeHullTex = RiggingGeoRenderer.resolveLiveHullTexture(visual, state.shipId());
                if (alpha < 0.99F) {
                    bufferSource.endBatch(RenderType.entityTranslucent(activeHullTex));
                    bufferSource.endBatch(RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS));
                } else {
                    bufferSource.endBatch(RenderType.entityCutoutNoCull(activeHullTex));
                    bufferSource.endBatch(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
                }
                bufferSource.endBatch(RenderType.entityTranslucent(
                        com.lex0v0.piranport.client.render.combat.ProjectileModelSupport.MUZZLE_FLASH_TEX));
            }
        } finally {
            poseStack.popPose();
        }
    }

    // GeckoLib 烘焙后左舷是 -X；双重 scale(-1,-1,1) 抵消后保持右手系，按 bodyYaw - visualYaw 得出真实左舷与舰首探针方向。
    static Vec3 leftProbeDirection(float bodyYaw, float visualYaw) {
        float yaw = (bodyYaw - visualYaw) * Mth.DEG_TO_RAD;
        return new Vec3(Mth.cos(yaw), 0, Mth.sin(yaw));
    }

    static Vec3 forwardProbeDirection(float bodyYaw, float visualYaw) {
        float yaw = (bodyYaw - visualYaw) * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
    }

    private static boolean isWingBlockedByWall(LocalPlayer player, Vec3 camPos, Vec3 sideDir,
                                               Vec3 bodyForward, Vec3 wingForward,
                                               RiggingAssetRegistry.FirstPersonVisualDef fp, float entityScale) {
        double sideReach = WING_SIDE_REACH * fp.scale() * entityScale;
        double weaponDown = Math.max(0.08 * entityScale, (fp.offsetY() + 0.12 - 0.28 * fp.scale()) * entityScale);
        Vec3 wingTip = camPos
                .add(bodyForward.scale(-fp.offsetZ() * entityScale))
                .add(wingForward.scale(WING_FORWARD_TIP * fp.scale() * entityScale))
                .add(sideDir.scale(sideReach))
                .add(0.0, -weaponDown, 0.0);
        return player.level().clip(new ClipContext(camPos, wingTip, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() == HitResult.Type.BLOCK;
    }
}
