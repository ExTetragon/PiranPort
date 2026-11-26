package com.lex0v0.piranport.client.render.rigging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

final class RiggingDeckPoseTest {
    private static final float EPSILON = 1e-5F;

    @Test
    void levelingPreservesYawAndPivotDespiteMirrorsAndNonCommutingRotations() {
        Matrix4f uprightPlayer = new Matrix4f().rotateY(0.72F).scale(0.9F);
        float bodyPitch = 0.5F;
        float bodyYaw = -0.44F;
        float bodyRoll = 0.12F;
        float navigationTilt = 0.16F;
        Matrix4f attachment = new Matrix4f().scale(1.0F, -1.0F, 1.0F).rotateY(0.37F)
                .scale(0.88F).translate(1.1F, 0.3F, 0.2F).rotateY(-0.21F);

        for (float swimAmount : new float[] {0.0F, 0.5F, 1.0F}) {
            float swimPitch = -1.94F * swimAmount;
            Matrix4f playerPose = new Matrix4f(uprightPlayer).rotateX(swimPitch).scale(-1.0F, -1.0F, 1.0F);
            Matrix4f deck = new Matrix4f(playerPose).rotateZ(bodyRoll).rotateY(bodyYaw)
                    .rotateX(bodyPitch).rotateX(navigationTilt).mul(attachment);
            Matrix4f original = new Matrix4f(deck);
            Matrix3f normal = new Matrix3f(deck).invert().transpose();

            RiggingDeckPose.apply(deck, normal, RiggingDeckPose.levelingRotation(playerPose, swimPitch,
                    swimAmount, bodyPitch, bodyYaw, bodyRoll, navigationTilt));

            float retained = 1.0F - swimAmount;
            Matrix4f expected = new Matrix4f(uprightPlayer).scale(-1.0F, -1.0F, 1.0F)
                    .rotateZ(bodyRoll * retained).rotateY(bodyYaw).rotateX((bodyPitch + navigationTilt) * retained)
                    .mul(attachment);
            assertTrue(new Matrix3f(expected).equals(new Matrix3f(deck), EPSILON));
            assertTrue(new Matrix3f(expected).invert().transpose().equals(normal, EPSILON));
            assertEquals(original.m30(), deck.m30());
            assertEquals(original.m31(), deck.m31());
            assertEquals(original.m32(), deck.m32());
        }
    }
}
