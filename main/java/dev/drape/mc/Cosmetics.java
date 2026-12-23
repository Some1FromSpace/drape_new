package dev.drape.mc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.drape.core.Visuals;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The China hat and the aura around your own player. Seen in third person only. */
final class Cosmetics {
    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("drape", "textures/white.png");
    private static final Identifier TRAIL = Identifier.fromNamespaceAndPath("drape", "textures/trail.png");
    private static final Identifier GLOW = Identifier.fromNamespaceAndPath("drape", "textures/glow.png");

    /** Aura orbits: tilt around X, tilt around Z, turns per second, radius, height offset. */
    private static final float[][] ORBITS = {
        {0.55f, 0.20f, 0.75f, 0.80f, 0.05f},
        {-0.45f, 0.50f, -0.60f, 0.72f, -0.25f},
        {0.15f, -0.65f, 0.90f, 0.68f, 0.25f}};

    private Cosmetics() {}

    static void draw(WorldRenderContext context) {
        Visuals v = DrapeClient.visuals;
        boolean hat = v.on(Visuals.HAT), aura = v.on(Visuals.AURA);
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if ((!hat && !aura) || player == null || mc.options.getCameraType().isFirstPerson()
                || player.isSpectator() || player.isInvisible() || player.isSleeping()) return;

        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 camera = context.worldState().cameraRenderState.pos;
        // Everything below is measured from the camera.
        Vector3f feet = new Vector3f(
                (float) (lerp(partial, player.xo, player.getX()) - camera.x),
                (float) (lerp(partial, player.yo, player.getY()) - camera.y),
                (float) (lerp(partial, player.zo, player.getZ()) - camera.z));
        int rgb = v.color();
        PoseStack matrices = context.matrices();
        matrices.pushPose();
        PoseStack.Pose pose = matrices.last();
        // The hat would float off the head while swimming or gliding, so hide it then.
        if (hat && !player.isFallFlying() && !player.isVisuallySwimming()) {
            hat(context, pose, player, partial, feet, rgb);
        }
        if (aura) aura(context, pose, feet, player.getBbHeight(), rgb);
        matrices.popPose();
    }

    private static double lerp(float t, double from, double to) {
        return from + (to - from) * t;
    }

    /** A see-through cone that turns and tilts with your head, with a bright brim. */
    private static void hat(WorldRenderContext context, PoseStack.Pose pose, LocalPlayer player,
                            float partial, Vector3f feet, int rgb) {
        Quaternionf head = new Quaternionf()
                .rotationY((float) Math.toRadians(-player.getViewYRot(partial)))
                .rotateX((float) Math.toRadians(player.getViewXRot(partial)));
        Vector3f neck = new Vector3f(feet).add(0, player.getEyeHeight() - 0.12f, 0);
        float brim = 0.32f, tip = 0.60f, radius = 0.60f;
        int steps = 48;
        Vector3f top = new Vector3f(0, tip, 0).rotate(head).add(neck);

        VertexConsumer buffer = context.consumers().getBuffer(RenderTypes.entityTranslucentEmissive(WHITE));
        for (int i = 0; i < steps; i++) {
            Vector3f a = rim(i, steps, radius, brim).rotate(head).add(neck);
            Vector3f b = rim(i + 1, steps, radius, brim).rotate(head).add(neck);
            // Slight shading around the cone so it reads as a solid shape.
            float shade = 0.82f + 0.18f * (float) Math.sin(i * Math.PI * 2 / steps);
            int edge = argb(110, scale(rgb, shade));
            int peak = argb(200, scale(rgb, shade));
            both(buffer, pose, top, peak, top, peak, a, edge, b, edge);
        }
        VertexConsumer line = context.consumers().getBuffer(RenderTypes.entityTranslucentEmissive(TRAIL));
        for (int i = 0; i < steps; i++) {
            Vector3f a = rim(i, steps, radius, brim).rotate(head).add(neck);
            Vector3f b = rim(i + 1, steps, radius, brim).rotate(head).add(neck);
            ribbon(line, pose, a, b, 0.025f, 0.025f, argb(255, rgb), argb(255, rgb));
        }
    }

    private static Vector3f rim(int i, int steps, float radius, float y) {
        double a = i * Math.PI * 2 / steps;
        return new Vector3f((float) Math.cos(a) * radius, y, (float) Math.sin(a) * radius);
    }

