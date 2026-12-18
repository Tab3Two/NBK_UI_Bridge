package com.nbk.uibridge;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * Wave 3B: 0-TPS Native Circular Abode Guard.
 * Caches active NBK Abode flags (tag=eg_abode_flag / eg_abode_core) every 2s
 * and protects blocks, containers, and allied entities strictly inside the circle
 * without forcing gamemode adventure or requiring Flan.
 */
public class CircularAbodeGuard {
    public record AbodeZone(ResourceKey<Level> dimension, double cx, double cz, double radiusSq, int ownerPid) {}

    private final BridgeConfig config;
    private volatile List<AbodeZone> cachedZones = List.of();
    private int scanTicker = 0;

    public CircularAbodeGuard(BridgeConfig config) {
        this.config = config;
    }

    public int getActiveZoneCount() {
        return cachedZones.size();
    }

    public void registerEvents() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!config.enableAbodeGuard || world.isClientSide() || !(player instanceof ServerPlayer sp)) {
                return true;
            }
            if (isBlockedFor(sp, pos)) {
                denyNotice(sp);
                return false;
            }
            return true;
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!config.enableAbodeGuard || world.isClientSide() || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (isBlockedFor(sp, hitResult.getBlockPos())) {
                denyNotice(sp);
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!config.enableAbodeGuard || world.isClientSide() || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (VersionCompat.hasTag(entity, "eg_companion") || VersionCompat.hasTag(entity, "tn_abode_core") || VersionCompat.hasTag(entity, "eg_abode_flag")) {
                if (isBlockedFor(sp, entity.blockPosition())) {
                    denyNotice(sp);
                    return InteractionResult.FAIL;
                }
            }
            return InteractionResult.PASS;
        });
    }

    public void onServerTick(MinecraftServer server) {
        if (!config.enableAbodeGuard) return;
        scanTicker++;
        if (scanTicker < config.abodeScanIntervalTicks) return;
        scanTicker = 0;
        refreshAbodeZones(server);
    }

    public void refreshAbodeZones(MinecraftServer server) {
        List<AbodeZone> found = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (VersionCompat.hasTag(entity, "tn_abode_core") || VersionCompat.hasTag(entity, "eg_abode_flag") || VersionCompat.hasTag(entity, "eg_abode_core")) {
                    String holder = entity.getStringUUID();
                    int tier = VersionCompat.getScore(server, holder, "eg.abode_tier", 0);
                    double r = (tier >= 1) ? (Math.min(8, tier) * 16.0) : config.abodeDefaultRadius;
                    int ownerPid = VersionCompat.getScore(server, holder, "eg.abode_owner", 0);
                    found.add(new AbodeZone(level.dimension(), entity.getX(), entity.getZ(), r * r, ownerPid));
                }
            }
        }
        cachedZones = found;
    }

    private boolean isBlockedFor(ServerPlayer player, BlockPos pos) {
        if (player.isCreative() || VersionCompat.isAdmin(player.createCommandSourceStack())) {
            return false;
        }
        List<AbodeZone> zones = cachedZones;
        if (zones.isEmpty()) return false;

        ResourceKey<Level> dim = player.level().dimension();
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        int playerPid = VersionCompat.getScore(server, player.getScoreboardName(), "eg.player_uid", -1);

        double px = pos.getX() + 0.5;
        double pz = pos.getZ() + 0.5;
        for (AbodeZone z : zones) {
            if (!z.dimension().equals(dim)) continue;
            double dx = px - z.cx();
            double dz = pz - z.cz();
            if ((dx * dx + dz * dz) <= z.radiusSq()) {
                if (z.ownerPid() != 0 && z.ownerPid() == playerPid) {
                    return false;
                }
                return true;
            }
        }
        return false;
    }

    private void denyNotice(ServerPlayer player) {
        VersionCompat.sendActionBar(player,
                Component.literal("🛡 [Hộ Sơn Đại Trận] Khu vực Động Phủ đang được bảo vệ!")
                        .withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
    }
}
