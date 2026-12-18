package com.nbk.uibridge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class BridgeConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("nbk_ui_bridge.json");

    // Module toggles
    public boolean enableMovementPhysics = true;
    public boolean enableDualCombat = true;
    public boolean enableAbodeGuard = true;
    public boolean enableVirtualGui = true;

    // Wave 3A — Movement physics
    public int tapShiftMaxTicks = 5;
    public double dashSpeedStage1 = 1.05;
    public double dashSpeedStage2 = 1.32;
    public double dashSpeedStage3 = 1.58;
    public double qgVerticalBoost = 0.62;
    public double qgForwardBoost = 0.78;

    // Wave 3A — Dual combat
    public int comboWindowTicks = 24;
    public int maxSkillSlots = 5;

    // Wave 3B — Circular Abode Guard
    public int abodeScanIntervalTicks = 40;
    public double abodeDefaultRadius = 32.0;

    // Wave 3C — Virtual GUI
    public boolean preferPolymerSgui = true;
    public boolean stripPuaTitleForBedrock = true;

    public void sanitize() {
        tapShiftMaxTicks = Math.max(2, Math.min(10, tapShiftMaxTicks));
        dashSpeedStage1 = Math.max(0.4, Math.min(2.5, dashSpeedStage1));
        dashSpeedStage2 = Math.max(0.5, Math.min(3.0, dashSpeedStage2));
        dashSpeedStage3 = Math.max(0.6, Math.min(3.5, dashSpeedStage3));
        qgVerticalBoost = Math.max(0.3, Math.min(1.5, qgVerticalBoost));
        qgForwardBoost = Math.max(0.3, Math.min(2.0, qgForwardBoost));
        comboWindowTicks = Math.max(10, Math.min(60, comboWindowTicks));
        maxSkillSlots = Math.max(1, Math.min(9, maxSkillSlots));
        abodeScanIntervalTicks = Math.max(10, Math.min(200, abodeScanIntervalTicks));
        abodeDefaultRadius = Math.max(8.0, Math.min(256.0, abodeDefaultRadius));
    }

    public static BridgeConfig load(Logger logger) {
        if (Files.exists(CONFIG_PATH)) {
            try {
                String raw = Files.readString(CONFIG_PATH, StandardCharsets.UTF_8);
                BridgeConfig loaded = GSON.fromJson(raw, BridgeConfig.class);
                if (loaded != null) {
                    loaded.sanitize();
                    loaded.save(logger);
                    return loaded;
                }
            } catch (Exception e) {
                logger.error("[NBK UI Bridge] Failed to load config, using defaults: {}", e.getMessage());
            }
        }
        BridgeConfig defaults = new BridgeConfig();
        defaults.sanitize();
        defaults.save(logger);
        return defaults;
    }

    public void save(Logger logger) {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(this) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            logger.error("[NBK UI Bridge] Failed to save config: {}", e.getMessage());
        }
    }
}