    /** Three comets circling the body, plus a tilted halo at head height. */
    private static void aura(WorldRenderContext context, PoseStack.Pose pose, Vector3f feet,
                             float height, int rgb) {
        double time = (System.currentTimeMillis() % 600_000L) / 1000.0;
        int white = mix(rgb, 0xFFFFFF, 0.65f);
        int parts = 24;
        VertexConsumer buffer = context.consumers().getBuffer(RenderTypes.entityTranslucentEmissive(TRAIL));
        Vector3f[] heads = new Vector3f[ORBITS.length];
        for (int o = 0; o < ORBITS.length; o++) {
            float[] orbit = ORBITS[o];
            Vector3f center = new Vector3f(feet).add(0, height * 0.55f + orbit[4], 0);
            Quaternionf tilt = new Quaternionf().rotationX(orbit[0]).rotateZ(orbit[1]);
            double start = time * orbit[2] * Math.PI * 2 + o * 2.1;
            double way = Math.signum(orbit[2]);
            Vector3f last = rim(0, 1, 0, 0);
            for (int i = 0; i <= parts; i++) {
                double angle = start - way * i * 2.4 / parts; // the tail lags behind the head
                Vector3f point = new Vector3f((float) Math.cos(angle) * orbit[3], 0,
                        (float) Math.sin(angle) * orbit[3]).rotate(tilt).add(center);
                if (i == 0) heads[o] = point;
                else {
                    float from = 1f - (i - 1f) / parts, to = 1f - (float) i / parts;
                    ribbon(buffer, pose, last, point, 0.13f * from, 0.13f * to,
                            argb((int) (220 * from), rgb), argb((int) (220 * to), rgb));
                    ribbon(buffer, pose, last, point, 0.045f * from, 0.045f * to,
                            argb((int) (255 * from), white), argb((int) (255 * to), white));
                }
                last = point;
            }
        }

        Vector3f crown = new Vector3f(feet).add(0, height - 0.15f, 0);
        Quaternionf wobble = new Quaternionf().rotationY((float) (time * 1.7)).rotateX(0.45f);
        int steps = 40;
        for (int i = 0; i < steps; i++) {
            Vector3f a = rim(i, steps, 0.52f, 0).rotate(wobble).add(crown);
            Vector3f b = rim(i + 1, steps, 0.52f, 0).rotate(wobble).add(crown);
            int first = argb(40 + 215 * i / steps, white), second = argb(40 + 215 * (i + 1) / steps, white);
            ribbon(buffer, pose, a, b, 0.035f, 0.035f, first, second);
        }

        VertexConsumer glow = context.consumers().getBuffer(RenderTypes.entityTranslucentEmissive(GLOW));
        Quaternionf facing = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        Vector3f right = new Vector3f(0.17f, 0, 0).rotate(facing);
        Vector3f up = new Vector3f(0, 0.17f, 0).rotate(facing);
        for (Vector3f p : heads) {
            int color = argb(255, white);
            vertex(glow, pose, new Vector3f(p).sub(right).add(up), 0, 0, color);
            vertex(glow, pose, new Vector3f(p).sub(right).sub(up), 0, 1, color);
            vertex(glow, pose, new Vector3f(p).add(right).sub(up), 1, 1, color);
            vertex(glow, pose, new Vector3f(p).add(right).add(up), 1, 0, color);
        }
    }

    /** A strip from a to b that always turns its flat side to the camera (which sits at 0, 0, 0). */
    private static void ribbon(VertexConsumer buffer, PoseStack.Pose pose, Vector3f a, Vector3f b,
                               float widthA, float widthB, int colorA, int colorB) {
        Vector3f side = new Vector3f(b).sub(a).cross(a);
        if (side.lengthSquared() < 1.0e-10f) return;
        side.normalize();
        Vector3f a0 = new Vector3f(side).mul(widthA).add(a), a1 = new Vector3f(side).mul(-widthA).add(a);
        Vector3f b0 = new Vector3f(side).mul(widthB).add(b), b1 = new Vector3f(side).mul(-widthB).add(b);
        vertex(buffer, pose, a0, 0.5f, 0, colorA);
        vertex(buffer, pose, a1, 0.5f, 1, colorA);
        vertex(buffer, pose, b1, 0.5f, 1, colorB);
        vertex(buffer, pose, b0, 0.5f, 0, colorB);
        vertex(buffer, pose, b0, 0.5f, 0, colorB);
        vertex(buffer, pose, b1, 0.5f, 1, colorB);
        vertex(buffer, pose, a1, 0.5f, 1, colorA);
        vertex(buffer, pose, a0, 0.5f, 0, colorA);
    }

    /** A four-cornered face, drawn from both sides. */
    private static void both(VertexConsumer buffer, PoseStack.Pose pose, Vector3f a, int ca, Vector3f b, int cb,
                             Vector3f c, int cc, Vector3f d, int cd) {
        vertex(buffer, pose, a, 0, 0, ca);
        vertex(buffer, pose, b, 0, 1, cb);
        vertex(buffer, pose, c, 1, 1, cc);
        vertex(buffer, pose, d, 1, 0, cd);
        vertex(buffer, pose, d, 1, 0, cd);
        vertex(buffer, pose, c, 1, 1, cc);
        vertex(buffer, pose, b, 0, 1, cb);
        vertex(buffer, pose, a, 0, 0, ca);
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vector3f p, float u, float v, int color) {
        buffer.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0f, 1f, 0f);
    }

    private static int argb(int alpha, int rgb) {
        return alpha << 24 | rgb;
    }

    private static int scale(int rgb, float by) {
        return (int) ((rgb >> 16 & 255) * by) << 16 | (int) ((rgb >> 8 & 255) * by) << 8 | (int) ((rgb & 255) * by);
    }

    private static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int from = a >> shift & 255, to = b >> shift & 255;
            out |= (int) (from + (to - from) * t) << shift;
        }
        return out;
    }
}
