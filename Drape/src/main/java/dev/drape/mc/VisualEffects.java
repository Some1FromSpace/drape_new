package dev.drape.mc;

import dev.drape.core.Visuals;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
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
                DustParticleOptions dust = new DustParticleOptions(DrapeClient.visuals.color(), 1.2f);
                for (int i = 0; i < 18; i++) {
                    double x = entity.getX() + (Math.random() - .5) * entity.getBbWidth() * 1.4;
                    double y = entity.getY() + Math.random() * entity.getBbHeight();
                    double z = entity.getZ() + (Math.random() - .5) * entity.getBbWidth() * 1.4;
                    level.addParticle(dust, x, y, z, 0, 0, 0);
                    if (i % 3 == 0) {
                        level.addParticle(ParticleTypes.END_ROD, x, y, z,
                                (Math.random() - .5) * .15, Math.random() * .1, (Math.random() - .5) * .15);
                    }
                }
            }
            return InteractionResult.PASS; // never change what the attack does
        });
        ClientTickEvents.END_CLIENT_TICK.register(VisualEffects::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("drape", "hud"),
                (graphics, delta) -> hud(graphics));
    }

    private static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.isPaused() || player.isSpectator() || player.isInvisible()) return;
        boolean onGround = player.onGround();
        boolean jumped = wasOnGround && !onGround && player.getDeltaMovement().y > 0;
        wasOnGround = onGround;
        boolean jump = jumped && DrapeClient.visuals.on(Visuals.JUMP);
        boolean trail = DrapeClient.visuals.on(Visuals.TRAIL);
        if (!jump && !trail) return; // nothing to draw, so allocate nothing
        DustParticleOptions dust = new DustParticleOptions(DrapeClient.visuals.color(), 0.8f);
        if (jump) {
            for (int i = 0; i < 32; i++) {
                double a = Math.PI * 2 * i / 32;
                player.level().addParticle(dust, player.getX() + Math.cos(a) * .8, player.getY() + .05,
                        player.getZ() + Math.sin(a) * .8, 0, 0, 0);
            }
        }
        if (trail) {
            double dx = player.getX() - player.xo, dz = player.getZ() - player.zo;
            if (dx * dx + dz * dz > .005) {
                for (int i = 0; i < 3; i++) {
                    double t = i / 3.0;
                    player.level().addParticle(dust, player.xo + dx * t, player.getY() + .1,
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

        int color = 0xFF000000 | DrapeClient.visuals.color();
        g.drawString(mc.font, "FPS " + mc.getFps(), 4, 4, color, true);
        g.drawString(mc.font, "CPS " + LEFT.size() + " | " + RIGHT.size(), 4, 15, color, true);

        int y = 28;
        for (EquipmentSlot slot : new EquipmentSlot[] {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            g.renderItem(stack, 4, y);
            g.renderItemDecorations(mc.font, stack, 4, y);
            y += 18;
        }
        for (MobEffectInstance effect : player.getActiveEffects()) {
            int seconds = effect.getDuration() / 20;
            String time = effect.isInfiniteDuration() ? "∞" : seconds / 60 + ":" + String.format("%02d", seconds % 60);
            String name = effect.getEffect().value().getDisplayName().getString();
            g.drawString(mc.font, name + " " + (effect.getAmplifier() + 1) + "  " + time, 4, y + 2, color, true);
            y += 11;
        }
    }
}
