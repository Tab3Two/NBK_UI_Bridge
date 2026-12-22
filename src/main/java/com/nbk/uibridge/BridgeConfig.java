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

    // === Wave 3A — Dash (8-way, Out-of-Combat 3-Stage vs In-Combat 2-Charge + No-Sprint) ===
    public int tapShiftMaxTicks = 5;

    // Out-of-combat 3-stage Dash (balanced to NTH stamina feel)
    public double dashOutSpeed1 = 1.05;
    public double dashOutSpeed2 = 1.32;
    public double dashOutSpeed3 = 1.64;
    public double dashOutHopVy = 0.14;
    public int dashOutDelay1 = 5;
    public int dashOutDelay2 = 6;
    public int dashOutDelay3 = 14;
    public int dashOutWindowTicks = 42;
    public int dashOutStam1 = 8;
    public int dashOutStam2 = 10;
    public int dashOutStam3 = 13;
    public int dashOutQi1 = 0;
    public int dashOutQi2 = 0;
    public int dashOutQi3 = 0;

    // In-combat Dash (shorter, 0.5s no-sprint lock, max 2 consecutive then cooldown)
    public double dashCombatSpeed = 0.80;
    public double dashCombatHopVy = 0.14;
    public int dashCombatNoSprintTicks = 10;
    public int dashCombatMaxConsecutive = 2;
    public int dashCombatDelayTicks = 5;
    public int dashCombatCooldownTicks = 24;
    public int dashCombatWindowTicks = 40;
    public int dashCombatStam = 10;
    public int dashCombatQi = 0;

    // === Wave 3A — Out-of-Combat Khinh Cong (Horizontal 2-Axis Yaw + Gentle Lift + Look-Up Ascend + Stage 5 Dai Khinh Cong) ===
    public double qgLaunchUpBoost = 1.05;
    public double qgLaunchFwdBoost = 0.40;
    public int qgLaunchStam = 10;

    public double qgFwd1 = 0.82;
    public double qgUp1 = 0.38;
    public int qgStam1 = 8;
    public int qgQi1 = 0;

    public double qgFwd2 = 0.96;
    public double qgUp2 = 0.42;
    public int qgStam2 = 9;
    public int qgQi2 = 3;

    public double qgFwd3 = 1.12;
    public double qgUp3 = 0.46;
    public int qgStam3 = 11;
    public int qgQi3 = 6;

    public double qgFwd4 = 1.28;
    public double qgUp4 = 0.50;
    public int qgStam4 = 13;
    public int qgQi4 = 10;

    // Stage 5: Dai Khinh Cong (requires accumulated charge points)
    public double qgFwd5 = 1.82;
    public double qgUp5 = 0.62;
    public int qgStam5 = 18;
    public int qgQi5 = 16;
    public int qgUltimateChargeRequired = 100;
    public int qgChargePerStage = 25;
    public int qgChargePerAirSec = 10;

    // Special Mid-Air Technique (Look Up <= -50 deg + Space: Thang Khong altitude boost + resets stage chain)
    public double qgSpecialUpBoost = 0.98;
    public double qgSpecialFwdBoost = 0.42;
    public int qgSpecialStam = 12;
    public int qgSpecialQi = 8;
    public int qgSpecialCooldownTicks = 12;
    public int qgSpecialChargeGain = 20;

    // === Wave 3A — In-Combat Khinh Cong (NTH Double-Space Forward Leap, 0 delay until stamina empty, locks damage skills) ===
    public int combatQgDoubleSpaceWindowTicks = 10;
    public double combatQgFwdBoost = 1.48;
    public double combatQgUpBoost = 0.42;
    public int combatQgStamCost = 14;
    public int combatQgSkillLockTicks = 14;

    // Khinh Cong glide, Quick Land & Wings bonus
    public int qgCooldownTicks = 6;
    public int qgSlowFallRefreshTicks = 18;
    public double qgQuickLandVy = -1.75;
    public double qgWingCostMult = 0.75;
    public double qgWingBoostMult = 1.25;

    // === NTH Stamina Economy (Vanilla Sprint + Water Walk + Progressive Ramp Regen) ===
    public boolean enableVanillaSprintStamina = true;
    public int sprintStamTickInterval = 7;   // -1 stamina every 7 ticks (~2.85/s, -30% vs v1.4) while sprinting
    public boolean enableWaterWalk = true;
    public int waterWalkStamTickInterval = 3; // -1 stamina every 3 ticks (~6.6/s) while running on water
    public int stamRegenDelayDash = 20;
    public int stamRegenDelayQg = 22;
    public int stamRegenDelaySprint = 16;
    public int stamRegenBasePerSec = 6;      // Phase 1 (0..2s)
    public int stamRegenMidPerSec = 12;      // Phase 2 (2..4s continuous rest)
    public int stamRegenMaxPerSec = 20;      // Phase 3 (>4s continuous rest / meditating)
    public int stamExhaustTicks = 40;

    // Gestures
    public int gestureTapWindowTicks = 16;
    public int gestureCooldownTicks = 10;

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
        tapShiftMaxTicks = clampInt(tapShiftMaxTicks, 2, 10);

        dashOutSpeed1 = clampDouble(dashOutSpeed1, 0.4, 2.5);
        dashOutSpeed2 = clampDouble(dashOutSpeed2, 0.5, 3.0);
        dashOutSpeed3 = clampDouble(dashOutSpeed3, 0.6, 3.5);
        dashOutHopVy = clampDouble(dashOutHopVy, 0.05, 0.6);
        dashOutDelay1 = clampInt(dashOutDelay1, 2, 40);
        dashOutDelay2 = clampInt(dashOutDelay2, 2, 40);
        dashOutDelay3 = clampInt(dashOutDelay3, 4, 80);
        dashOutWindowTicks = clampInt(dashOutWindowTicks, 12, 100);
        dashOutStam1 = clampInt(dashOutStam1, 0, 80);
        dashOutStam2 = clampInt(dashOutStam2, 0, 80);
        dashOutStam3 = clampInt(dashOutStam3, 0, 80);
        dashOutQi1 = clampInt(dashOutQi1, 0, 200);
        dashOutQi2 = clampInt(dashOutQi2, 0, 200);
        dashOutQi3 = clampInt(dashOutQi3, 0, 200);

        dashCombatSpeed = clampDouble(dashCombatSpeed, 0.3, 2.0);
        dashCombatHopVy = clampDouble(dashCombatHopVy, 0.05, 0.5);
        dashCombatNoSprintTicks = clampInt(dashCombatNoSprintTicks, 0, 60);
        dashCombatMaxConsecutive = clampInt(dashCombatMaxConsecutive, 1, 5);
        dashCombatDelayTicks = clampInt(dashCombatDelayTicks, 2, 40);
        dashCombatCooldownTicks = clampInt(dashCombatCooldownTicks, 6, 120);
        dashCombatWindowTicks = clampInt(dashCombatWindowTicks, 10, 120);
        dashCombatStam = clampInt(dashCombatStam, 0, 80);
        dashCombatQi = clampInt(dashCombatQi, 0, 200);

        qgLaunchUpBoost = clampDouble(qgLaunchUpBoost, 0.4, 2.0);
        qgLaunchFwdBoost = clampDouble(qgLaunchFwdBoost, 0.0, 1.5);
        qgFwd1 = clampDouble(qgFwd1, 0.2, 2.5);
        qgUp1 = clampDouble(qgUp1, 0.15, 1.5);
        qgFwd2 = clampDouble(qgFwd2, 0.2, 2.5);
        qgUp2 = clampDouble(qgUp2, 0.15, 1.5);
        qgFwd3 = clampDouble(qgFwd3, 0.2, 3.0);
        qgUp3 = clampDouble(qgUp3, 0.15, 1.6);
        qgFwd4 = clampDouble(qgFwd4, 0.2, 3.0);
        qgUp4 = clampDouble(qgUp4, 0.15, 1.8);
        qgFwd5 = clampDouble(qgFwd5, 0.4, 4.0);
        qgUp5 = clampDouble(qgUp5, 0.25, 2.0);

        qgUltimateChargeRequired = clampInt(qgUltimateChargeRequired, 20, 500);
        qgChargePerStage = clampInt(qgChargePerStage, 5, 100);
        qgChargePerAirSec = clampInt(qgChargePerAirSec, 0, 50);
        qgSpecialUpBoost = clampDouble(qgSpecialUpBoost, 0.4, 2.0);
        qgSpecialFwdBoost = clampDouble(qgSpecialFwdBoost, 0.0, 2.0);
        qgSpecialCooldownTicks = clampInt(qgSpecialCooldownTicks, 4, 80);
        qgSpecialChargeGain = clampInt(qgSpecialChargeGain, 0, 100);

        combatQgDoubleSpaceWindowTicks = clampInt(combatQgDoubleSpaceWindowTicks, 5, 20);
        combatQgFwdBoost = clampDouble(combatQgFwdBoost, 0.6, 3.0);
        combatQgUpBoost = clampDouble(combatQgUpBoost, 0.2, 1.2);
        combatQgStamCost = clampInt(combatQgStamCost, 1, 60);
        combatQgSkillLockTicks = clampInt(combatQgSkillLockTicks, 4, 40);

        qgCooldownTicks = clampInt(qgCooldownTicks, 2, 40);
        qgSlowFallRefreshTicks = clampInt(qgSlowFallRefreshTicks, 6, 60);
        qgQuickLandVy = clampDouble(qgQuickLandVy, -3.5, -0.6);
        qgWingCostMult = clampDouble(qgWingCostMult, 0.25, 1.0);
        qgWingBoostMult = clampDouble(qgWingBoostMult, 1.0, 2.0);

        sprintStamTickInterval = clampInt(sprintStamTickInterval, 2, 20);
        waterWalkStamTickInterval = clampInt(waterWalkStamTickInterval, 1, 20);
        stamRegenDelayDash = clampInt(stamRegenDelayDash, 0, 60);
        stamRegenDelayQg = clampInt(stamRegenDelayQg, 0, 60);
        stamRegenDelaySprint = clampInt(stamRegenDelaySprint, 0, 60);
        stamRegenBasePerSec = clampInt(stamRegenBasePerSec, 2, 40);
        stamRegenMidPerSec = clampInt(stamRegenMidPerSec, 4, 60);
        stamRegenMaxPerSec = clampInt(stamRegenMaxPerSec, 6, 80);
        stamExhaustTicks = clampInt(stamExhaustTicks, 10, 120);

        gestureTapWindowTicks = clampInt(gestureTapWindowTicks, 8, 30);
        gestureCooldownTicks = clampInt(gestureCooldownTicks, 4, 40);

        comboWindowTicks = clampInt(comboWindowTicks, 10, 60);
        maxSkillSlots = clampInt(maxSkillSlots, 1, 9);
        abodeScanIntervalTicks = clampInt(abodeScanIntervalTicks, 10, 200);
        abodeDefaultRadius = clampDouble(abodeDefaultRadius, 8.0, 256.0);
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static double clampDouble(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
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
