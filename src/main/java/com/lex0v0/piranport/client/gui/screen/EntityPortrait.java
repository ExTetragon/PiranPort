package com.lex0v0.piranport.client.gui.screen;

import com.lex0v0.piranport.content.entity.npc.AbstractPortNpcEntity;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// 预览框给定每格的逻辑像素数。港区人物与世界共用模型标尺，头饰和碰撞箱均不参与缩放。
final class EntityPortrait {
    // 共用脚底基线，给最高约 2.05 格的含饰品模型预留空间。
    private static final float NPC_CENTER_TO_FLOOR = 1.025F;

    private EntityPortrait() {}

    static void render(GuiGraphics g, int x1, int y1, int x2, int y2, float pixelsPerBlock,
                       LivingEntity entity, float screenScale, float mouseX, float mouseY, boolean rotate) {
        float cx = (x1 + x2) * 0.5F * screenScale;
        float cy = (y1 + y2) * 0.5F * screenScale;
        float yaw = rotate ? 0 : (float) Math.atan((cx - mouseX) / 40.0F) * 20.0F;
        float pitch = rotate ? 8.0F : (float) Math.atan((cy - mouseY) / 40.0F) * 20.0F;
        Quaternionf camera = new Quaternionf().rotateX(pitch * Mth.DEG_TO_RAD);
        Quaternionf pose = new Quaternionf().rotateZ(Mth.PI).mul(camera);
        if (rotate) pose.rotateY((Util.getMillis() % 11250L) / 11250.0F * Mth.TWO_PI);

        // 船坞无人物模型时保留原版玩家的身高与缩放处理。
        boolean npc = entity instanceof AbstractPortNpcEntity;
        float entityScale = npc ? 1.0F : entity.getScale();
        float floor = npc ? NPC_CENTER_TO_FLOOR : entity.getBbHeight() * 0.5F + 0.0625F * entityScale;
        float size = pixelsPerBlock * screenScale / entityScale;
        float oldBody = entity.yBodyRot;
        float oldYaw = entity.getYRot();
        float oldPitch = entity.getXRot();
        float oldHeadO = entity.yHeadRotO;
        float oldHead = entity.yHeadRot;

        // 1.21.1 的裁剪框使用屏幕坐标。只在裁剪边界取整，三轴投影保持同一浮点倍率。
        g.enableScissor(Mth.floor(x1 * screenScale), Mth.floor(y1 * screenScale),
                Mth.ceil(x2 * screenScale), Mth.ceil(y2 * screenScale));
        g.pose().pushPose();
        try {
            g.pose().scale(1.0F / screenScale, 1.0F / screenScale, 1.0F);
            entity.yBodyRot = 180.0F + yaw;
            entity.setYRot(180.0F + 2.0F * yaw);
            entity.setXRot(rotate ? 0.0F : -pitch);
            entity.yHeadRot = entity.yHeadRotO = entity.getYRot();
            InventoryScreen.renderEntityInInventory(g, cx, cy, size,
                    new Vector3f(0.0F, floor, 0.0F), pose, camera, entity);
        } finally {
            entity.yBodyRot = oldBody;
            entity.setYRot(oldYaw);
            entity.setXRot(oldPitch);
            entity.yHeadRotO = oldHeadO;
            entity.yHeadRot = oldHead;
            g.pose().popPose();
            g.disableScissor();
        }
    }
}
