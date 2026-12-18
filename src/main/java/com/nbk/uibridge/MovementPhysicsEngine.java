package com.nbk.uibridge;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Wave 3A: True native velocity physics (setDeltaMovement + hurtMarked) for
 * 8-way 3-stage Dash (Tap-Shift / Ctrl) and 3-stage Khinh Cong (Space in air).
 * Zero tp-jitter, zero rubberbanding, 144 FPS smooth on Java & Bedrock.
 */
public class MovementPhysicsEngine {
    private static final class MoveState {
        boolean wasShift;
        boolean wasJump;
        boolean wasSprint;
        int shiftHoldTicks;
        int airTicks;
        int dashCooldown;
        int dashStage;
        int dashWindowTicks;
        int qgStage;
        int qgCooldown;
    }

    private final BridgeConfig config;
    private final Map<UUID, MoveState> states = new HashMap<>();

    public MovementPhysicsEngine(BridgeConfig config) {
        this.config = config;
    }

    public void onServerTick(MinecraftServer server) {
        if (!config.enableMovementPhysics) return;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator() || player.getAbilities().flying) {
                states.remove(player.getUUID());
                continue;
            }
            tickPlayer(server, player);
        }
    }

    public void onPlayerDisconnect(UUID uuid) {
        states.remove(uuid);
    }

    private void tickPlayer(MinecraftServer server, ServerPlayer player) {
        MoveState st = states.computeIfAbsent(player.getUUID(), id -> new MoveState());
        VersionCompat.PlayerKeys keys = VersionCompat.readClientKeys(player);

        if (st.dashCooldown > 0) st.dashCooldown--;
        if (st.dashWindowTicks > 0) {
            st.dashWindowTicks--;
            if (st.dashWindowTicks == 0) st.dashStage = 0;
        }
        if (st.qgCooldown > 0) st.qgCooldown--;

        boolean onGround = player.onGround();
        if (onGround) {
            st.airTicks = 0;
            st.qgStage = 0;
        } else {
            st.airTicks++;
        }

        // Track Tap-Shift duration (<= tapShiftMaxTicks on release + WASD -> Dash; holding > limit -> safe Sneak!)
        if (keys.shift()) {
            st.shiftHoldTicks = Math.min(100, st.shiftHoldTicks + 1);
        }
        boolean tapShiftReleased = !keys.shift() && st.wasShift && st.shiftHoldTicks >= 1 && st.shiftHoldTicks <= config.tapShiftMaxTicks;
        if (!keys.shift()) {
            st.shiftHoldTicks = 0;
        }

        boolean movingInput = keys.forward() || keys.backward() || keys.left() || keys.right();
        int dashKeyMode = VersionCompat.getScore(server, player.getScoreboardName(), "eg.dash_key_mode", 0);

        boolean dashTriggered = false;
        if (dashKeyMode == 0 && tapShiftReleased && movingInput) {
            dashTriggered = true;
        } else if (dashKeyMode == 1 && !keys.shift() && keys.sprint() && !st.wasSprint) {
            dashTriggered = true;
        } else if (dashKeyMode == 2 && !keys.shift() && keys.sprint() != st.wasSprint) {
            dashTriggered = true;
        }

        // 1. Ground 8-way 3-Stage Dash (native velocity)
        if (dashTriggered && onGround && st.dashCooldown == 0) {
            executeVelocityDash(server, player, st, keys);
        }

        // 2. Air 3-Stage Khinh Cong (Space pressed in mid-air)
        boolean jumpEdge = keys.jump() && !st.wasJump;
        if (jumpEdge && !onGround && st.airTicks >= 2 && !keys.shift() && st.qgCooldown == 0 && st.qgStage < 3) {
            executeVelocityQinggong(server, player, st);
        }

        // 3. Air Slam (Tap-Shift or Ctrl while mid-air in QG)
        if (!onGround && st.qgStage > 0 && ((dashKeyMode == 0 && tapShiftReleased) || (!keys.shift() && keys.sprint() && !st.wasSprint))) {
            player.setDeltaMovement(0.0, -1.65, 0.0);
            player.hurtMarked = true;
            player.resetFallDistance();
            st.qgStage = 0;
            playWindEffect(player, SoundEvents.BREEZE_SLIDE, 0.75f, 0.75f);
        }

        st.wasShift = keys.shift();
        st.wasJump = keys.jump();
        st.wasSprint = keys.sprint();
    }

    private void executeVelocityDash(MinecraftServer server, ServerPlayer player, MoveState st, VersionCompat.PlayerKeys keys) {
        String name = player.getScoreboardName();
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        int exhaust = VersionCompat.getScore(server, name, "eg.stam_exhaust", 0);
        if (exhaust > 0 || stam < 10) return;

        int nextStage = (st.dashWindowTicks > 0 && st.dashStage < 3) ? (st.dashStage + 1) : 1;
        int cost = switch (nextStage) {
            case 2 -> 22;
            case 3 -> 28;
            default -> 18;
        };
        double speed = switch (nextStage) {
            case 2 -> config.dashSpeedStage2;
            case 3 -> config.dashSpeedStage3;
            default -> config.dashSpeedStage1;
        };

        // Compute 8-way horizontal unit vector from player yaw + WASD
        double fwd = (keys.forward() ? 1.0 : 0.0) - (keys.backward() ? 1.0 : 0.0);
        double strafe = (keys.left() ? 1.0 : 0.0) - (keys.right() ? 1.0 : 0.0);
        if (fwd == 0.0 && strafe == 0.0) fwd = 1.0;

        double yawRad = Math.toRadians(player.getYRot());
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);
        double vx = (-sin * fwd + cos * strafe);
        double vz = (cos * fwd + sin * strafe);
        double len = Math.sqrt(vx * vx + vz * vz);
        if (len > 1e-4) {
            vx = (vx / len) * speed;
            vz = (vz / len) * speed;
        }

        // Smooth hop + forward burst via native velocity (0 tp jitter!)
        player.setDeltaMovement(vx, 0.22, vz);
        player.hurtMarked = true;
        player.resetFallDistance();

        int remStam = Math.max(0, stam - cost);
        VersionCompat.setScore(server, name, "eg.stam", remStam);
        VersionCompat.setScore(server, name, "eg.stam_regen_d", 15);
        if (remStam == 0) {
            VersionCompat.setScore(server, name, "eg.stam_exhaust", 40);
        }

        st.dashStage = (nextStage == 3) ? 0 : nextStage;
        st.dashWindowTicks = (nextStage == 3) ? 0 : 34;
        st.dashCooldown = (nextStage == 3) ? 14 : 6;

        playWindEffect(player, SoundEvents.BREEZE_SLIDE, 0.85f, 1.25f + (nextStage * 0.12f));
    }

    private void executeVelocityQinggong(MinecraftServer server, ServerPlayer player, MoveState st) {
        String name = player.getScoreboardName();
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        int exhaust = VersionCompat.getScore(server, name, "eg.stam_exhaust", 0);
        int wingsOn = VersionCompat.getScore(server, name, "eg.wings_on", 0);
        if (exhaust > 0 || stam < 10) return;

        st.qgStage++;
        int cost = 15 + (st.qgStage * 5);
        if (wingsOn == 1) cost = (int) Math.round(cost * 0.75);

        double wingMult = (wingsOn == 1) ? 1.30 : 1.0;
        Vec3 look = player.getLookAngle();
        double horizLen = Math.sqrt(look.x * look.x + look.z * look.z);
        double fx = horizLen > 1e-4 ? (look.x / horizLen) : 0.0;
        double fz = horizLen > 1e-4 ? (look.z / horizLen) : 0.0;

        double fwdBoost = config.qgForwardBoost * (0.85 + 0.18 * st.qgStage) * wingMult;
        double vyBoost = config.qgVerticalBoost * (0.95 + 0.08 * st.qgStage) * wingMult;

        player.setDeltaMovement(fx * fwdBoost, vyBoost, fz * fwdBoost);
        player.hurtMarked = true;
        player.resetFallDistance();

        int remStam = Math.max(0, stam - cost);
        VersionCompat.setScore(server, name, "eg.stam", remStam);
        VersionCompat.setScore(server, name, "eg.stam_regen_d", 18);
        VersionCompat.setScore(server, name, "eg.qg_stage", st.qgStage);
        st.qgCooldown = 6;

        playWindEffect(player, SoundEvents.BREEZE_JUMP, 0.9f, 1.2f + (st.qgStage * 0.15f));
    }

    private void playWindEffect(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float vol, float pitch) {
        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, vol, pitch);
            sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2, player.getZ(),
                    10, 0.3, 0.1, 0.3, 0.04);
        }
    }
}
