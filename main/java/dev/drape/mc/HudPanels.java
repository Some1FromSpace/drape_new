package dev.drape.mc;

import dev.drape.core.Visuals;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** The dark panel HUD: info bars, inventory, cooldowns, potions, keys, target card and stats. */
final class HudPanels {
    private static final Identifier CORNER = Identifier.fromNamespaceAndPath("drape", "textures/corner.png");
    private static final Identifier ICONS = Identifier.fromNamespaceAndPath("drape", "textures/icons.png");
    private static final Style REGULAR = font("hud"), BOLD = font("hud_bold");
    private static final int FILL = 0xE61B1D26, BODY = 0xD9242630, RIM = 0xFF30323D, TEXT = 0xFFD6D8DE;

    private static final int USER = 0, FILM = 1, SERVER = 2, SIGNAL = 3, MEMORY = 4, CPU = 5,
            CUBE = 6, CLOCK = 7, POTION = 8, KEYS = 9, COMPASS = 10, CHART = 11;

    private static LivingEntity target;
    private static long targetSeen, cpuChecked;
    private static double cpu = -1;
    private static float barShown = 1f;

    private record Part(int icon, String text, int color) {}

    private HudPanels() {}

    private static Style font(String name) {
        return Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("drape", name)));
    }

    static void draw(GuiGraphics g, int leftClicks, int rightClicks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.getDebugOverlay().showDebugScreen()) return;
        Visuals v = DrapeClient.visuals;
        int accent = 0xFF000000 | v.color();

        // Keep the same on-screen size whatever the game's GUI scale is.
        float scale = Math.max(1, Math.round(mc.getWindow().getHeight() / 540f))
                / (float) mc.getWindow().getGuiScale();
        int width = (int) (g.guiWidth() / scale), height = (int) (g.guiHeight() / scale);
        g.pose().pushMatrix();
        g.pose().scale(scale, scale);

        // Logo and the two info bars.
        box(g, 6, 6, 20, 20, FILL);
        text(g, mc, "D", BOLD, 16 - width(mc, "D", BOLD) / 2, 12, accent);
        List<Part> top = new ArrayList<>();
        top.add(new Part(-1, "DRAPE", accent));
        top.add(new Part(USER, player.getName().getString(), TEXT));
        if (v.shown(Visuals.FPS)) top.add(new Part(FILM, mc.getFps() + " FPS", TEXT));
        if (v.shown(Visuals.CPS)) top.add(new Part(-1, leftClicks + " | " + rightClicks + " CPS", TEXT));
        bar(g, mc, 30, 6, top, accent);

        var server = mc.getCurrentServer();
        var online = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(player.getUUID());
        Runtime runtime = Runtime.getRuntime();
        List<Part> second = new ArrayList<>();
        // The server's saved name, not its address, so recordings do not give the address away.
        second.add(new Part(SERVER, mc.hasSingleplayerServer() ? "Singleplayer"
                : server == null ? "Multiplayer" : server.name, TEXT));
        second.add(new Part(SIGNAL, (online == null ? 0 : online.getLatency()) + " ms", TEXT));
        second.add(new Part(MEMORY, (runtime.totalMemory() - runtime.freeMemory()) * 100 / runtime.maxMemory() + "%", TEXT));
        double load = cpuLoad();
        if (load >= 0) second.add(new Part(CPU, String.format(Locale.ROOT, "%.1f%%", load * 100), TEXT));
        bar(g, mc, 6, 30, second, accent);

        int column = 6;
        if (v.shown(Visuals.INVENTORY)) {
            panel(g, mc, 6, 54, 162, 58, "Inventory", CUBE);
            for (int slot = 9; slot < 36; slot++) {
                ItemStack stack = player.getInventory().getItem(slot);
                if (stack.isEmpty()) continue;
                int x = 7 + (slot - 9) % 9 * 18, y = 75 + (slot - 9) / 9 * 18;
                g.renderItem(stack, x, y);
                g.renderItemDecorations(mc.font, stack, x, y);
            }
            column = 172;
        }

        int y = panelList(g, mc, column, 54, "CoolDowns", CLOCK, cooldowns(mc, player));
        if (v.shown(Visuals.POTIONS)) y = panelList(g, mc, column, y, "Potions", POTION, potions(player));
        panelList(g, mc, column, y, "HotKeys", KEYS, keys(mc));

        if (v.on(Visuals.TARGET)) targetCard(g, mc, player, 6, v.shown(Visuals.INVENTORY) ? 136 : 54, accent);

        // Stats along the bottom right.
        double speed = Math.hypot(player.getX() - player.xo, player.getZ() - player.zo) * 20;
        int x = width - 6;
        x = chip(g, mc, x, height - 26, COMPASS,
                player.getBlockX() + ", " + player.getBlockY() + ", " + player.getBlockZ());
        // Only your own world's server can be asked how fast it really ticks.
        var own = mc.getSingleplayerServer();
        if (own != null) {
            double tps = Math.min(20.0, 1.0e9 / Math.max(1, own.getAverageTickTimeNanos()));
            x = chip(g, mc, x, height - 26, CHART, String.format(Locale.ROOT, "%.1f TPS", tps));
        }
        chip(g, mc, x, height - 26, -1, String.format(Locale.ROOT, "%.1f BPS", speed));

        g.pose().popMatrix();
    }

    private static double cpuLoad() {
        long now = System.currentTimeMillis();
        if (now - cpuChecked > 1000) {
            cpuChecked = now;
            try {
                if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
                    cpu = os.getProcessCpuLoad();
                }
            } catch (LinkageError | RuntimeException e) {
                cpu = -1; // this Java cannot tell, so leave the number out
            }
        }
        return cpu;
    }

    private static Map<String, String> cooldowns(Minecraft mc, LocalPlayer player) {
        Map<String, String> out = new LinkedHashMap<>();
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.isEmpty()) continue;
            float left = player.getCooldowns().getCooldownPercent(stack, partial);
            if (left > 0) out.put(stack.getHoverName().getString(), (int) Math.ceil(left * 100) + "%");
        }
        return out;
    }

    private static Map<String, String> potions(LocalPlayer player) {
        Map<String, String> out = new LinkedHashMap<>();
        for (MobEffectInstance effect : player.getActiveEffects()) {
            int seconds = effect.getDuration() / 20;
            String time = effect.isInfiniteDuration() ? "∞" : seconds / 60 + ":" + String.format("%02d", seconds % 60);
            String name = effect.getEffect().value().getDisplayName().getString();
            out.put(effect.getAmplifier() > 0 ? name + " " + (effect.getAmplifier() + 1) : name, time);
        }
        return out;
    }

    /** The menu key, plus sprint and sneak while they are active. */
    private static Map<String, String> keys(Minecraft mc) {
        Map<String, String> out = new LinkedHashMap<>();
        out.put("Drape menu", key(DrapeClient.openKey));
        if (mc.options.keySprint.isDown()) out.put("Sprint", key(mc.options.keySprint));
        if (mc.options.keyShift.isDown()) out.put("Sneak", key(mc.options.keyShift));
        return out;
    }

    private static String key(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage().getString();
    }

    private static void targetCard(GuiGraphics g, Minecraft mc, LocalPlayer player, int x, int y, int accent) {
        long now = System.currentTimeMillis();
        if (mc.crosshairPickEntity instanceof LivingEntity seen && !seen.isInvisible()) {
            target = seen;
            targetSeen = now;
        }
        // While chat is open, show yourself so you can see what the card looks like.
        LivingEntity shown = now - targetSeen < 1500 && target != null && target.level() == player.level()
                ? target : mc.screen instanceof ChatScreen ? player : null;
        if (shown == null) return;

        box(g, x, y, 162, 56, BODY);
        if (shown instanceof AbstractClientPlayer other) {
            Identifier skin = other.getSkin().body().texturePath();
            g.blit(RenderPipelines.GUI_TEXTURED, skin, x + 6, y + 6, 8, 8, 44, 44, 8, 8, 64, 64);
            g.blit(RenderPipelines.GUI_TEXTURED, skin, x + 6, y + 6, 40, 8, 44, 44, 8, 8, 64, 64);
        } else {
            box(g, x + 6, y + 6, 44, 44, FILL);
            String letter = shown.getName().getString().substring(0, 1);
            text(g, mc, letter, BOLD, x + 28 - width(mc, letter, BOLD) / 2, y + 24, accent);
        }
        String name = shown.getDisplayName().getString();
        while (name.length() > 1 && width(mc, name, BOLD) > 98) name = name.substring(0, name.length() - 1);
        text(g, mc, name, BOLD, x + 56, y + 10, 0xFFFFFFFF);
        text(g, mc, "HP: " + (int) Math.ceil(shown.getHealth()), BOLD, x + 56, y + 23, TEXT);

        float health = Math.max(0f, Math.min(1f, shown.getHealth() / shown.getMaxHealth()));
        barShown += (health - barShown) * 0.12f; // glides to the new value
        g.fill(x + 56, y + 39, x + 154, y + 47, 0xFF15161D);
        g.fill(x + 56, y + 39, x + 56 + Math.round(98 * barShown), y + 47, accent);
    }

    private static int panelList(GuiGraphics g, Minecraft mc, int x, int y, String title, int icon,
                                 Map<String, String> rows) {
        int body = rows.isEmpty() ? 7 : rows.size() * 12 + 6;
        panel(g, mc, x, y, 112, body, title, icon);
        int line = y + 24;
        for (Map.Entry<String, String> row : rows.entrySet()) {
            String name = row.getKey();
            int room = 96 - width(mc, row.getValue(), REGULAR);
            while (name.length() > 1 && width(mc, name, REGULAR) > room) name = name.substring(0, name.length() - 1);
            text(g, mc, name, REGULAR, x + 6, line, TEXT);
            text(g, mc, row.getValue(), REGULAR, x + 106 - width(mc, row.getValue(), REGULAR), line, TEXT);
            line += 12;
        }
        return y + 20 + body + 4;
    }

    private static void panel(GuiGraphics g, Minecraft mc, int x, int y, int w, int body, String title, int icon) {
        box(g, x, y, w, 20 + body, BODY);
        g.fill(x + 1, y + 20, x + w - 1, y + 21, RIM);
        text(g, mc, title, REGULAR, x + 6, y + 6, TEXT);
        icon(g, icon, x + w - 16, y + 5, TEXT);
    }

    private static void bar(GuiGraphics g, Minecraft mc, int x, int y, List<Part> parts, int accent) {
        int total = 4;
        for (Part p : parts) total += width(mc, p.text, REGULAR) + (p.icon < 0 ? 0 : 13) + 11;
        box(g, x, y, total, 20, FILL);
        int at = x + 7;
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            if (i > 0) g.fill(at - 6, y + 5, at - 5, y + 15, accent & 0x80FFFFFF);
            if (p.icon >= 0) {
                icon(g, p.icon, at, y + 5, TEXT);
                at += 13;
            }
            text(g, mc, p.text, REGULAR, at, y + 6, p.color);
            at += width(mc, p.text, REGULAR) + 11;
        }
    }

    /** A small box ending at {@code right}; returns where the next one to the left should end. */
    private static int chip(GuiGraphics g, Minecraft mc, int right, int y, int icon, String text) {
        int w = width(mc, text, REGULAR) + (icon < 0 ? 14 : 27);
        int x = right - w;
        box(g, x, y, w, 20, FILL);
        if (icon >= 0) icon(g, icon, x + 7, y + 5, TEXT);
        text(g, mc, text, REGULAR, x + (icon < 0 ? 7 : 20), y + 6, TEXT);
        return x - 6;
    }

    private static Component styled(String text, Style style) {
        return Component.literal(text).withStyle(style);
    }

    private static int width(Minecraft mc, String text, Style style) {
        return mc.font.width(styled(text, style));
    }

    private static void text(GuiGraphics g, Minecraft mc, String text, Style style, int x, int y, int color) {
        g.drawString(mc.font, styled(text, style), x, y, color, false);
    }

    private static void icon(GuiGraphics g, int icon, int x, int y, int color) {
        g.blit(RenderPipelines.GUI_TEXTURED, ICONS, x, y, icon * 32, 0, 10, 10, 32, 32, 384, 32, color);
    }

    /** A rounded box with a one-unit rim. */
    private static void box(GuiGraphics g, int x, int y, int w, int h, int fill) {
        rounded(g, x, y, w, h, 5, RIM);
        rounded(g, x + 1, y + 1, w - 2, h - 2, 4, fill);
    }

    private static void rounded(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        g.fill(x + r, y, x + w - r, y + h, color);
        g.fill(x, y + r, x + r, y + h - r, color);
        g.fill(x + w - r, y + r, x + w, y + h - r, color);
        for (int i = 0; i < 4; i++) {
            int right = i & 1, bottom = i >> 1;
            g.blit(RenderPipelines.GUI_TEXTURED, CORNER, x + right * (w - r), y + bottom * (h - r),
                    right * 32, bottom * 32, r, r, 32, 32, 64, 64, color);
        }
    }
}
