package com.nbk.uibridge;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Fairy Tail Aera Flight & Emergency 2-Heart Catch Engine (MC 26.2+).
 * Reads `eg.pet_carry` (0=off, 1=carrying, 2=quick-drop) and `eg.pet_energy` (0..100)
 * from NBK_Companions without ever consuming player Qi (`eg.qi`).
 */
public class FairyTailFlightEngine {
    private static final class CarryState {
        boolean emergencyDropActive;
        boolean catchNotified;
        int dropTicks;
    }

    private final BridgeConfig config;
    private final Map<UUID, CarryState> states = new HashMap<>();

    public FairyTailFlightEngine(BridgeConfig config) {
        this.config = config;
    }

    public void onServerTick(MinecraftServer server) {
        if (!config.enableMovementPhysics) return;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator()) {
                states.remove(player.getUUID());
                continue;
            }
            String name = player.getScoreboardName();
            int carry = VersionCompat.getScore(server, name, "eg.pet_carry", 0);
            CarryState st = states.computeIfAbsent(player.getUUID(), id -> new CarryState());

            if (carry == 1) {
                st.emergencyDropActive = false;
                st.catchNotified = false;
                st.dropTicks = 0;

                int energy = VersionCompat.getScore(server, name, "eg.pet_energy", 100);
                if (energy <= 0) {
                    // Exhausted Aera -> safe release with Slow Falling
                    VersionCompat.setScore(server, name, "eg.pet_carry", 0);
                    player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 65, 0, false, false, true));
                    VersionCompat.sendActionBar(player, Component.literal("✦ [Ma Thuật Aera] Pet đã cạn ma thuật — hạ cánh an toàn!")
                            .withStyle(ChatFormatting.YELLOW));
                    continue;
                }

                VersionCompat.PlayerKeys keys = VersionCompat.readClientKeys(player);

                // Shift + Space mid-air -> Quick-Drop (normal fall dmg, pet catches to keep >= 2 hearts / 4 HP)
                if (keys.shift() && keys.jump() && !player.onGround()) {
                    st.emergencyDropActive = true;
                    st.catchNotified = false;
                    st.dropTicks = 0;
                    VersionCompat.setScore(server, name, "eg.pet_carry", 2);
                    player.removeEffect(MobEffects.SLOW_FALLING);
                    Vec3 v = player.getDeltaMovement();
                    player.setDeltaMovement(v.x * 0.75, Math.min(v.y, -0.35), v.z * 0.75);
                    player.hurtMarked = true;
                    VersionCompat.sendActionBar(player, Component.literal("✦ [Ma Thuật Aera] Thả nhanh! Pet đang bám theo đỡ...")
                            .withStyle(ChatFormatting.AQUA));
                    continue;
                }

                // Smooth 3D Aera carry flight driven by player WASD + Look + Space/Shift
                float yawRad = (float) Math.toRadians(player.getYRot());
                double fwdX = -Math.sin(yawRad);
                double fwdZ = Math.cos(yawRad);
                double rightX = Math.cos(yawRad);
                double rightZ = Math.sin(yawRad);

                double moveFwd = (keys.forward() ? 1.0 : 0.0) - (keys.backward() ? 1.0 : 0.0);
                double moveStrafe = (keys.left() ? 1.0 : 0.0) - (keys.right() ? 1.0 : 0.0);

                double horizSpeed = 0.44;
                double vx = (fwdX * moveFwd + rightX * moveStrafe) * horizSpeed;
                double vz = (fwdZ * moveFwd + rightZ * moveStrafe) * horizSpeed;
                double vy = 0.045; // Gentle hover lift
                if (keys.jump() && !keys.shift()) {
                    vy = 0.36;
                } else if (keys.shift() && !keys.jump()) {
                    vy = -0.26;
                }

                player.setDeltaMovement(vx, vy, vz);
                player.fallDistance = 0.0f;
                player.hurtMarked = true;

                // Zero-lag sync: glue carrying Fairy Tail pet right to player's shoulders in the same tick!
                if (player.level() instanceof ServerLevel sl) {
                    int puid = VersionCompat.getScore(server, name, "eg.player_uid", -1);
                    if (puid > 0) {
                        List<Entity> pets = sl.getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(24.0),
                                e -> VersionCompat.hasTag(e, "eg_companion")
                                        && !VersionCompat.hasTag(e, "eg_pet_true")
                                        && VersionCompat.getScore(server, e.getStringUUID(), "eg.pet_owner", -2) == puid);
                        if (!pets.isEmpty()) {
                            Entity pet = pets.get(0);
                            double px = player.getX() - fwdX * 0.32 + vx * 0.5;
                            double py = player.getY() + 1.15 + vy * 0.5;
                            double pz = player.getZ() - fwdZ * 0.32 + vz * 0.5;
                            pet.setPos(px, py, pz);
                            pet.setYRot(player.getYRot());
                            pet.setYHeadRot(player.getYRot());
                            pet.setDeltaMovement(vx, vy, vz);
                            pet.hurtMarked = true;
                        }
                    }
                }
                continue;
            }

            if (carry == 2 || st.emergencyDropActive) {
                st.emergencyDropActive = true;
                st.dropTicks++;

                // Pet swoops down right before ground impact: caps fall damage to max 2.5 hearts (5 HP, fallDistance <= 8.0f)
                // and releases back to normal form to land together with the player!
                if (!st.catchNotified && player.fallDistance > 4.0f && isNearGround(player, 4)) {
                    st.catchNotified = true;
                    float maxSafeFall = Math.min(8.0f, Math.max(3.0f, player.getHealth() + 2.0f));
                    if (player.fallDistance > maxSafeFall) {
                        player.fallDistance = maxSafeFall;
                    }
                    Vec3 v = player.getDeltaMovement();
                    if (v.y < -0.55) {
                        player.setDeltaMovement(v.x, -0.48, v.z);
                        player.hurtMarked = true;
                    }
                    if (player.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.3, player.getZ(),
                                14, 0.45, 0.2, 0.45, 0.05);
                        sl.playSound(null, player.blockPosition(), SoundEvents.PHANTOM_FLAP,
                                SoundSource.PLAYERS, 0.8f, 1.35f);
                    }
                    // Release pet to normal form so pet & player land together
                    VersionCompat.setScore(server, name, "eg.pet_carry", 0);
                    VersionCompat.sendActionBar(player, Component.literal("✦ [Ma Thuật Aera] Pet đã lao xuống bắt kịp và hạ cánh cùng bạn (tối đa ~2.5 tim ST)!")
                            .withStyle(ChatFormatting.GOLD));
                } else if (player.fallDistance > 8.0f) {
                    player.fallDistance = 8.0f;
                }

                if (player.onGround() || player.isInWater() || st.dropTicks > 240) {
                    st.emergencyDropActive = false;
                    st.catchNotified = false;
                    st.dropTicks = 0;
                    VersionCompat.setScore(server, name, "eg.pet_carry", 0);
                }
            }
        }
    }

    private boolean isNearGround(ServerPlayer player, int maxDepth) {
        BlockPos pos = player.blockPosition();
        for (int dy = 1; dy <= maxDepth; dy++) {
            if (!player.level().getBlockState(pos.below(dy)).isAir()) {
                return true;
            }
        }
        return false;
    }

    public void onPlayerDisconnect(UUID uuid) {
        states.remove(uuid);
    }
}
