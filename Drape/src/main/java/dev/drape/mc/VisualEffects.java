package dev.drape.mc;

import dev.drape.core.Visuals;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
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
    /** Jump circles still animating: x, y, z and age in ticks. */
    private static final List<double[]> RINGS = new ArrayList<>();

    private VisualEffects() {}

    static void register() {
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && player == Minecraft.getInstance().player
                    && DrapeClient.visuals.on(Visuals.HIT) && entity instanceof LivingEntity) {
                ParticleOptions particle = particle(DrapeClient.visuals.value(Visuals.HIT_STYLE), 1.2f);
                int count = new int[] {18, 36, 8}[DrapeClient.visuals.value(Visuals.AMOUNT)];
                for (int i = 0; i < count; i++) {
                    double x = entity.getX() + (Math.random() - .5) * entity.getBbWidth() * 1.4;
                    double y = entity.getY() + Math.random() * entity.getBbHeight();
                    double z = entity.getZ() + (Math.random() - .5) * entity.getBbWidth() * 1.4;
                    level.addParticle(particle, x, y, z, 0, 0, 0);
                    if (i % 3 == 0) {
                        level.addParticle(ParticleTypes.END_ROD, x, y, z,
                                (Math.random() - .5) * .15, Math.random() * .1, (Math.random() - .5) * .15);
                    }
                }
            }
            return InteractionResult.PASS; // never change what the attack does
        });
        ClientTickEvents.END_CLIENT_TICK.register(VisualEffects::tick);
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
        ParticleOptions particle = mode == 1 ? ParticleTypes.WAX_ON
                : mode == 2 ? ParticleTypes.FALLING_WATER : ParticleTypes.SNOWFLAKE;
        int count = new int[] {0, 6, 40, 14}[mode];
        int strength = DrapeClient.visuals.value(Visuals.STRENGTH);
        if (strength == 1) count *= 2;
        if (strength == 2) count /= 2;
        for (int i = 0; i < count; i++) {
            double x = player.getX() + (Math.random() - .5) * 24;
            double y = player.getY() + 2 + Math.random() * 7;
            double z = player.getZ() + (Math.random() - .5) * 24;
            if (!player.level().canSeeSky(BlockPos.containing(x, y, z))) continue;
            player.level().addParticle(particle, x, y, z, 0, mode == 3 ? -.08 : 0, 0);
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

    private static final int RING_TICKS = 10;

    /** Grows each jump circle for half a second, thinning the dust as it goes. */
    private static void rings(LocalPlayer player) {
        int style = DrapeClient.visuals.value(Visuals.RING);
        double size = new double[] {1.3, 2.0, 0.8}[DrapeClient.visuals.value(Visuals.CIRCLE)];
        for (double[] ring : RINGS) {
            double progress = ++ring[3] / RING_TICKS;
            double radius = style == 1 ? size * .8 : size * progress;
            ParticleOptions dust = particle(0, (float) (1.0 - progress * .6));
            for (int i = 0; i < 40; i++) {
                double a = Math.PI * 2 * i / 40 + (style == 1 ? progress * 3 : 0);
                double up = style == 1 ? progress * 1.2 * (i % 4) / 4 : 0;
                player.level().addParticle(dust, ring[0] + Math.cos(a) * radius, ring[1] + up,
                        ring[2] + Math.sin(a) * radius, 0, 0, 0);
                if (style == 2 && i % 2 == 0) {
                    player.level().addParticle(dust, ring[0] + Math.cos(a) * radius * .55, ring[1],
                            ring[2] + Math.sin(a) * radius * .55, 0, 0, 0);
                }
            }
        }
        RINGS.removeIf(ring -> ring[3] >= RING_TICKS);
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
        if (player == null || client.isPaused() || player.isSpectator() || player.isInvisible()) return;
        boolean onGround = player.onGround();
        boolean jumped = wasOnGround && !onGround && player.getDeltaMovement().y > 0;
        wasOnGround = onGround;
        boolean jump = jumped && DrapeClient.visuals.on(Visuals.JUMP);
        boolean trail = DrapeClient.visuals.on(Visuals.TRAIL);
        atmosphere(player);
        ambient(player);
        rings(player);
        if (!jump && !trail) return; // nothing to draw, so allocate nothing
        ParticleOptions trailParticle = particle(DrapeClient.visuals.value(Visuals.TRAIL_STYLE), 0.8f);
        if (jump) RINGS.add(new double[] {player.getX(), player.getY() + .05, player.getZ(), 0});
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
