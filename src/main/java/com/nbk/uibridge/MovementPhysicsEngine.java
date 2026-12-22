package com.nbk.uibridge;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Wave 3A v3 — Nghich Thuy Han Movement, Water-Walk & Progressive Stamina Engine.
 * - Out-of-Combat 8-way 3-Stage Dash (with 4-tick ground-grace so 3rd stage never drops!).
 * - In-Combat 8-way Dash (shorter, 0.5s no-sprint lock, max 2 consecutive -> cooldown).
 * - Out-of-Combat Khinh Cong:
 *     * Ground + Look Up (-50 deg) + Hold Shift + Space -> Dang Khong (launch!)
 *     * Mid-air + Look Up (-50 deg) + Space -> Thang Khong (altitude boost + reset chain!)
 *     * Mid-air + Space (Level/Down) -> Stages 1..4 (2-Axis Horizontal Yaw + gentle Y lift) + Stage 5 Dai Khinh Cong (when charge == 100)
 *     * Mid-air + Shift/Ctrl -> Instant Quick Land (100% fall damage immunity!)
 * - In-Combat Khinh Cong:
 *     * Double-Space -> Long fast forward leap, 0 delay until stamina empty, locks damage skills!
 * - Underwater Safe: Khinh Cong disabled underwater; Water-Walk runs ONLY while sprinting above water (never breaks vanilla swimming!).
 * - NTH Stamina Economy: Vanilla sprint drains stamina + progressive resting regen ramp (Phase 1 -> 2 -> 3).
 */
public class MovementPhysicsEngine {
    private static final class MoveState {
        boolean wasShift;
        boolean wasJump;
        boolean wasSprint;
        int shiftHoldTicks;
        int airTicks;
        int groundGraceTicks;
        int qgLaunchGraceTicks;

        // Out-of-combat 3-stage Dash
        int dashCooldown;
        int dashStage;
        int dashWindowTicks;

        // In-combat Dash
        int combatDashCount;
        int combatDashWindow;
        int combatDashCooldown;
        int noSprintTicks;

        // In-combat Khinh Cong (Double-Space leap)
        int doubleSpaceWindow;
        int combatQgLockTicks;

        // Out-of-combat Khinh Cong (5 stages + Dai Khinh Cong + Look-Up Ascend + Quick Land)
        int qgStage;
        int qgCooldown;
        int qgSpecialCooldown;
        boolean qgActive;
        boolean qgQuickLanding;
        boolean noFallDamage;
        int landingGraceTicks;
        int airChargeTicks;

        // Water-walk & Sprint stamina counters
        int sprintDrainCounter;
        int waterWalkDrainCounter;

        // Progressive NTH Stamina Regen
        int stamTickCounter;
        int regenDelayTicks;
        int restStreakTicks;
        double regenAccumulator;
        int exhaustTicks;
        int fullStamTicks;
        boolean wasExhausted;
        boolean wasHudVisible;
        ServerBossEvent stamGaugeBar;
        ServerBossEvent qgBossBar;

        // 2x / 3x Shift Gesture state
        int gestureTaps;
        int gestureWindowTicks;
        int gestureZone;
        int gestureCooldown;
    }

    private final BridgeConfig config;
    private final DualCombatEngine combatEngine;
    private final VirtualGuiBridge guiBridge;
    private final Map<UUID, MoveState> states = new HashMap<>();

    public MovementPhysicsEngine(BridgeConfig config, DualCombatEngine combatEngine, VirtualGuiBridge guiBridge) {
        this.config = config;
        this.combatEngine = combatEngine;
        this.guiBridge = guiBridge;
    }

    public void onServerTick(MinecraftServer server) {
        if (!config.enableMovementPhysics) return;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator()) {
                states.remove(player.getUUID());
                continue;
            }
            MoveState st = states.computeIfAbsent(player.getUUID(), id -> new MoveState());
            VersionCompat.PlayerKeys keys = VersionCompat.readClientKeys(player);

            tickStamina(server, player, st);
            tickGestures(server, player, st, keys);

