package dev.drape.mc;

import dev.drape.core.Visuals;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Cosmetic effects around your own player, plus the HUD. Nothing is sent to the server. */
final class VisualEffects {
    private static final ArrayDeque<Long> LEFT = new ArrayDeque<>(), RIGHT = new ArrayDeque<>();
    private static boolean wasOnGround, leftDown, rightDown;
    /** Jump circles still on screen: x, y, z and the time they started. */
    private static final List<double[]> RINGS = new ArrayList<>();
    private static final long RING_MS = 1200;
    private static final Identifier[] RING_TEXTURES = {
        Identifier.fromNamespaceAndPath("drape", "textures/ring_glow.png"),
        Identifier.fromNamespaceAndPath("drape", "textures/ring_swirl.png"),
        Identifier.fromNamespaceAndPath("drape", "textures/drape_ring.png")};

    private VisualEffects() {}

    static void register() {
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && player == Minecraft.getInstance().player
                    && DrapeClient.visuals.on(Visuals.HIT) && entity instanceof LivingEntity) {
                burst(level, entity);
            }
            return InteractionResult.PASS; // never change what the attack does
        });
        ClientTickEvents.END_CLIENT_TICK.register(VisualEffects::tick);
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(context -> {
            Sprites.drawSky(context);
            drawRings(context);
            Cosmetics.draw(context);
            Sprites.draw(context);
        });
        HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("drape", "atmosphere"),
                (graphics, delta) -> wash(graphics));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("drape", "hud"),
                (graphics, delta) -> {
                    hud(graphics);
                    target(graphics);
                });
    }

    /** The particle for a chosen style; dust takes the effect color and size. */
    private static ParticleOptions particle(int style, float scale) {
        return switch (style) {
            case 1 -> ParticleTypes.END_ROD;
            case 2 -> ParticleTypes.FLAME;
            case 3 -> ParticleTypes.HEART;
            case 4 -> ParticleTypes.CRIT;
            default -> new DustParticleOptions(DrapeClient.visuals.color(),
                    scale * new float[] {1f, 1.6f, 0.6f}[DrapeClient.visuals.value(Visuals.SIZE)]);
        };
    }

    /** Client-only weather around the player; it only falls where the sky is visible. */
    private static void atmosphere(LocalPlayer player) {
        int mode = DrapeClient.visuals.value(Visuals.ATMOSPHERE);
        if (mode == 0) return;
        int count = new int[] {0, 5, 22, 9}[mode];
        int strength = DrapeClient.visuals.value(Visuals.STRENGTH);
        if (strength == 1) count *= 2;
        if (strength == 2) count /= 2;
        for (int i = 0; i < count; i++) {
            double x = player.getX() + (Math.random() - .5) * 24;
            double y = player.getY() + 2 + Math.random() * 7;
            double z = player.getZ() + (Math.random() - .5) * 24;
            if (!player.level().canSeeSky(BlockPos.containing(x, y, z))) continue;
            double drift = Math.random() - .5;
            if (mode == 1) {
                Sprites.add(Math.random() < .3 ? Sprites.STAR : Sprites.GLOW, x, y, z,
                        drift * .4, -.7, (Math.random() - .5) * .4, 0, 3500,
                        .05f + (float) Math.random() * .07f, 0, 0xFFC840);
            } else if (mode == 2) {
                Sprites.add(Sprites.STREAK, x, y, z, 0, -11, 0, 0, 700, .35f, 0, 0x9CC8FF);
            } else {
                Sprites.add(Sprites.FLAKE, x, y, z, drift * .6, -1.1, (Math.random() - .5) * .6, 0, 4500,
                        .05f + (float) Math.random() * .06f, 0, 0xFFFFFF);
            }
        }
    }

    /** The effect on whatever was just hit. */
    private static void burst(Level level, Entity entity) {
        int style = DrapeClient.visuals.value(Visuals.HIT_STYLE);
        int count = new int[] {18, 32, 9}[DrapeClient.visuals.value(Visuals.AMOUNT)];
        float scale = new float[] {1f, 1.5f, .65f}[DrapeClient.visuals.value(Visuals.SIZE)];
        double cx = entity.getX(), cy = entity.getY() + entity.getBbHeight() * .6, cz = entity.getZ();
        if (style == 2 || style == 4) { // Minecraft's own flames and crits
            for (int i = 0; i < count; i++) {
                level.addParticle(particle(style, 1.2f), cx + (Math.random() - .5), cy + (Math.random() - .5),
                        cz + (Math.random() - .5), 0, 0, 0);
            }
            return;
        }
        int color = DrapeClient.visuals.color();
        int texture = style == 0 ? Sprites.GLOW : style == 1 ? Sprites.STAR : Sprites.HEART;
        if (style == 0) Sprites.add(Sprites.RING, cx, cy, cz, 0, 0, 0, 0, 350, .25f * scale, 4f, color);
        for (int i = 0; i < count; i++) {
            double a = Math.random() * Math.PI * 2, speed = 1 + Math.random() * 2.5;
            Sprites.add(texture, cx, cy, cz, Math.cos(a) * speed, Math.random() * 3 - .5, Math.sin(a) * speed,
                    6, 500 + (int) (Math.random() * 400), (.07f + (float) Math.random() * .07f) * scale, 0, color);
        }
    }

    /** A soft color wash over the world, drawn under the HUD. */
    private static void wash(GuiGraphics g) {
        int mode = DrapeClient.visuals.value(Visuals.ATMOSPHERE);
        if (mode == 0 || Minecraft.getInstance().player == null) return;
        int alpha = new int[] {0x1C, 0x30, 0x0E}[DrapeClient.visuals.value(Visuals.STRENGTH)];
        int rgb = new int[] {0, 0xFFB020, 0x1E3A5F, 0xDDEEFF}[mode];
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha << 24 | rgb);
    }

    /** Draws each jump circle as a glowing picture lying flat on the ground. */
    private static void drawRings(WorldRenderContext context) {
        long now = System.currentTimeMillis();
        RINGS.removeIf(ring -> now - ring[3] >= RING_MS);
        if (RINGS.isEmpty()) return;
        int style = DrapeClient.visuals.value(Visuals.RING);
        float size = new float[] {1.3f, 2.0f, 0.8f}[DrapeClient.visuals.value(Visuals.CIRCLE)];
        Vec3 camera = context.worldState().cameraRenderState.pos;
        VertexConsumer buffer = context.consumers()
                .getBuffer(RenderTypes.entityTranslucentEmissive(RING_TEXTURES[style]));
        PoseStack matrices = context.matrices();
        for (double[] ring : RINGS) {
            float t = (float) ((now - ring[3]) / RING_MS);
            float grow = 1f - (1f - t) * (1f - t) * (1f - t); // fast at first, then easing out
            float half = size * (0.3f + 0.7f * grow);
            int alpha = (int) (255 * Math.min(1f, (1f - t) * 1.8f));
            int color = alpha << 24 | DrapeClient.visuals.color();
            double turn = style == 0 ? 0 : t * (style == 1 ? 7 : 2.5);
            float cos = (float) Math.cos(turn) * half, sin = (float) Math.sin(turn) * half;

            matrices.pushPose();
            matrices.translate(ring[0] - camera.x, ring[1] - camera.y, ring[2] - camera.z);
            PoseStack.Pose pose = matrices.last();
            float[][] corners = {
                {-cos + sin, -sin - cos, 0, 0}, {-cos - sin, -sin + cos, 0, 1},
                {cos - sin, sin + cos, 1, 1}, {cos + sin, sin - cos, 1, 0}};
            for (float[] c : corners) vertex(buffer, pose, c, color);
            for (int i = 3; i >= 0; i--) vertex(buffer, pose, corners[i], color); // visible from below too
            matrices.popPose();
        }
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float[] c, int color) {
        buffer.addVertex(pose, c[0], 0f, c[1]).setColor(color).setUv(c[2], c[3])
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0f, 1f, 0f);
    }

    private static void ambient(LocalPlayer player) {
        if (!DrapeClient.visuals.on(Visuals.AMBIENT)) return;
        for (int i = 0; i < 2; i++) {
            player.level().addParticle(ParticleTypes.FIREFLY,
                    player.getX() + (Math.random() - .5) * 20, player.getY() + Math.random() * 5,
                    player.getZ() + (Math.random() - .5) * 20, 0, 0, 0);
        }
    }

    private static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) Sprites.clear();
        if (player == null || client.isPaused() || player.isSpectator() || player.isInvisible()) return;
        boolean onGround = player.onGround();
        boolean jumped = wasOnGround && !onGround && player.getDeltaMovement().y > 0;
        wasOnGround = onGround;
        boolean jump = jumped && DrapeClient.visuals.on(Visuals.JUMP);
        boolean trail = DrapeClient.visuals.on(Visuals.TRAIL);
        atmosphere(player);
        ambient(player);
        if (!jump && !trail) return; // nothing to draw, so allocate nothing
        ParticleOptions trailParticle = particle(DrapeClient.visuals.value(Visuals.TRAIL_STYLE), 0.8f);
        if (jump) RINGS.add(new double[] {player.getX(), player.getY() + .03, player.getZ(), System.currentTimeMillis()});
        if (trail) {
            double dx = player.getX() - player.xo, dz = player.getZ() - player.zo;
            if (dx * dx + dz * dz > .005) {
                for (int i = 0; i < 3; i++) {
                    double t = i / 3.0;
                    player.level().addParticle(trailParticle, player.xo + dx * t, player.getY() + .1,
                            player.zo + dz * t, 0, 0, 0);
                }
            }
        }
    }

    /** Clicks in the last second; checked every frame so quick clicks are not missed. */
    private static boolean clicks(ArrayDeque<Long> times, boolean wasDown, int button, long window) {
        boolean down = GLFW.glfwGetMouseButton(window, button) == GLFW.GLFW_PRESS;
        long now = System.currentTimeMillis();
        if (down && !wasDown && Minecraft.getInstance().screen == null) times.add(now);
        while (!times.isEmpty() && now - times.peek() > 1000) times.poll();
        return down;
    }

    private static void hud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!DrapeClient.visuals.on(Visuals.HUD) || player == null || mc.options.hideGui) return;
        long window = mc.getWindow().handle();
        leftDown = clicks(LEFT, leftDown, GLFW.GLFW_MOUSE_BUTTON_LEFT, window);
        rightDown = clicks(RIGHT, rightDown, GLFW.GLFW_MOUSE_BUTTON_RIGHT, window);

        Visuals v = DrapeClient.visuals;
        int color = 0xFF000000 | v.color();
        if (v.value(Visuals.BACKDROP) == 3) {
            HudPanels.draw(g, LEFT.size(), RIGHT.size());
            return;
        }
        boolean right = v.value(Visuals.CORNER) == 1;
        int y = 4;
        if (v.on(Visuals.INFO)) {
            var online = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(player.getUUID());
            double speed = Math.hypot(player.getX() - player.xo, player.getZ() - player.zo) * 20;
            y = line(g, mc, "DRAPE | " + player.getName().getString()
                    + (online == null ? "" : " | " + online.getLatency() + " ms"), y, color, right);
            y = line(g, mc, "XYZ " + player.getBlockX() + " " + player.getBlockY() + " " + player.getBlockZ()
                    + " | " + String.format("%.1f", speed) + " b/s", y, color, right);
        }
        if (v.shown(Visuals.FPS)) y = line(g, mc, "FPS " + mc.getFps(), y, color, right);
        if (v.shown(Visuals.CPS)) y = line(g, mc, "CPS " + LEFT.size() + " | " + RIGHT.size(), y, color, right);
        if (v.shown(Visuals.ARMOR)) {
            int x = right ? g.guiWidth() - 20 : 4;
            for (EquipmentSlot slot : new EquipmentSlot[] {
                    EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                ItemStack stack = player.getItemBySlot(slot);
                if (stack.isEmpty()) continue;
                g.renderItem(stack, x, y);
                g.renderItemDecorations(mc.font, stack, x, y);
                y += 18;
            }
        }
        if (v.shown(Visuals.POTIONS)) {
            for (MobEffectInstance effect : player.getActiveEffects()) {
                int seconds = effect.getDuration() / 20;
                String time = effect.isInfiniteDuration() ? "∞" : seconds / 60 + ":" + String.format("%02d", seconds % 60);
                String name = effect.getEffect().value().getDisplayName().getString();
                y = line(g, mc, name + " " + (effect.getAmplifier() + 1) + "  " + time, y, color, right);
            }
        }
    }

    private static int line(GuiGraphics g, Minecraft mc, String text, int y, int color, boolean right) {
        int theme = DrapeClient.visuals.value(Visuals.BACKDROP);
        if (theme == 2) {
            int width = mc.font.width(text) + 16;
            int x = right ? g.guiWidth() - 4 - width : 4;
            glass(g, x, y, width, 17);
            g.drawString(mc.font, text, x + 8, y + 5, 0xFFFFFFFF, true);
            return y + 20;
        }
        if (theme == 1) {
            int left = right ? g.guiWidth() - 4 - mc.font.width(text) : 4;
            g.fill(left - 2, y - 1, left + mc.font.width(text) + 2, y + 10, 0x80000000);
        }
        g.drawString(mc.font, text, right ? g.guiWidth() - 4 - mc.font.width(text) : 4, y, color, true);
        return y + 11;
    }

    /** A frosted rounded panel: a pale see-through fill with a bright rim, lighter at the top. */
    private static void glass(GuiGraphics g, int x, int y, int w, int h) {
        int[] corner = {5, 3, 2, 1, 1};
        for (int row = 0; row < h; row++) {
            int edge = Math.min(row, h - 1 - row);
            int inset = edge < corner.length ? corner[edge] : 0;
            int left = x + inset, end = x + w - inset;
            g.fill(left, y + row, end, y + row + 1, row < h / 2 ? 0x70C8D8E8 : 0x60A8BCD0);
            if (row == 0 || row == h - 1) {
                g.fill(left, y + row, end, y + row + 1, row == 0 ? 0x90FFFFFF : 0x50FFFFFF);
            } else {
                g.fill(left, y + row, left + 1, y + row + 1, 0x70FFFFFF);
                g.fill(end - 1, y + row, end, y + row + 1, 0x70FFFFFF);
            }
        }
    }

    /** Name and health bar of the mob or player under the crosshair. */
    private static void target(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        // The panel HUD has its own target card.
        if (DrapeClient.visuals.on(Visuals.HUD) && DrapeClient.visuals.value(Visuals.BACKDROP) == 3) return;
        if (!DrapeClient.visuals.on(Visuals.TARGET) || mc.options.hideGui || mc.screen != null
                || !(mc.crosshairPickEntity instanceof LivingEntity entity) || entity.isInvisible()) return;
        String text = entity.getDisplayName().getString() + "  " + (int) Math.ceil(entity.getHealth()) + " HP";
        int width = Math.max(100, mc.font.width(text) + 12);
        int x = (g.guiWidth() - width) / 2, y = g.guiHeight() / 2 + 14;
        float health = Math.max(0f, Math.min(1f, entity.getHealth() / entity.getMaxHealth()));
        if (DrapeClient.visuals.value(Visuals.BACKDROP) == 2) glass(g, x, y, width, 20);
        else g.fill(x, y, x + width, y + 20, 0x90000000);
        g.drawString(mc.font, text, x + 6, y + 4, 0xFFFFFFFF, true);
        g.fill(x + 6, y + 15, x + 6 + (int) ((width - 12) * health), y + 17, 0xFF000000 | DrapeClient.visuals.color());
    }
}
