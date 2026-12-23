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

/** Cosmetic effects around your own player, plus the HUD. Nothing is sent to the server. */
final class VisualEffects {
    private static final ArrayDeque<Long> LEFT = new ArrayDeque<>(), RIGHT = new ArrayDeque<>();
    private static boolean wasOnGround, leftDown, rightDown;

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

    private static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.isPaused() || player.isSpectator() || player.isInvisible()) return;
        boolean onGround = player.onGround();
        boolean jumped = wasOnGround && !onGround && player.getDeltaMovement().y > 0;
        wasOnGround = onGround;
        boolean jump = jumped && DrapeClient.visuals.on(Visuals.JUMP);
        boolean trail = DrapeClient.visuals.on(Visuals.TRAIL);
        atmosphere(player);
        if (!jump && !trail) return; // nothing to draw, so allocate nothing
        ParticleOptions dust = particle(0, 0.8f);
        ParticleOptions trailParticle = particle(DrapeClient.visuals.value(Visuals.TRAIL_STYLE), 0.8f);
        double radius = new double[] {0.8, 1.3, 0.5}[DrapeClient.visuals.value(Visuals.CIRCLE)];
        if (jump) {
            for (int i = 0; i < 32; i++) {
                double a = Math.PI * 2 * i / 32;
                player.level().addParticle(dust, player.getX() + Math.cos(a) * radius, player.getY() + .05,
                        player.getZ() + Math.sin(a) * radius, 0, 0, 0);
            }
        }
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
        if (DrapeClient.visuals.on(Visuals.BACKDROP)) {
            int left = right ? g.guiWidth() - 4 - mc.font.width(text) : 4;
            g.fill(left - 2, y - 1, left + mc.font.width(text) + 2, y + 10, 0x80000000);
        }
        g.drawString(mc.font, text, right ? g.guiWidth() - 4 - mc.font.width(text) : 4, y, color, true);
        return y + 11;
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
        g.fill(x, y, x + width, y + 20, 0x90000000);
        g.drawString(mc.font, text, x + 6, y + 4, 0xFFFFFFFF, true);
        g.fill(x + 6, y + 15, x + 6 + (int) ((width - 12) * health), y + 17, 0xFF000000 | DrapeClient.visuals.color());
    }
}
