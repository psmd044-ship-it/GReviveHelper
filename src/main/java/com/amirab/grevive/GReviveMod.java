package com.amirab.grevive;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.scoreboard.Team;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GReviveMod implements ClientModInitializer {
    private static final Pattern REAL_REVIVE_PATTERN = Pattern.compile(
            "^\\[GRevive]\\s+You have revived\\s+(\\S+)\\s+and received\\s+(\\d+)\\$\\.?$"
    );

    private static final KeyBinding.Category KEY_CATEGORY = KeyBinding.Category.create(
            Identifier.of("grevivehelper", "main")
    );

    private static GReviveConfig config;
    private static KeyBinding reviveKey;
    private static final Random RANDOM = new Random();

    private static int sessionBalance = 0;
    private static int sessionRevives = 0;
    private static String lastRevivedPlayer = "";
    private static boolean injectingFakeMessage = false;

    private static int pendingFakeTriggerTicks = 0;
    private static int realReviveCooldownTicks = 0;

    private static long lastRealCaptureTime = 0L;
    private static String lastRealCaptureMsg = "";

    public static int getSessionBalance() {
        return sessionBalance;
    }

    public static void onRealReviveBarDetected() {
        pendingFakeTriggerTicks = 0;
        realReviveCooldownTicks = 60;
    }

    @Override
    public void onInitializeClient() {
        config = GReviveConfig.load();

        reviveKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.grevivehelper.revive",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_G,
                KEY_CATEGORY
        ));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> registerCommands(dispatcher));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            GReviveHudRenderer.tick(client);

            if (realReviveCooldownTicks > 0) {
                realReviveCooldownTicks--;
            }

            if (pendingFakeTriggerTicks > 0) {
                pendingFakeTriggerTicks--;
                if (pendingFakeTriggerTicks == 0 && client.player != null && client.currentScreen == null && config.modEnabled && realReviveCooldownTicks == 0) {
                    triggerFakeRevive(client);
                }
            }

            while (reviveKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null && config.modEnabled && realReviveCooldownTicks == 0 && pendingFakeTriggerTicks == 0) {
                    pendingFakeTriggerTicks = 8;
                }
            }
        });

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.of("grevivehelper", "revive_bar"),
                (drawContext, tickCounter) -> GReviveHudRenderer.render(drawContext)
        );

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                handleIncomingChat(message);
            }
        });

        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) -> {
            handleIncomingChat(message);
        });
    }

    private void handleIncomingChat(Text message) {
        if (injectingFakeMessage || message == null) return;

        String stripped = Formatting.strip(message.getString());
        if (stripped == null) return;
        stripped = stripped.trim();

        Matcher matcher = REAL_REVIVE_PATTERN.matcher(stripped);
        if (matcher.matches()) {
            pendingFakeTriggerTicks = 0;
            realReviveCooldownTicks = 60;

            long now = System.currentTimeMillis();
            if (stripped.equals(lastRealCaptureMsg) && (now - lastRealCaptureTime) < 1000L) {
                return;
            }
            lastRealCaptureTime = now;
            lastRealCaptureMsg = stripped;

            MinecraftClient client = MinecraftClient.getInstance();
            boolean wasEmpty = config.capturedBarJson == null || config.capturedBarJson.isBlank();
            boolean captured = GReviveHudRenderer.captureLatestBarIntoConfig(client, config);
            if (captured && wasEmpty && client.player != null) {
                client.player.sendMessage(
                        Text.literal("[GRevive] ").formatted(Formatting.GOLD, Formatting.BOLD)
                                .append(Text.literal("نوار اصلی سرور ضبط شد! از این به بعد حالت فیک دقیقاً عین سرور خواهد بود.").formatted(Formatting.GREEN)),
                        false
                );
            }

            int reward = 60;
            try {
                reward = Integer.parseInt(matcher.group(2));
            } catch (NumberFormatException ignored) {
            }

            sessionBalance += reward;
            sessionRevives++;

            if (config.autoSsEnabled) {
                GReviveHudRenderer.triggerScreenshotOnly();
            }
        }
    }

    private void triggerFakeRevive(MinecraftClient client) {
        String targetPlayer = pickRandomEligiblePlayer(client);
        if (targetPlayer == null) {
            if (client.player != null) {
                client.player.sendMessage(
                        Text.literal("[GRevive] ").formatted(Formatting.GOLD)
                                .append(Text.literal("هیچ پلیر آنلاین غیرمدیک/خارج از بلک‌لیست پیدا نشد!").formatted(Formatting.RED)),
                        true
                );
            }
            return;
        }

        lastRevivedPlayer = targetPlayer;
        sessionBalance += 60;
        sessionRevives++;

        MutableText reviveMsg = Text.empty()
                .append(Text.literal("[").formatted(Formatting.GRAY))
                .append(Text.literal("GRevive").formatted(Formatting.GOLD, Formatting.BOLD))
                .append(Text.literal("] ").formatted(Formatting.GRAY))
                .append(Text.literal("You have revived ").formatted(Formatting.GRAY))
                .append(Text.literal(targetPlayer).formatted(Formatting.YELLOW))
                .append(Text.literal(" and received ").formatted(Formatting.GRAY))
                .append(Text.literal("60$").formatted(Formatting.GREEN))
                .append(Text.literal(".").formatted(Formatting.GRAY));

        injectingFakeMessage = true;
        try {
            client.inGameHud.getChatHud().addMessage(reviveMsg);
        } finally {
            injectingFakeMessage = false;
        }

        GReviveHudRenderer.showBarAndMaybeScreenshot(client, config, config.autoSsEnabled);
    }

    private String pickRandomEligiblePlayer(MinecraftClient client) {
        if (client.getNetworkHandler() == null || client.player == null) return null;

        String selfName = client.player.getGameProfile().name();
        List<String> candidates = new ArrayList<>();

        for (PlayerListEntry entry : client.getNetworkHandler().getPlayerList()) {
            if (entry.getProfile() == null) continue;
            String name = entry.getProfile().name();
            if (name == null || name.isBlank()) continue;

            if (name.equalsIgnoreCase(selfName)) continue;
            if (config.isBlacklisted(name)) continue;
            if (isMedicPlayer(entry)) continue;

            candidates.add(name);
        }

        if (candidates.isEmpty()) return null;

        if (candidates.size() > 1 && !lastRevivedPlayer.isEmpty()) {
            List<String> nonRepeating = new ArrayList<>(candidates);
            nonRepeating.removeIf(p -> p.equalsIgnoreCase(lastRevivedPlayer));
            if (!nonRepeating.isEmpty()) {
                return nonRepeating.get(RANDOM.nextInt(nonRepeating.size()));
            }
        }

        return candidates.get(RANDOM.nextInt(candidates.size()));
    }

    private boolean isMedicPlayer(PlayerListEntry entry) {
        StringBuilder meta = new StringBuilder();

        Team team = entry.getScoreboardTeam();
        if (team != null) {
            if (team.getName() != null) meta.append(team.getName()).append(' ');
            if (team.getPrefix() != null) meta.append(team.getPrefix().getString()).append(' ');
            if (team.getSuffix() != null) meta.append(team.getSuffix().getString()).append(' ');
        }

        if (entry.getDisplayName() != null) {
            meta.append(entry.getDisplayName().getString());
        }

        String stripped = Formatting.strip(meta.toString());
        if (stripped == null || stripped.isBlank()) return false;

        String lower = stripped.toLowerCase(Locale.ROOT);
        for (String keyword : config.medicKeywords) {
            if (lower.contains(keyword.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private void registerCommands(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(ClientCommandManager.literal("grev")
                .then(ClientCommandManager.literal("on").executes(ctx -> {
                    config.modEnabled = true;
                    config.save();
                    sendFeedback(ctx.getSource(), "حالت ریوایو با دکمه G روشن شد.", Formatting.GREEN);
                    return 1;
                }))
                .then(ClientCommandManager.literal("off").executes(ctx -> {
                    config.modEnabled = false;
                    config.save();
                    sendFeedback(ctx.getSource(), "حالت ریوایو با دکمه G خاموش شد.", Formatting.RED);
                    return 1;
                }))
                .then(ClientCommandManager.literal("autoss")
                        .then(ClientCommandManager.literal("on").executes(ctx -> {
                            config.autoSsEnabled = true;
                            config.save();
                            sendFeedback(ctx.getSource(), "Auto-SS روشن شد (برای ریوایو فیک و واقعی).", Formatting.GREEN);
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("off").executes(ctx -> {
                            config.autoSsEnabled = false;
                            config.save();
                            sendFeedback(ctx.getSource(), "Auto-SS خاموش شد.", Formatting.YELLOW);
                            return 1;
                        }))
                )
                .then(ClientCommandManager.literal("reset").executes(ctx -> {
                    sessionBalance = 0;
                    sessionRevives = 0;
                    lastRevivedPlayer = "";
                    sendFeedback(ctx.getSource(), "بالانس اضافه‌شده و تعداد ریوایوها ریست شد (0$).", Formatting.AQUA);
                    return 1;
                }))
                .then(ClientCommandManager.literal("recapture").executes(ctx -> {
                    config.capturedBarJson = "";
                    config.save();
                    sendFeedback(ctx.getSource(), "حافظه نوار قبلی پاک شد. با اولین ریوایو واقعی، شکل نوار دوباره ضبط می‌شود.", Formatting.YELLOW);
                    return 1;
                }))
                .then(ClientCommandManager.literal("balance").executes(ctx -> {
                    sendFeedback(
                            ctx.getSource(),
                            "تعداد ریوایو: " + sessionRevives + " | بالانس اضافه‌شده: +" + sessionBalance + "$",
                            Formatting.GREEN
                    );
                    return 1;
                }))
                .then(ClientCommandManager.literal("status").executes(ctx -> {
                    String modState = config.modEnabled ? "روشن" : "خاموش";
                    String ssState = config.autoSsEnabled ? "روشن" : "خاموش";
                    String barState = (config.capturedBarJson != null && !config.capturedBarJson.isBlank()) ? "ضبط‌شده از سرور" : "پیش‌فرض";
                    sendFeedback(
                            ctx.getSource(),
                            "ماد: " + modState + " | Auto-SS: " + ssState + " | نوار: " + barState + " | بالانس: +" + sessionBalance + "$",
                            Formatting.GOLD
                    );
                    return 1;
                }))
                .then(ClientCommandManager.literal("blacklist")
                        .then(ClientCommandManager.literal("add")
                                .then(ClientCommandManager.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestOnlinePlayers(builder))
                                        .executes(ctx -> {
                                            String name = StringArgumentType.getString(ctx, "player");
                                            if (config.addBlacklist(name)) {
                                                sendFeedback(ctx.getSource(), "پلیر " + name + " به بلک‌لیست اضافه شد.", Formatting.GREEN);
                                            } else {
                                                sendFeedback(ctx.getSource(), "این پلیر از قبل در بلک‌لیست بود.", Formatting.YELLOW);
                                            }
                                            return 1;
                                        })
                                )
                        )
                        .then(ClientCommandManager.literal("remove")
                                .then(ClientCommandManager.argument("player", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestBlacklistedPlayers(builder))
                                        .executes(ctx -> {
                                            String name = StringArgumentType.getString(ctx, "player");
                                            if (config.removeBlacklist(name)) {
                                                sendFeedback(ctx.getSource(), "پلیر " + name + " از بلک‌لیست حذف شد.", Formatting.GREEN);
                                            } else {
                                                sendFeedback(ctx.getSource(), "این پلیر در بلک‌لیست پیدا نشد.", Formatting.RED);
                                            }
                                            return 1;
                                        })
                                )
                        )
                        .then(ClientCommandManager.literal("list").executes(ctx -> {
                            if (config.blacklistedPlayers.isEmpty()) {
                                sendFeedback(ctx.getSource(), "بلک‌لیست خالی است.", Formatting.GRAY);
                            } else {
                                sendFeedback(ctx.getSource(), "لیست سیاه: " + String.join(", ", config.blacklistedPlayers), Formatting.YELLOW);
                            }
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("clear").executes(ctx -> {
                            config.blacklistedPlayers.clear();
                            config.save();
                            sendFeedback(ctx.getSource(), "کل بلک‌لیست پاک شد.", Formatting.GREEN);
                            return 1;
                        }))
                )
        );
    }

    private CompletableFuture<Suggestions> suggestOnlinePlayers(SuggestionsBuilder builder) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.getNetworkHandler() != null) {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (PlayerListEntry entry : client.getNetworkHandler().getPlayerList()) {
                if (entry.getProfile() != null && entry.getProfile().name() != null) {
                    String name = entry.getProfile().name();
                    if (name.toLowerCase(Locale.ROOT).startsWith(remaining)) {
                        builder.suggest(name);
                    }
                }
            }
        }
        return builder.buildFuture();
    }

    private CompletableFuture<Suggestions> suggestBlacklistedPlayers(SuggestionsBuilder builder) {
        String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
        for (String name : config.blacklistedPlayers) {
            if (name.startsWith(remaining)) {
                builder.suggest(name);
            }
        }
        return builder.buildFuture();
    }

    private void sendFeedback(FabricClientCommandSource source, String text, Formatting color) {
        source.sendFeedback(
                Text.literal("[GRevive] ").formatted(Formatting.GOLD, Formatting.BOLD)
                        .append(Text.literal(text).formatted(color))
        );
    }
                                            }
