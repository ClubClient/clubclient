package com.club.modules.animations;

import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

/** Minecraft's held-item swing, with the off-rest displacement scaled by amplitude. */
public final class VanillaSwing {
    private VanillaSwing() {}

    public static Pose sample(Pose out, float swing, float amplitude, int arm) {
        float front = (float)Math.sin(Math.sqrt(Math.clamp(swing, 0, 1)) * Math.PI) * amplitude;
        return out.set(-arm * .4f * front,
                .2f * (float) Math.sin(2 * Math.PI * Math.sqrt(swing)) * amplitude,
                -.2f * (float)Math.sin(Math.PI * Math.clamp(swing, 0, 1)) * amplitude,
                -80 * front, arm * (45 - 20 * (float) Math.sin(Math.PI * swing * swing) * amplitude), -arm * 20 * front);
    }

    public static void rotate(MatrixStack matrices, Pose pose, int arm) {
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(pose.ry));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(pose.rz));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pose.rx));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-arm * 45f));
    }
}
