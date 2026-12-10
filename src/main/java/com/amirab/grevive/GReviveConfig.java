package com.amirab.grevive;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class GReviveConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("grevive_helper.json");

    public boolean modEnabled = true;
    public boolean autoSsEnabled = true;
    public String capturedBarJson = "";
    public String capturedBarSlot = "OVERLAY";
    public Set<String> blacklistedPlayers = new LinkedHashSet<>();
    public List<String> medicKeywords = new ArrayList<>(List.of(
            "medic", "مدیک", "ems", "doctor", "nurse", "پزشک"
    ));

    public static GReviveConfig load() {
        if (Files.exists(CONFIG_PATH)) {
            try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                GReviveConfig loaded = GSON.fromJson(reader, GReviveConfig.class);
                if (loaded != null) {
                    if (loaded.blacklistedPlayers == null) loaded.blacklistedPlayers = new LinkedHashSet<>();
                    if (loaded.capturedBarJson == null) loaded.capturedBarJson = "";
                    if (loaded.capturedBarSlot == null || loaded.capturedBarSlot.isBlank()) loaded.capturedBarSlot = "OVERLAY";
                    if (loaded.medicKeywords == null || loaded.medicKeywords.isEmpty()) {
                        loaded.medicKeywords = new ArrayList<>(List.of("medic", "مدیک", "ems", "doctor", "nurse", "پزشک"));
                    }
                    return loaded;
                }
            } catch (Exception ignored) {
            }
        }
        GReviveConfig fresh = new GReviveConfig();
        fresh.save();
        return fresh;
    }

    public void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException ignored) {
        }
    }

    public boolean addBlacklist(String name) {
        boolean added = blacklistedPlayers.add(name.toLowerCase(Locale.ROOT));
        if (added) save();
        return added;
    }

    public boolean removeBlacklist(String name) {
        boolean removed = blacklistedPlayers.remove(name.toLowerCase(Locale.ROOT));
        if (removed) save();
        return removed;
    }

    public boolean isBlacklisted(String name) {
        return blacklistedPlayers.contains(name.toLowerCase(Locale.ROOT));
    }
}
