package dev.drape.mc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.drape.core.Visuals;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Drape's own textured particles (they always face the camera) and the sky scenes. */
final class Sprites {
    static final int GLOW = 0, STAR = 1, FLAKE = 2, STREAK = 3, HEART = 4, RING = 5;
    private static final Identifier[] TEXTURES = {
        texture("glow"), texture("star"), texture("flake"), texture("streak"), texture("heart"), texture("ripple")};
    private static final Identifier[] SKIES = {texture("sky_golden"), texture("sky_aurora"), texture("sky_snowy")};
    private static final int MAX = 1200;

    private record Sprite(int texture, double x, double y, double z, double vx, double vy, double vz,
                          double gravity, long born, int life, float size, float grow, int color) {}

    private static final List<Sprite> LIVE = new ArrayList<>();

    private Sprites() {}

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("drape", "textures/" + name + ".png");
    }

    /** Speeds are in blocks per second, life in milliseconds; grow is how much bigger it ends up. */
    static void add(int texture, double x, double y, double z, double vx, double vy, double vz,
                    double gravity, int life, float size, float grow, int color) {
        if (LIVE.size() >= MAX) LIVE.remove(0);
        LIVE.add(new Sprite(texture, x, y, z, vx, vy, vz, gravity,
                System.currentTimeMillis(), life, size, grow, color));
    }

    static void clear() {
        LIVE.clear();
    }

    static void draw(WorldRenderContext context) {
        long now = System.currentTimeMillis();
        LIVE.removeIf(s -> now - s.born >= s.life);
        if (LIVE.isEmpty()) return;
        Vec3 camera = context.worldState().cameraRenderState.pos;
        Quaternionf facing = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        Vector3f right = new Vector3f(1, 0, 0).rotate(facing);
        Vector3f up = new Vector3f(0, 1, 0).rotate(facing);
        PoseStack matrices = context.matrices();
        matrices.pushPose();
        PoseStack.Pose pose = matrices.last();
        for (int t = 0; t < TEXTURES.length; t++) {
            VertexConsumer buffer = null;
            for (Sprite s : LIVE) {
                if (s.texture != t) continue;
                if (buffer == null) {
                    buffer = context.consumers().getBuffer(RenderTypes.entityTranslucentEmissive(TEXTURES[t]));
                }
                float age = (now - s.born) / 1000f;
                float done = (float) (now - s.born) / s.life;
                float x = (float) (s.x + s.vx * age - camera.x);
                float y = (float) (s.y + s.vy * age - s.gravity * age * age / 2 - camera.y);
                float z = (float) (s.z + s.vz * age - camera.z);
                float half = s.size * (1 + s.grow * done);
                int alpha = (int) (255 * Math.min(1f, Math.min(done * 8, (1 - done) * 2.5f)));
                int color = alpha << 24 | s.color;
                float rx = right.x * half, ry = right.y * half, rz = right.z * half;
                float ux = up.x * half, uy = up.y * half, uz = up.z * half;
                vertex(buffer, pose, x - rx + ux, y - ry + uy, z - rz + uz, 0, 0, color);
                vertex(buffer, pose, x - rx - ux, y - ry - uy, z - rz - uz, 0, 1, color);
                vertex(buffer, pose, x + rx - ux, y + ry - uy, z + rz - uz, 1, 1, color);
                vertex(buffer, pose, x + rx + ux, y + ry + uy, z + rz + uz, 1, 0, color);
            }
        }
        matrices.popPose();
    }

    /** A slowly turning dome around the camera, painted with the chosen sky scene. */
    static void drawSky(WorldRenderContext context) {
        int scene = DrapeClient.visuals.value(Visuals.SKYBOX);
        Minecraft mc = Minecraft.getInstance();
        if (scene == 0 || mc.level == null) return;
        // Kept inside the render distance, or distance fog would hide it.
        float radius = mc.options.getEffectiveRenderDistance() * 16 * 0.75f;
        float spin = (System.currentTimeMillis() % 240000L) / 240000f * (float) (Math.PI * 2);
        VertexConsumer buffer = context.consumers()
                .getBuffer(RenderTypes.entityTranslucentEmissive(SKIES[scene - 1]));
        PoseStack matrices = context.matrices();
        matrices.pushPose();
        PoseStack.Pose pose = matrices.last();
        int around = 48, rows = 8;
        for (int i = 0; i < around; i++) {
            for (int j = 0; j < rows; j++) {
                float u0 = (float) i / around, u1 = (float) (i + 1) / around;
                float v0 = (float) j / rows, v1 = (float) (j + 1) / rows;
                corner(buffer, pose, radius, spin, u0, v0);
                corner(buffer, pose, radius, spin, u0, v1);
                corner(buffer, pose, radius, spin, u1, v1);
                corner(buffer, pose, radius, spin, u1, v0);
            }
        }
        matrices.popPose();
    }

    /** v = 0 is high overhead (75 degrees), v = 1 is just above the horizon (4 degrees). */
    private static void corner(VertexConsumer buffer, PoseStack.Pose pose, float radius, float spin, float u, float v) {
        double around = u * Math.PI * 2 + spin;
        double height = Math.toRadians(75 - 71 * v);
        vertex(buffer, pose, (float) (Math.cos(around) * Math.cos(height) * radius),
                (float) (Math.sin(height) * radius),
                (float) (Math.sin(around) * Math.cos(height) * radius), u, v, 0xFFFFFFFF);
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z,
                               float u, float v, int color) {
        buffer.addVertex(pose, x, y, z).setColor(color).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0f, 1f, 0f);
    }
}
