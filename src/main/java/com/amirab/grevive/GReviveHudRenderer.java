package com.amirab.grevive;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextCodecs;
import net.minecraft.text.TextColor;
import net.minecraft.util.Formatting;

import java.util.Optional;

public class GReviveHudRenderer {
    private static final int SEGMENT_COUNT = 8;
    private static final int SEGMENT_WIDTH = 13;
    private static final int SEGMENT_HEIGHT = 12;
    private static final int BORDER_SIZE = 1;
    private static final int BORDER_COLOR = 0xFF000000;

    private static final int[] GRADIENT_COLORS = new int[SEGMENT_COUNT];

    static {
        for (int i = 0; i < SEGMENT_COUNT; i++) {
            float t = i / (float) (SEGMENT_COUNT - 1);
            int r = Math.round(t * 76f);
            int g = Math.round(184f + t * 71f);
            int b = Math.round(t * 76f);
            GRADIENT_COLORS[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
    }

    private static boolean injectingFakeBar = false;
    private static int fallbackBarTicks = 0;
    private static int clearInjectedTextTicks = 0;
    private static String activeInjectedSlot = "";
    private static int pendingScreenshotFrames = 0;

    private static Text latestServerText = null;
    private static String latestServerSlot = "OVERLAY";
    private static long latestServerTextTime = 0L;

    public static boolean isInjectingFakeBar() {
        return injectingFakeBar;
    }

    public static void recordServerHudText(String slot, Text text) {
        if (text == null) return;
        String stripped = Formatting.strip(text.getString());
        if (stripped == null || stripped.isBlank()) return;

        latestServerText = text.copy();
        latestServerSlot = slot;
        latestServerTextTime = System.currentTimeMillis();
    }

    public static boolean looksLikeReviveBar(Text text) {
        if (text == null) return false;
        String raw = text.getString();
        if (raw == null || raw.isBlank()) return false;

        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if ((c >= '\uE000' && c <= '\uF8FF') || c == '█' || c == '▌' || c == '▎' || c == '■' || c == '▬' || c == '⬛' || c == '🟩') {
                return true;
            }
        }

        final boolean[] hasGreen = {false};
        text.visit((Style style, String part) -> {
            TextColor color = style.getColor();
            if (color != null) {
                int rgb = color.getRgb();
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (g > 130 && g > r + 40 && g > b + 40) {
                    hasGreen[0] = true;
                    return Optional.of(Boolean.TRUE);
                }
            }
            return Optional.empty();
        }, Style.EMPTY);

        return hasGreen[0];
    }

    public static boolean captureLatestBarIntoConfig(MinecraftClient client, GReviveConfig config) {
        if (latestServerText == null || client.world == null) return false;
        if ((System.currentTimeMillis() - latestServerTextTime) > 2500L) return false;

        try {
            JsonElement element = TextCodecs.CODEC.encodeStart(
                    client.world.getRegistryManager().getOps(JsonOps.INSTANCE),
                    latestServerText
            ).getOrThrow();
            String json = element.toString();
            if (json != null && !json.isBlank()) {
                config.capturedBarJson = json;
                config.capturedBarSlot = latestServerSlot;
                config.save();
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static void showBarAndMaybeScreenshot(MinecraftClient client, GReviveConfig config, boolean takeScreenshot) {
        Text clonedBar = deserializeCapturedBar(client, config);

        if (clonedBar != null) {
            injectingFakeBar = true;
            try {
                if ("SUBTITLE".equalsIgnoreCase(config.capturedBarSlot)) {
                    client.inGameHud.setTitle(Text.empty());
                    client.inGameHud.setSubtitle(clonedBar);
                    activeInjectedSlot = "SUBTITLE";
                } else {
                    client.inGameHud.setOverlayMessage(clonedBar, false);
                    activeInjectedSlot = "OVERLAY";
                }
            } finally {
                injectingFakeBar = false;
            }
            clearInjectedTextTicks = 25;
        } else {
            fallbackBarTicks = takeScreenshot ? 25 : 30;
        }

        if (takeScreenshot) {
            pendingScreenshotFrames = 2;
        }
    }

    private static Text deserializeCapturedBar(MinecraftClient client, GReviveConfig config) {
        if (config.capturedBarJson == null || config.capturedBarJson.isBlank() || client.world == null) {
            return null;
        }
        try {
            JsonElement element = JsonParser.parseString(config.capturedBarJson);
            return TextCodecs.CODEC.parse(
                    client.world.getRegistryManager().getOps(JsonOps.INSTANCE),
                    element
            ).getOrThrow();
        } catch (Exception ignored) {
            return null;
        }
    }

    public static void triggerScreenshotOnly() {
        pendingScreenshotFrames = 2;
    }

    public static void tick(MinecraftClient client) {
        if (fallbackBarTicks > 0) {
            fallbackBarTicks--;
        }
        if (clearInjectedTextTicks > 0) {
            clearInjectedTextTicks--;
            if (clearInjectedTextTicks == 0 && client.inGameHud != null) {
                injectingFakeBar = true;
                try {
                    if ("SUBTITLE".equals(activeInjectedSlot)) {
                        client.inGameHud.setSubtitle(Text.empty());
                    } else if ("OVERLAY".equals(activeInjectedSlot)) {
                        client.inGameHud.setOverlayMessage(Text.empty(), false);
                    }
                } finally {
                    injectingFakeBar = false;
                }
                activeInjectedSlot = "";
            }
        }
    }

    public static void render(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.options.hudHidden) return;

        if (fallbackBarTicks > 0) {
            int screenWidth = client.getWindow().getScaledWidth();
            int screenHeight = client.getWindow().getScaledHeight();

            int totalWidth = BORDER_SIZE + SEGMENT_COUNT * (SEGMENT_WIDTH + BORDER_SIZE);
            int totalHeight = SEGMENT_HEIGHT + (BORDER_SIZE * 2);

            int startX = (screenWidth - totalWidth) / 2;
            int startY = screenHeight - 59;

            context.fill(startX, startY, startX + totalWidth, startY + totalHeight, BORDER_COLOR);

            for (int i = 0; i < SEGMENT_COUNT; i++) {
                int segX = startX + BORDER_SIZE + i * (SEGMENT_WIDTH + BORDER_SIZE);
                int segY = startY + BORDER_SIZE;
                context.fill(segX, segY, segX + SEGMENT_WIDTH, segY + SEGMENT_HEIGHT, GRADIENT_COLORS[i]);
            }
        }

        if (pendingScreenshotFrames > 0) {
            pendingScreenshotFrames--;
            if (pendingScreenshotFrames == 0) {
                ScreenshotRecorder.saveScreenshot(
                        client.runDirectory,
                        null,
                        client.getFramebuffer(),
                        1,
                        ignored -> {}
                );
                if (fallbackBarTicks > 0) fallbackBarTicks = 3;
                if (clearInjectedTextTicks > 0) clearInjectedTextTicks = 4;
            }
        }
    }
}
