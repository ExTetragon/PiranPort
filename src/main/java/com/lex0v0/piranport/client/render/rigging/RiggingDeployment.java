package com.lex0v0.piranport.client.render.rigging;

import com.lex0v0.piranport.PiranPort;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.GeoBone;

/** Per-player deployment clock. Bone transforms are applied only to the current pose stack. */
final class RiggingDeployment {
    enum Mode {
        REST(0), MOVE(.5F), BATTLE(1);
        final float phase;
        Mode(float phase) { this.phase = phase; }

        int ticksTo(Mode next) {
            return switch (this) {
                case REST -> next == MOVE ? 13 : 20;
                case MOVE -> next == REST ? 18 : 11;
                case BATTLE -> next == REST ? 26 : 15;
            };
        }
    }

    // Unfolded is the mesh bind pose. Rest coordinates precede the additional 2 U waist tuck.
    enum Section {
        LEFT_BOW(0, 1, 1.36F, -2.25F, 11.9F, .85F, -1.1F, 5.5F),
        LEFT_SIDE(1, 1, -5.8F, -6.1F, 14, -2.85F, -3.4F, 8.15F),
        LEFT_STERN(2, 1, -5.4F, -2.6F, .55F, -3.2F, -1, 1.1F),
        RIGHT_BOW(0, -1, -1.22F, -2.9F, 11.8F, -.85F, -1.5F, 5.45F),
        RIGHT_SIDE(1, -1, 6.95F, -1.45F, 15, 3.85F, -.65F, 8.7F),
        RIGHT_STERN(2, -1, 5.25F, -2.6F, .55F, 3.2F, -1, 1.1F);

        final int group, sign;
        final float x, y, z, mx, my, mz;

        Section(int group, int sign, float x, float y, float z, float mx, float my, float mz) {
            this.group = group;
            this.sign = sign;
            this.x = x;
            this.y = y;
            this.z = z;
            this.mx = mx;
            this.my = my;
            this.mz = mz;
        }

        static Section of(String bone) {
            return switch (bone) {
                case "port_bow" -> LEFT_BOW;
                case "port_flank" -> LEFT_SIDE;
                case "pod_aft_left" -> LEFT_STERN;
                case "starboard_waist" -> RIGHT_BOW;
                case "pod_aft_right" -> RIGHT_SIDE;
                case "bridge_deck" -> RIGHT_STERN;
                default -> null;
            };
        }
    }

    static final ResourceLocation COMMON = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID,
            "animations/rigging/rigging_common.animation.json");
    private static final ResourceLocation TAIHOU = ResourceLocation.fromNamespaceAndPath(PiranPort.MODID, "taihou");
    private final float[] start = new float[3];
    private final float[] tuck = new float[3];
    private Mode from = Mode.REST, target = Mode.REST;
    private int elapsed, duration;
    private float previousSpeed, speed;
    private boolean moving, running;
    private ResourceLocation ship;

    void tick(RiggingRenderState state, boolean walking, boolean sprinting) {
        Mode next = state.fireControlActive() ? Mode.BATTLE : walking ? Mode.MOVE : Mode.REST;
        moving = walking;
        running = walking && sprinting;
        if (ship == null || !ship.equals(state.shipId())) {
            ship = state.shipId();
            from = target = next;
            duration = elapsed = 0;
            previousSpeed = speed = walking ? 1 : 0;
            return;
        }
        previousSpeed = speed;
        speed += ((moving ? 1 : 0) - speed) * .4F;
        if (next == target) {
            if (elapsed < duration) elapsed++;
            return;
        }
        // Capture the displayed end of the last tick, including a partially released tuck.
        for (int i = 0; i < 3; i++) {
            float phase = phase(i, 1);
            tuck[i] = inset(i, 1, phase);
            start[i] = phase;
        }
        from = target;
        target = next;
        duration = from.ticksTo(next);
        elapsed = 0;
    }

    void reset() {
        ship = null;
        from = target = Mode.REST;
        elapsed = duration = 0;
        previousSpeed = speed = 0;
        moving = running = false;
    }

    String gait() { return running ? "run" : moving ? "walk" : "idle"; }

    float weight(float partialTick) {
        return .55F - .25F * Mth.lerp(Mth.clamp(partialTick, 0, 1), previousSpeed, speed);
    }

    private static float smooth(float value) {
        float t = Mth.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private float progress(int group, float partialTick) {
        if (elapsed >= duration) return 1;
        float t = (elapsed + Mth.clamp(partialTick, 0, 1)) / duration;
        if (target == Mode.BATTLE) return smooth((t - .1F * group) / .8F);
        if (from == Mode.BATTLE) return smooth((t - .1F * (2 - group)) / .8F);
        return smooth(t);
    }

    float phase(int group, float partialTick) {
        return elapsed >= duration ? target.phase : Mth.lerp(progress(group, partialTick), start[group], target.phase);
    }

    private float inset(int group, float partialTick, float phase) {
        float natural = smooth(1 - 2 * phase);
        if (elapsed >= duration) return natural;
        if (target == Mode.MOVE) {
            return Math.min(natural, tuck[group]) * (1 - smooth((elapsed + Mth.clamp(partialTick, 0, 1)) / 2));
        }
        float correction = tuck[group] - smooth(1 - 2 * start[group]);
        return Mth.clamp(natural + correction * (1 - progress(group, partialTick)), 0, 1);
    }

    private static float offset(float rest, float move, float phase) {
        return (1 - phase) * (rest + 4 * phase * (move - .5F * rest));
    }

    float lateral(Section section, float partialTick, boolean firstPerson) {
        float q = phase(section.group, partialTick);
        float inward = !firstPerson && section.group == 0 && TAIHOU.equals(ship) ? 1.25F : 2;
        return offset(section.x, section.mx, q) - section.sign * inward * inset(section.group, partialTick, q);
    }

    void translate(PoseStack pose, GeoBone bone, Section section, float partialTick, boolean firstPerson) {
        float q = phase(section.group, partialTick);
        // GeckoLib applies the complete local track next. Subtract only the first-person excess.
        float excess = firstPerson ? 1 - weight(partialTick) : 0;
        float x = lateral(section, partialTick, firstPerson) - excess * bone.getPosX();
        float y = offset(section.y, section.my, q) - excess * bone.getPosY();
        float z = offset(section.z, section.mz, q) - excess * bone.getPosZ();
        pose.translate(-x / 16, y / 16, z / 16);
    }
}
