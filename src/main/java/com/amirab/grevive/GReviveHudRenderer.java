package com.amirab.grevive;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.ScreenshotRecorder;

public class GReviveHudRenderer {
    private static final int SEGMENT_COUNT = 8;
    private static final int SEGMENT_WIDTH = 11;
    private static final int SEGMENT_HEIGHT = 10;
    private static final int BORDER_SIZE = 1;
    private static final int BORDER_COLOR = 0xFF062B06;

    // 8-step green gradient matching the exact screenshot (left: #00AF00 -> right: #55FF55)
    private static final int[] GRADIENT_COLORS = new int[SEGMENT_COUNT];

    static {
        for (int i = 0; i < SEGMENT_COUNT; i++) {
            float t = i / (float) (SEGMENT_COUNT - 1);
            int r = Math.round(t * 85f);
            int g = Math.round(175f + t * 80f);
            int b = Math.round(t * 85f);
            GRADIENT_COLORS[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
    }

    private static int barDisplayTicks = 0;
    private static int pendingScreenshotFrames = 0;

    public static void showBarAndMaybeScreenshot(boolean takeScreenshot) {
        barDisplayTicks = takeScreenshot ? 25 : 30;
        if (takeScreenshot) {
            pendingScreenshotFrames = 2;
        }
    }

    public static void triggerScreenshotOnly() {
        pendingScreenshotFrames = 2;
    }

    public static void tick() {
        if (barDisplayTicks > 0) {
            barDisplayTicks--;
        }
    }

    public static void render(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.options.hudHidden) return;

        if (barDisplayTicks > 0 || pendingScreenshotFrames > 0) {
            int screenWidth = client.getWindow().getScaledWidth();
            int screenHeight = client.getWindow().getScaledHeight();

            int totalWidth = BORDER_SIZE + SEGMENT_COUNT * (SEGMENT_WIDTH + BORDER_SIZE);
            int totalHeight = SEGMENT_HEIGHT + (BORDER_SIZE * 2);

            int startX = (screenWidth - totalWidth) / 2;
            int startY = screenHeight - 72;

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
                        client.getFramebuffer(),
                        ignored -> {}
                );
                barDisplayTicks = 3;
            }
        }
    }
}