            if (player.getAbilities().flying) {
                resetAirState(server, player, st);
                st.wasShift = keys.shift();
                st.wasJump = keys.jump();
                st.wasSprint = keys.sprint();
                continue;
            }
            tickMovement(server, player, st, keys);
        }
    }

    public void onPlayerDisconnect(UUID uuid) {
        MoveState st = states.remove(uuid);
        if (st != null) {
            if (st.stamGaugeBar != null) {
                st.stamGaugeBar.removeAllPlayers();
                st.stamGaugeBar.setVisible(false);
            }
            if (st.qgBossBar != null) {
                st.qgBossBar.removeAllPlayers();
                st.qgBossBar.setVisible(false);
            }
        }
    }

    private void resetAirState(MinecraftServer server, ServerPlayer player, MoveState st) {
        st.airTicks = 0;
        st.qgStage = 0;
        st.qgActive = false;
        st.qgQuickLanding = false;
        st.qgLaunchGraceTicks = 0;
        st.noFallDamage = false;
        st.combatQgLockTicks = 0;
        VersionCompat.setScore(server, player.getScoreboardName(), "eg.qg_stage", 0);
    }

    // =========================================================================
    // 1. NTH PROGRESSIVE STAMINA ENGINE (+ VANILLA SPRINT DRAIN)
    // =========================================================================
    private void tickStamina(MinecraftServer server, ServerPlayer player, MoveState st) {
        st.stamTickCounter++;
        String name = player.getScoreboardName();
        int stamMax = Math.max(100, VersionCompat.getScore(server, name, "eg.stam_max", 100));
        int stam = VersionCompat.getScore(server, name, "eg.stam", stamMax);
        if (stam < 0) stam = 0;
        if (stam > stamMax) stam = stamMax;

        int sbDelay = VersionCompat.getScore(server, name, "eg.stam_regen_d", 0);
        if (sbDelay > st.regenDelayTicks) st.regenDelayTicks = sbDelay;
        int sbExhaust = VersionCompat.getScore(server, name, "eg.stam_exhaust", 0);
        if (sbExhaust > st.exhaustTicks) {
            st.exhaustTicks = sbExhaust;
            st.wasExhausted = true;
        }

        // Vanilla Sprint Stamina Drain (when not flying, not underwater, not Creative)
        boolean vanillaSprinting = config.enableVanillaSprintStamina
                && !player.isCreative()
                && !player.getAbilities().flying
                && !player.isInWater()
                && !player.isSwimming()
                && player.isSprinting();

        if (vanillaSprinting) {
            if (st.exhaustTicks > 0 || stam <= 0) {
                player.setSprinting(false);
            } else {
                st.sprintDrainCounter++;
                st.restStreakTicks = 0;
                if (st.sprintDrainCounter >= config.sprintStamTickInterval) {
                    st.sprintDrainCounter = 0;
                    stam = Math.max(0, stam - 1);
                    st.regenDelayTicks = Math.max(st.regenDelayTicks, config.stamRegenDelaySprint);
                    st.fullStamTicks = 0;
                    if (stam == 0) {
                        player.setSprinting(false);
                        st.exhaustTicks = config.stamExhaustTicks;
                        st.wasExhausted = true;
                    }
                }
            }
        } else {
            st.sprintDrainCounter = 0;
        }

        if (st.regenDelayTicks > 0) {
            st.regenDelayTicks--;
            st.restStreakTicks = 0;
            st.regenAccumulator = 0.0;
        } else if (stam < stamMax && !vanillaSprinting) {
            // Progressive NTH Stamina Regen Ramp (Phase 1 -> Phase 2 -> Phase 3!)
            boolean meditating = VersionCompat.getScore(server, name, "eg.auto_cultivate", 0) == 1;
            st.restStreakTicks = meditating ? 100 : Math.min(120, st.restStreakTicks + 1);
            int sEnd = Math.max(0, VersionCompat.getScore(server, name, "eg.s_end", 0));

            double ratePerSec;
            if (st.restStreakTicks >= 80) {
                ratePerSec = config.stamRegenMaxPerSec + (sEnd / 18.0);
            } else if (st.restStreakTicks >= 40) {
                ratePerSec = config.stamRegenMidPerSec + (sEnd / 24.0);
            } else {
                ratePerSec = config.stamRegenBasePerSec + (sEnd / 30.0);
            }
            st.regenAccumulator += (ratePerSec / 20.0);
            if (st.regenAccumulator >= 1.0) {
                int gain = (int) Math.floor(st.regenAccumulator);
                st.regenAccumulator -= gain;
                stam = Math.min(stamMax, stam + gain);
            }
        }

        if (st.exhaustTicks > 1) {
            st.exhaustTicks--;
        }
        int unlockThreshold = (int) Math.ceil(stamMax * 0.30);
        if (st.exhaustTicks > 0 && ((st.exhaustTicks <= 1 && stam >= unlockThreshold) || stam >= stamMax)) {
            st.exhaustTicks = 0;
        }

        if (st.exhaustTicks == 0 && st.wasExhausted) {
            st.wasExhausted = false;
            playSound(player, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.65f, 1.6f);
            VersionCompat.sendActionBar(player,
                    Component.literal("✦ [Hồi Khí] Thể Lực đã phục hồi!").withStyle(ChatFormatting.AQUA));
        }

        boolean hudVisible;
        if (stam >= stamMax && st.exhaustTicks == 0) {
            if (st.fullStamTicks < 35) st.fullStamTicks++;
            int showLeft = Math.max(0, 30 - st.fullStamTicks);
            VersionCompat.setScore(server, name, "eg.stam_show_t", showLeft);
            hudVisible = showLeft > 0;
        } else {
            st.fullStamTicks = 0;
            VersionCompat.setScore(server, name, "eg.stam_show_t", 30);
            hudVisible = true;
        }

        VersionCompat.setScore(server, name, "eg.stam", stam);
        VersionCompat.setScore(server, name, "eg.stam_regen_d", st.regenDelayTicks);
        VersionCompat.setScore(server, name, "eg.stam_exhaust", st.exhaustTicks);

        int qgCharge = VersionCompat.getScore(server, name, "eg.qg_charge", 0);
        boolean showStamHud = hudVisible;
        boolean showQgHud = st.qgActive;
        if (st.stamTickCounter % 2 == 0 || !showStamHud || !showQgHud) {
            updateStaminaGaugeBar(server, player, st, stam, stamMax, showStamHud);
            updateKhinhCongBossBar(player, st, qgCharge, showQgHud);
        }
        st.wasHudVisible = hudVisible;
    }

    /**
     * Separate Stamina Hex/Ring Gauge Bossbar (upper-right 1/4, NEVER overlaps Dai Khinh Cong text!).
     */
    private void updateStaminaGaugeBar(MinecraftServer server, ServerPlayer player, MoveState st, int stam, int stamMax, boolean visible) {
        if (!visible) {
            if (st.stamGaugeBar != null) {
                st.stamGaugeBar.removePlayer(player);
                st.stamGaugeBar.setVisible(false);
            }
            return;
        }
        if (st.stamGaugeBar == null) {
            st.stamGaugeBar = new ServerBossEvent(
                    UUID.randomUUID(),
                    Component.empty(),
                    BossEvent.BossBarColor.WHITE,
                    BossEvent.BossBarOverlay.PROGRESS
            );
        }

        int step = Math.max(0, Math.min(12, (int) Math.round((stam * 12.0) / Math.max(1, stamMax))));
        int style = VersionCompat.getScore(server, player.getScoreboardName(), "eg.stam_style", 0);
        int row = (st.exhaustTicks > 0) ? 2 : (step <= 4 ? 1 : 0);
        if (style == 1) row += 3;
        char glyph = (char) (0xE600 + (row * 16) + step);

        MutableComponent title = Component.empty();
        if (!VersionCompat.isBedrockPlayer(player)) {
            Style topFont = VersionCompat.applyFont(Style.EMPTY.withColor(ChatFormatting.WHITE), "er_gen", "stamina_top");
            title.append(Component.literal("\uE680" + glyph + "\uE681").withStyle(topFont));
        } else {
            ChatFormatting stamCol = (st.exhaustTicks > 0) ? ChatFormatting.RED
                    : (step <= 4 ? ChatFormatting.YELLOW : ChatFormatting.AQUA);
            title.append(Component.literal("⚡ " + stam + "/" + stamMax).withStyle(stamCol, ChatFormatting.BOLD));
        }

        st.stamGaugeBar.setName(title);
        st.stamGaugeBar.setColor(BossEvent.BossBarColor.WHITE);
        st.stamGaugeBar.setProgress(0.0f);
        st.stamGaugeBar.setVisible(true);
        if (!st.stamGaugeBar.getPlayers().contains(player)) {
            st.stamGaugeBar.addPlayer(player);
        }
    }

    /**
     * Separate Dai Khinh Cong Bossbar — STRICTLY visible ONLY while actively in Khinh Cong (st.qgActive == true)!
     */
    private void updateKhinhCongBossBar(ServerPlayer player, MoveState st, int qgCharge, boolean visible) {
        if (!visible) {
            if (st.qgBossBar != null) {
                st.qgBossBar.removePlayer(player);
                st.qgBossBar.setVisible(false);
            }
            return;
        }
        if (st.qgBossBar == null) {
            st.qgBossBar = new ServerBossEvent(
                    UUID.randomUUID(),
                    Component.empty(),
                    BossEvent.BossBarColor.GREEN,
                    BossEvent.BossBarOverlay.PROGRESS
            );
        }

        boolean ready = qgCharge >= config.qgUltimateChargeRequired;
        Component label = ready
                ? Component.literal("★ ĐẠI KHINH CÔNG SẴN SÀNG! (Nhảy Space → Thức 5)").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                : Component.literal("★ Đại Khinh Công " + buildChargeBar(qgCharge, config.qgUltimateChargeRequired)).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD);

        float progress = Math.max(0.0f, Math.min(1.0f, (float) qgCharge / Math.max(1, config.qgUltimateChargeRequired)));
        st.qgBossBar.setName(label);
        st.qgBossBar.setColor(ready ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.GREEN);
        st.qgBossBar.setProgress(progress);
        st.qgBossBar.setVisible(true);
        if (!st.qgBossBar.getPlayers().contains(player)) {
            st.qgBossBar.addPlayer(player);
        }
    }

    // =========================================================================
    // 2. 2x / 3x SHIFT 3-ZONE GESTURE ENGINE
    // =========================================================================
    private void tickGestures(MinecraftServer server, ServerPlayer player, MoveState st, VersionCompat.PlayerKeys keys) {
        if (st.gestureCooldown > 0) st.gestureCooldown--;
        if (st.gestureWindowTicks > 0) st.gestureWindowTicks--;

        String name = player.getScoreboardName();
        boolean cultivating = VersionCompat.getScore(server, name, "eg.auto_cultivate", 0) == 1;
        boolean shiftEdge = keys.shift() && !st.wasShift;
        boolean movingInput = keys.forward() || keys.backward() || keys.left() || keys.right();
        int dashKeyMode = VersionCompat.getScore(server, name, "eg.dash_key_mode", 0);

        boolean allowGesture = !(dashKeyMode == 0 && movingInput && player.onGround()) && !st.qgActive;
        if (!allowGesture || cultivating) {
            st.gestureTaps = 0;
            st.gestureWindowTicks = 0;
            return;
        }

        float pitch = player.getXRot();
        int curZone = (pitch <= -55.0f) ? 1 : ((pitch >= 55.0f) ? 3 : 2);

        if (shiftEdge && st.gestureCooldown == 0) {
            if (st.gestureWindowTicks == 0 || st.gestureZone != curZone) {
                st.gestureTaps = 1;
            } else {
                st.gestureTaps++;
            }
            st.gestureZone = curZone;
            st.gestureWindowTicks = config.gestureTapWindowTicks;

            if (st.gestureTaps >= 3) {
                int z = st.gestureZone;
                st.gestureTaps = 0;
                st.gestureWindowTicks = 0;
                st.gestureCooldown = config.gestureCooldownTicks;
                dispatchGesture(server, player, 3, z);
                return;
            }
        }

        if (st.gestureWindowTicks == 0 && st.gestureTaps == 2) {
            int z = st.gestureZone;
            st.gestureTaps = 0;
            st.gestureCooldown = config.gestureCooldownTicks;
            dispatchGesture(server, player, 2, z);
        } else if (st.gestureWindowTicks == 0 && st.gestureTaps == 1) {
            st.gestureTaps = 0;
        }
    }

    private void dispatchGesture(MinecraftServer server, ServerPlayer player, int taps, int zone) {
        String name = player.getScoreboardName();
        if (zone == 1) {
            if (taps == 3) {
                VersionCompat.setScore(server, name, "eg_eye", 1);
            } else {
                int eyeActive = VersionCompat.getScore(server, name, "eg.eye_active", 0);
                if (eyeActive == 1) {
                    VersionCompat.setScore(server, name, "eg_eye", 2);
                } else {
                    VersionCompat.sendChat(player, Component.literal("[👁 Pháp Nhãn] Nhìn lên trời + nháy 3x Shift để Bật Pháp Nhãn trước!")
                            .withStyle(ChatFormatting.YELLOW));
                }
            }
        } else if (zone == 2) {
            if (taps == 2) {
                VersionCompat.setScore(server, name, "eg_wings", 1);
            } else {
                combatEngine.toggleCombatMode(player);
            }
        } else if (zone == 3) {
            if (taps == 2) {
                guiBridge.openMenu(player, "hub");
            } else {
                VersionCompat.setScore(server, name, "eg_skills", 1);
            }
        }
    }

    // =========================================================================
    // 3. DASH (8-WAY), KHINH CONG (OUT vs COMBAT) & WATER WALK
    // =========================================================================
    private void tickMovement(MinecraftServer server, ServerPlayer player, MoveState st, VersionCompat.PlayerKeys keys) {
        String name = player.getScoreboardName();

        if (st.dashCooldown > 0) st.dashCooldown--;
        if (st.dashWindowTicks > 0) {
            st.dashWindowTicks--;
            if (st.dashWindowTicks == 0) st.dashStage = 0;
        }
        if (st.combatDashCooldown > 0) st.combatDashCooldown--;
        if (st.combatDashWindow > 0) {
            st.combatDashWindow--;
            if (st.combatDashWindow == 0) st.combatDashCount = 0;
        }
        if (st.doubleSpaceWindow > 0) st.doubleSpaceWindow--;
        if (st.combatQgLockTicks > 0) {
            st.combatQgLockTicks--;
            VersionCompat.setScore(server, name, "eg.qg_lock", st.combatQgLockTicks > 0 ? 1 : 0);
        }
        if (st.qgCooldown > 0) st.qgCooldown--;
        if (st.qgLaunchGraceTicks > 0) st.qgLaunchGraceTicks--;
        if (st.qgSpecialCooldown > 0) st.qgSpecialCooldown--;

        if (st.noSprintTicks > 0) {
            st.noSprintTicks--;
            if (player.isSprinting()) player.setSprinting(false);
            VersionCompat.setScore(server, name, "eg.nosprint_t", st.noSprintTicks);
        }

        // Strict underwater/swimming guard: NEVER interfere with vanilla swimming or surface swimming!
        boolean inWaterOrSwim = player.isInWater() || player.isSwimming() || player.isUnderWater();
        if (inWaterOrSwim) {
            if (st.qgActive) {
                st.qgActive = false;
                player.removeEffect(MobEffects.SLOW_FALLING);
            }
            st.qgQuickLanding = false;
            st.airTicks = 0;
            st.qgStage = 0;
            VersionCompat.setScore(server, name, "eg.qg_stage", 0);
            st.wasShift = keys.shift();
            st.wasJump = keys.jump();
            st.wasSprint = keys.sprint();
            return;
        }

        // Water Walking (Thuy Thuong Phieu): ONLY when sprinting above water surface (never breaks swimming!)
        boolean waterWalking = tryTickWaterWalk(server, player, st, keys);

        boolean onGround = player.onGround() || waterWalking;
        if (st.noFallDamage) {
            player.resetFallDistance();
        }
        if (onGround) {
            if (st.qgQuickLanding) {
                st.qgQuickLanding = false;
                playLandingShockwave(player);
            }
            if (st.qgLaunchGraceTicks == 0) {
                if (st.qgActive) {
                    st.qgActive = false;
                    player.removeEffect(MobEffects.SLOW_FALLING);
                }
                if (st.noFallDamage) {
                    st.landingGraceTicks++;
                    if (st.landingGraceTicks >= 5) {
                        st.noFallDamage = false;
                        st.landingGraceTicks = 0;
                    }
                }
                st.airTicks = 0;
                st.airChargeTicks = 0;
                st.groundGraceTicks = 5;
                if (st.qgStage != 0) {
                    st.qgStage = 0;
                    VersionCompat.setScore(server, name, "eg.qg_stage", 0);
                }
            } else {
                st.airTicks++;
            }
        } else {
            st.airTicks++;
            if (st.groundGraceTicks > 0) st.groundGraceTicks--;
            st.landingGraceTicks = 0;

            if (st.qgActive && !st.qgQuickLanding) {
                if (st.airTicks % 10 == 0) {
                    player.addEffect(new MobEffectInstance(
                            MobEffects.SLOW_FALLING, config.qgSlowFallRefreshTicks, 0, true, false, false));
                }
                st.airChargeTicks++;
                if (st.airChargeTicks >= 20 && config.qgChargePerAirSec > 0) {
                    st.airChargeTicks = 0;
                    addQgCharge(server, name, config.qgChargePerAirSec);
                }
            }
        }

        // Track Tap-Shift
        if (keys.shift()) {
            st.shiftHoldTicks = Math.min(100, st.shiftHoldTicks + 1);
        }
        boolean tapShiftReleased = !keys.shift() && st.wasShift
                && st.shiftHoldTicks >= 1 && st.shiftHoldTicks <= config.tapShiftMaxTicks;
        if (!keys.shift()) {
            st.shiftHoldTicks = 0;
        }

        boolean movingInput = keys.forward() || keys.backward() || keys.left() || keys.right();
        int dashKeyMode = VersionCompat.getScore(server, name, "eg.dash_key_mode", 0);
        boolean cultivating = VersionCompat.getScore(server, name, "eg.auto_cultivate", 0) == 1;
        boolean inCombat = VersionCompat.getScore(server, name, "eg.mov_combat", 0) > 0;

        boolean dashTriggered = false;
        if (dashKeyMode == 0 && tapShiftReleased && movingInput) {
            dashTriggered = true;
        } else if (dashKeyMode == 1 && !keys.shift() && keys.sprint() && !st.wasSprint) {
            dashTriggered = true;
        } else if (dashKeyMode == 2 && !keys.shift() && keys.sprint() != st.wasSprint) {
            dashTriggered = true;
        }

        boolean jumpEdge = keys.jump() && !st.wasJump;
        boolean shiftEdge = keys.shift() && !st.wasShift;

        if (!cultivating) {
            // A. Ground 8-way Dash (with 4-tick ground-grace for Stage 2 & 3 so 3-stage combo NEVER drops!)
            boolean canGroundDash = onGround || (st.dashWindowTicks > 0 && st.airTicks <= 4 && !st.qgActive);
            if (dashTriggered && canGroundDash) {
                if (inCombat) {
                    executeCombatDash(server, player, st, keys);
                } else {
                    executeOutOfCombatDash(server, player, st, keys);
                }
            }

            // B. IN-COMBAT KHINH CONG: Double-Space forward leap (0 delay until stamina empty, locks damage skills!)
            if (inCombat && jumpEdge) {
                if (st.doubleSpaceWindow > 0) {
                    st.doubleSpaceWindow = 0;
                    executeCombatDoubleSpaceLeap(server, player, st);
                } else {
                    st.doubleSpaceWindow = config.combatQgDoubleSpaceWindowTicks;
                }
            }
            // C. OUT-OF-COMBAT KHINH CONG (strictly requires Dang Khong launch first!)
            else if (!inCombat) {
                st.doubleSpaceWindow = 0;
                // C1. Ground Launch (Dang Khong): Ground (or 5-tick grace) + Look Up (<= -22 deg) + Hold Shift + Space
                if (jumpEdge && (onGround || st.groundGraceTicks > 0) && keys.shift() && player.getXRot() <= -22.0f && st.qgCooldown == 0 && !st.qgActive) {
                    executeGroundLaunch(server, player, st);
                }
                // C2. Mid-Air Space (ONLY when st.qgActive == true — prevents accidental double-space flight!):
                //     - If Dai Khinh Cong is 100% charged -> IMMEDIATELY trigger Stage 5 (no need for stages 1..4!)
                //     - Look Up (<= -35 deg) + Space -> Special Ascend (Thang Khong: altitude boost + reset chain!)
                //     - Level / Down (> -35 deg) + Space -> Stages 1..4 (2-Axis Yaw + gentle Y lift)
                else if (jumpEdge && !onGround && st.qgActive && st.airTicks >= 2 && st.qgCooldown == 0) {
                    int charge = VersionCompat.getScore(server, name, "eg.qg_charge", 0);
                    if (charge >= config.qgUltimateChargeRequired) {
                        executeKhinhCongStage(server, player, st);
                    } else if (player.getXRot() <= -35.0f && st.qgSpecialCooldown == 0) {
                        executeSpecialAscend(server, player, st);
                    } else if (st.qgStage < 5) {
                        executeKhinhCongStage(server, player, st);
                    }
                }

                // C3. Instant Quick Land (Dap Nhanh): Press Shift or Ctrl anytime in mid-air while in Khinh Cong!
                boolean quickLandTrigger = shiftEdge || (!keys.shift() && keys.sprint() && !st.wasSprint);
                if (!onGround && (st.qgActive || st.qgStage > 0) && st.qgLaunchGraceTicks == 0 && !st.qgQuickLanding && quickLandTrigger) {
                    executeQuickLand(server, player, st);
                }
            }
        }

        st.wasShift = keys.shift();
        st.wasJump = keys.jump();
        st.wasSprint = keys.sprint();
    }

    // --- Water Walking (Thuy Thuong Phieu, 0 impact on vanilla swimming!) ---
    private boolean tryTickWaterWalk(MinecraftServer server, ServerPlayer player, MoveState st, VersionCompat.PlayerKeys keys) {
        if (!config.enableWaterWalk || keys.shift() || !player.isSprinting() || st.qgQuickLanding) {
            st.waterWalkDrainCounter = 0;
            return false;
        }
        String name = player.getScoreboardName();
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        int exhaust = VersionCompat.getScore(server, name, "eg.stam_exhaust", 0);
        if (exhaust > 0 || stam < 2) {
            st.waterWalkDrainCounter = 0;
            return false;
        }
        if (!(player.level() instanceof ServerLevel sl)) return false;

        BlockPos below = BlockPos.containing(player.getX(), player.getY() - 0.18, player.getZ());
        BlockPos body = BlockPos.containing(player.getX(), player.getY() + 0.45, player.getZ());
        boolean waterBelow = sl.getFluidState(below).is(Fluids.WATER) || sl.getFluidState(below).is(Fluids.FLOWING_WATER);
        boolean airBody = sl.getFluidState(body).isEmpty();
        if (!waterBelow || !airBody) {
            st.waterWalkDrainCounter = 0;
            return false;
        }

        Vec3 vel = player.getDeltaMovement();
        if (vel.y < 0.04) {
            player.setDeltaMovement(vel.x, 0.04, vel.z);
            player.hurtMarked = true;
            player.resetFallDistance();
        }
        st.restStreakTicks = 0;
        st.waterWalkDrainCounter++;
        if (st.waterWalkDrainCounter >= config.waterWalkStamTickInterval) {
            st.waterWalkDrainCounter = 0;
            if (!player.isCreative()) {
                consumeStamina(server, name, st, stam, 1, config.stamRegenDelaySprint, true);
            }
            sl.sendParticles(ParticleTypes.SPLASH, player.getX(), player.getY() + 0.05, player.getZ(), 5, 0.25, 0.05, 0.25, 0.04);
        }
        return true;
    }

    // --- Out-of-Combat 3-Stage 8-Way Dash ---
    private void executeOutOfCombatDash(MinecraftServer server, ServerPlayer player, MoveState st, VersionCompat.PlayerKeys keys) {
        if (st.dashCooldown > 0) return;
        String name = player.getScoreboardName();
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        int exhaust = VersionCompat.getScore(server, name, "eg.stam_exhaust", 0);
        if (exhaust > 0 || stam < 6) {
            playSound(player, SoundEvents.VILLAGER_NO, 0.55f, 0.8f);
            return;
        }

        int nextStage = (st.dashWindowTicks > 0 && st.dashStage < 3) ? (st.dashStage + 1) : 1;
        int stamCost = switch (nextStage) {
            case 2 -> config.dashOutStam2;
            case 3 -> config.dashOutStam3;
            default -> config.dashOutStam1;
        };
        int qiCost = switch (nextStage) {
            case 2 -> config.dashOutQi2;
            case 3 -> config.dashOutQi3;
            default -> config.dashOutQi1;
        };
        double speed = switch (nextStage) {
            case 2 -> config.dashOutSpeed2;
            case 3 -> config.dashOutSpeed3;
            default -> config.dashOutSpeed1;
        };
        int delay = switch (nextStage) {
            case 2 -> config.dashOutDelay2;
            case 3 -> config.dashOutDelay3;
            default -> config.dashOutDelay1;
        };

        if (!consumeQiIfRequired(server, player, qiCost)) return;

        Vec3 dir = compute8WayUnitVector(player, keys);
        player.setDeltaMovement(dir.x * speed, config.dashOutHopVy, dir.z * speed);
        player.hurtMarked = true;
        player.resetFallDistance();

        consumeStamina(server, name, st, stam, stamCost, config.stamRegenDelayDash, true);

        st.dashStage = (nextStage == 3) ? 0 : nextStage;
        st.dashWindowTicks = (nextStage == 3) ? 0 : config.dashOutWindowTicks;
        st.dashCooldown = delay;
        VersionCompat.setScore(server, name, "eg.dash_stage", nextStage);

        String stageLabel = switch (nextStage) {
            case 2 -> "✦ [Liên Bộ · 2/3]";
            case 3 -> "★ [Đột Bộ · 3/3]";
            default -> "✦ [Khởi Bộ · 1/3]";
        };
        VersionCompat.sendActionBar(player, Component.literal(stageLabel).withStyle(nextStage == 3 ? ChatFormatting.GOLD : ChatFormatting.AQUA));

        if (player.level() instanceof ServerLevel sl) {
            if (nextStage == 1) {
                sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_SLIDE, SoundSource.PLAYERS, 0.8f, 1.3f);
                sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2, player.getZ(), 10, 0.3, 0.1, 0.3, 0.04);
            } else if (nextStage == 2) {
                sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_SLIDE, SoundSource.PLAYERS, 0.9f, 1.48f);
                sl.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 0.6, player.getZ(), 12, 0.35, 0.25, 0.35, 0.05);
            } else {
                sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.95f, 1.55f);
                sl.sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 0.8, player.getZ(), 24, 0.5, 0.4, 0.5, 0.25);
                sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2, player.getZ(), 14, 0.4, 0.15, 0.4, 0.06);
            }
        }
    }

    // --- In-Combat 8-Way Dash ---
    private void executeCombatDash(MinecraftServer server, ServerPlayer player, MoveState st, VersionCompat.PlayerKeys keys) {
        if (st.combatDashCooldown > 0) {
            playSound(player, SoundEvents.VILLAGER_NO, 0.45f, 0.9f);
            return;
        }
        String name = player.getScoreboardName();
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        if (stam < config.dashCombatStam) {
            playSound(player, SoundEvents.VILLAGER_NO, 0.55f, 0.8f);
            return;
        }
        if (!consumeQiIfRequired(server, player, config.dashCombatQi)) return;

        Vec3 dir = compute8WayUnitVector(player, keys);
        player.setDeltaMovement(dir.x * config.dashCombatSpeed, config.dashCombatHopVy, dir.z * config.dashCombatSpeed);
        player.hurtMarked = true;
        player.resetFallDistance();

        player.setSprinting(false);
        st.noSprintTicks = config.dashCombatNoSprintTicks;
        VersionCompat.setScore(server, name, "eg.nosprint_t", st.noSprintTicks);

        consumeStamina(server, name, st, stam, config.dashCombatStam, config.stamRegenDelayDash, false);

        st.combatDashCount++;
        if (st.combatDashCount >= config.dashCombatMaxConsecutive) {
            st.combatDashCount = 0;
            st.combatDashWindow = 0;
            st.combatDashCooldown = config.dashCombatCooldownTicks;
        } else {
            st.combatDashWindow = config.dashCombatWindowTicks;
            st.combatDashCooldown = config.dashCombatDelayTicks;
        }
        VersionCompat.setScore(server, name, "eg.dash_c_cnt", st.combatDashCount);

        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_SLIDE, SoundSource.PLAYERS, 0.85f, 1.6f);
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(), player.getY() + 0.9, player.getZ(), 1, 0.15, 0.1, 0.15, 0.0);
            sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.25, player.getZ(), 8, 0.25, 0.1, 0.25, 0.04);
        }
    }

    // --- In-Combat Khinh Cong (NTH Double-Space Forward Leap, 0 delay until stamina empty, locks damage skills!) ---
    private void executeCombatDoubleSpaceLeap(MinecraftServer server, ServerPlayer player, MoveState st) {
        String name = player.getScoreboardName();
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        if (stam < config.combatQgStamCost) {
            playSound(player, SoundEvents.VILLAGER_NO, 0.55f, 0.8f);
            return;
        }

        // 2-Axis Horizontal Yaw direction (never dives into ground!)
        Vec3 hFwd = computeHorizontalYawForward(player);
        player.setDeltaMovement(hFwd.x * config.combatQgFwdBoost, config.combatQgUpBoost, hFwd.z * config.combatQgFwdBoost);
        player.hurtMarked = true;
        player.resetFallDistance();
        st.noFallDamage = true;

        // Lock damage skills while leaping!
        st.combatQgLockTicks = config.combatQgSkillLockTicks;
        VersionCompat.setScore(server, name, "eg.qg_lock", 1);

        consumeStamina(server, name, st, stam, config.combatQgStamCost, config.stamRegenDelayQg, false);

        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.9f, 1.45f);
            sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2, player.getZ(), 14, 0.4, 0.15, 0.4, 0.06);
            sl.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 0.5, player.getZ(), 10, 0.3, 0.2, 0.3, 0.05);
        }
    }

    // --- Ground Launch (Dang Khong): Ground + Look Up + Hold Shift + Space ---
    private void executeGroundLaunch(MinecraftServer server, ServerPlayer player, MoveState st) {
        String name = player.getScoreboardName();
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        int exhaust = VersionCompat.getScore(server, name, "eg.stam_exhaust", 0);
        if (exhaust > 0 || stam < config.qgLaunchStam) {
            playSound(player, SoundEvents.VILLAGER_NO, 0.55f, 0.8f);
            return;
        }
        int wingsOn = VersionCompat.getScore(server, name, "eg.wings_on", 0);
        double boostMult = (wingsOn == 1) ? config.qgWingBoostMult : 1.0;

        Vec3 hFwd = computeHorizontalYawForward(player);
        player.setDeltaMovement(hFwd.x * config.qgLaunchFwdBoost * boostMult, config.qgLaunchUpBoost * boostMult, hFwd.z * config.qgLaunchFwdBoost * boostMult);
        player.hurtMarked = true;
        player.resetFallDistance();

        st.qgStage = 0;
        st.qgCooldown = config.qgCooldownTicks;
        st.qgActive = true;
        st.qgLaunchGraceTicks = 8;
        st.qgQuickLanding = false;
        st.noFallDamage = true;

        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, config.qgSlowFallRefreshTicks, 0, true, false, false));
        consumeStamina(server, name, st, stam, config.qgLaunchStam, config.stamRegenDelayQg, true);
        int chg = addQgCharge(server, name, config.qgSpecialChargeGain);

        VersionCompat.sendActionBar(player,
                Component.literal("✦ [Đằng Không] Khởi Khinh Công! " + buildChargeBar(chg, config.qgUltimateChargeRequired))
                        .withStyle(ChatFormatting.AQUA));
        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.95f, 1.35f);
            sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 18, 0.65, 0.12, 0.65, 0.08);
        }
    }

    // --- Out-of-Combat 5-Stage Khinh Cong (2-Axis Horizontal Yaw + Gentle Y Lift + Stage 5 Dai Khinh Cong) ---
    private void executeKhinhCongStage(MinecraftServer server, ServerPlayer player, MoveState st) {
        String name = player.getScoreboardName();
        int charge = VersionCompat.getScore(server, name, "eg.qg_charge", 0);
        int nextStage = (charge >= config.qgUltimateChargeRequired) ? 5 : (st.qgStage + 1);
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        int exhaust = VersionCompat.getScore(server, name, "eg.stam_exhaust", 0);
        if (exhaust > 0 || stam < 6) {
            playSound(player, SoundEvents.VILLAGER_NO, 0.55f, 0.8f);
            return;
        }

        if (nextStage == 5) {
            if (charge < config.qgUltimateChargeRequired) {
                playSound(player, SoundEvents.VILLAGER_NO, 0.6f, 0.85f);
                VersionCompat.sendActionBar(player,
                        Component.literal("✦ [Đại Khinh Công] " + buildChargeBar(charge, config.qgUltimateChargeRequired)
                                        + " — Nhìn lên trời + Space để nạp thêm!")
                                .withStyle(ChatFormatting.YELLOW));
                return;
            }
        }

        int wingsOn = VersionCompat.getScore(server, name, "eg.wings_on", 0);
        double costMult = (wingsOn == 1) ? config.qgWingCostMult : 1.0;
        double boostMult = (wingsOn == 1) ? config.qgWingBoostMult : 1.0;

        int rawStam = switch (nextStage) {
            case 2 -> config.qgStam2;
            case 3 -> config.qgStam3;
            case 4 -> config.qgStam4;
            case 5 -> config.qgStam5;
            default -> config.qgStam1;
        };
        int rawQi = switch (nextStage) {
            case 2 -> config.qgQi2;
            case 3 -> config.qgQi3;
            case 4 -> config.qgQi4;
            case 5 -> config.qgQi5;
            default -> config.qgQi1;
        };
        double fwdBoost = switch (nextStage) {
            case 2 -> config.qgFwd2;
            case 3 -> config.qgFwd3;
            case 4 -> config.qgFwd4;
            case 5 -> config.qgFwd5;
            default -> config.qgFwd1;
        } * boostMult;
        double upBoost = switch (nextStage) {
            case 2 -> config.qgUp2;
            case 3 -> config.qgUp3;
            case 4 -> config.qgUp4;
            case 5 -> config.qgUp5;
            default -> config.qgUp1;
        } * boostMult;

        int stamCost = Math.max(1, (int) Math.round(rawStam * costMult));
        int qiCost = (int) Math.round(rawQi * costMult);
        if (!consumeQiIfRequired(server, player, qiCost)) return;

        // Strictly 2-Axis Horizontal Yaw (X/Z) + gentle upward lift so looking down NEVER slams into ground!
        Vec3 hFwd = computeHorizontalYawForward(player);
        player.setDeltaMovement(hFwd.x * fwdBoost, upBoost, hFwd.z * fwdBoost);
        player.hurtMarked = true;
        player.resetFallDistance();

        st.qgStage = nextStage;
        st.qgCooldown = config.qgCooldownTicks;
        st.qgActive = true;
        st.qgQuickLanding = false;
        st.noFallDamage = true;

        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, config.qgSlowFallRefreshTicks, 0, true, false, false));

        consumeStamina(server, name, st, stam, stamCost, config.stamRegenDelayQg, true);
        VersionCompat.setScore(server, name, "eg.qg_stage", st.qgStage);

        if (nextStage < 5) {
            int newCharge = addQgCharge(server, name, config.qgChargePerStage);
            String stageName = switch (nextStage) {
                case 2 -> "Lăng Không";
                case 3 -> "Trục Phong";
                case 4 -> "Phá Vân";
                default -> "Đạp Hư";
            };
            String readyHint = (newCharge >= config.qgUltimateChargeRequired) ? " · ★ BẤM SPACE TUNG ĐẠI KHINH CÔNG!" : "";
            VersionCompat.sendActionBar(player,
                    Component.literal("✦ [Khinh Công " + nextStage + "/5 · " + stageName + "] "
                                    + buildChargeBar(newCharge, config.qgUltimateChargeRequired) + readyHint)
                            .withStyle(newCharge >= config.qgUltimateChargeRequired ? ChatFormatting.GOLD : ChatFormatting.AQUA));
        } else {
            VersionCompat.setScore(server, name, "eg.qg_charge", 0);
            VersionCompat.sendActionBar(player,
                    Component.literal("★ [ĐẠI KHINH CÔNG · NGỰ HƯ ĐẠP THIÊN!]")
                            .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        }

        if (player.level() instanceof ServerLevel sl) {
            if (nextStage == 5) {
                sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 1.35f);
                sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 1.0f, 1.15f);
                sl.sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 0.6, player.getZ(), 36, 0.9, 0.5, 0.9, 0.35);
                sl.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 0.5, player.getZ(), 24, 0.7, 0.4, 0.7, 0.08);
            } else {
                sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.85f, 1.15f + (nextStage * 0.12f));
                sl.sendParticles(nextStage >= 3 ? ParticleTypes.END_ROD : ParticleTypes.CLOUD,
                        player.getX(), player.getY() + 0.25, player.getZ(), 12 + nextStage * 3, 0.45, 0.2, 0.45, 0.05);
            }
        }
    }

    // --- Special Mid-Air Technique: Look Up (-50 deg) + Space -> Altitude Boost + Reset Chain! ---
    private void executeSpecialAscend(MinecraftServer server, ServerPlayer player, MoveState st) {
        String name = player.getScoreboardName();
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        int exhaust = VersionCompat.getScore(server, name, "eg.stam_exhaust", 0);
        if (exhaust > 0 || stam < 6) {
            playSound(player, SoundEvents.VILLAGER_NO, 0.55f, 0.8f);
            return;
        }

        int wingsOn = VersionCompat.getScore(server, name, "eg.wings_on", 0);
        double costMult = (wingsOn == 1) ? config.qgWingCostMult : 1.0;
        double boostMult = (wingsOn == 1) ? config.qgWingBoostMult : 1.0;

        int stamCost = Math.max(1, (int) Math.round(config.qgSpecialStam * costMult));
        int qiCost = (int) Math.round(config.qgSpecialQi * costMult);
        if (!consumeQiIfRequired(server, player, qiCost)) return;

        Vec3 hFwd = computeHorizontalYawForward(player);
        player.setDeltaMovement(hFwd.x * config.qgSpecialFwdBoost * boostMult, config.qgSpecialUpBoost * boostMult, hFwd.z * config.qgSpecialFwdBoost * boostMult);
        player.hurtMarked = true;
        player.resetFallDistance();

        st.qgStage = 0;
        st.qgCooldown = config.qgCooldownTicks;
        st.qgSpecialCooldown = config.qgSpecialCooldownTicks;
        st.qgActive = true;
        st.qgQuickLanding = false;
        st.noFallDamage = true;

        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, config.qgSlowFallRefreshTicks, 0, true, false, false));

        consumeStamina(server, name, st, stam, stamCost, config.stamRegenDelayQg, true);
        int newCharge = addQgCharge(server, name, config.qgSpecialChargeGain);
        VersionCompat.setScore(server, name, "eg.qg_stage", 0);

        VersionCompat.sendActionBar(player,
                Component.literal("⚡ [Thăng Không] Làm mới chuỗi! " + buildChargeBar(newCharge, config.qgUltimateChargeRequired))
                        .withStyle(ChatFormatting.GREEN));

        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.95f, 1.6f);
            sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 18, 0.6, 0.15, 0.6, 0.07);
            sl.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 0.3, player.getZ(), 14, 0.45, 0.35, 0.45, 0.06);
        }
    }

    // --- Instant Quick Land (0 Fall Damage) ---
    private void executeQuickLand(MinecraftServer server, ServerPlayer player, MoveState st) {
        player.removeEffect(MobEffects.SLOW_FALLING);
        player.setDeltaMovement(0.0, config.qgQuickLandVy, 0.0);
        player.hurtMarked = true;
        player.resetFallDistance();

        st.qgQuickLanding = true;
        st.noFallDamage = true;
        st.qgStage = 0;
        VersionCompat.setScore(server, player.getScoreboardName(), "eg.qg_stage", 0);

        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_SLIDE, SoundSource.PLAYERS, 0.8f, 0.75f);
            sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.3, player.getZ(), 12, 0.35, 0.15, 0.35, 0.05);
        }
    }

    private void playLandingShockwave(ServerPlayer player) {
        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_SLIDE, SoundSource.PLAYERS, 0.9f, 0.95f);
            sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 20, 0.85, 0.08, 0.85, 0.08);
        }
    }

    // =========================================================================
    // HELPERS
    // =========================================================================
    private Vec3 computeHorizontalYawForward(ServerPlayer player) {
        double yawRad = Math.toRadians(player.getYRot());
        return new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
    }

    private Vec3 compute8WayUnitVector(ServerPlayer player, VersionCompat.PlayerKeys keys) {
        double fwd = (keys.forward() ? 1.0 : 0.0) - (keys.backward() ? 1.0 : 0.0);
        double strafe = (keys.left() ? 1.0 : 0.0) - (keys.right() ? 1.0 : 0.0);
        if (fwd == 0.0 && strafe == 0.0) fwd = 1.0;

        double yawRad = Math.toRadians(player.getYRot());
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);
        double vx = (-sin * fwd + cos * strafe);
        double vz = (cos * fwd + sin * strafe);
        double len = Math.sqrt(vx * vx + vz * vz);
        return len > 1e-4 ? new Vec3(vx / len, 0.0, vz / len) : new Vec3(0.0, 0.0, 1.0);
    }

    private String buildChargeBar(int cur, int max) {
        int filled = (int) Math.round(Math.min(1.0, (double) cur / Math.max(1, max)) * 5.0);
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < 5; i++) sb.append(i < filled ? "◆" : "◇");
        sb.append(" ").append(cur).append("/").append(max).append("]");
        return sb.toString();
    }

    private boolean consumeQiIfRequired(MinecraftServer server, ServerPlayer player, int qiCost) {
        if (qiCost <= 0 || player.isCreative()) return true;
        String name = player.getScoreboardName();
        int qi = VersionCompat.getScore(server, name, "eg.qi", 0);
        if (qi < qiCost) {
            playSound(player, SoundEvents.VILLAGER_NO, 0.55f, 0.8f);
            VersionCompat.sendActionBar(player,
                    Component.literal("⚠ [Linh Lực] Cần " + qiCost + " Linh Lực!").withStyle(ChatFormatting.RED));
            return false;
        }
        VersionCompat.setScore(server, name, "eg.qi", qi - qiCost);
        return true;
    }

    private void consumeStamina(MinecraftServer server, String name, MoveState st,
                                int currentStam, int cost, int regenDelay, boolean canExhaust) {
        int rem = Math.max(0, currentStam - cost);
        st.regenDelayTicks = regenDelay;
        st.restStreakTicks = 0;
        st.regenAccumulator = 0.0;
        st.fullStamTicks = 0;
        VersionCompat.setScore(server, name, "eg.stam", rem);
        VersionCompat.setScore(server, name, "eg.stam_regen_d", regenDelay);
        VersionCompat.setScore(server, name, "eg.stam_show_t", 30);
        if (rem == 0 && canExhaust) {
            st.exhaustTicks = config.stamExhaustTicks;
            st.wasExhausted = true;
            VersionCompat.setScore(server, name, "eg.stam_exhaust", config.stamExhaustTicks);
        }
    }

    private int addQgCharge(MinecraftServer server, String name, int delta) {
        int cur = VersionCompat.getScore(server, name, "eg.qg_charge", 0);
        int next = Math.min(config.qgUltimateChargeRequired, cur + delta);
        VersionCompat.setScore(server, name, "eg.qg_charge", next);
        return next;
    }

    private void playSound(ServerPlayer player, SoundEvent sound, float vol, float pitch) {
        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, vol, pitch);
        }
    }
}
