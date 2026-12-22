package com.nbk.uibridge;

import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.world.InteractionHand;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Wave 3A: Zero-Client-Mod Dual Combat Engine.
 * 1) Detached 5-Slot Skill Bar (Smart Combat Mode: active when holding NBK weapons or toggled on).
 * 2) Mouse Rhythm Combos (L-L-L, L-L-R, R-L-L) inside a 1.2s window, works on both Java & Bedrock!
 */
public class DualCombatEngine {
    private static final class CombatState {
        int activeSkillSlot = 1;
        boolean manualCombatMode = false;
        String comboBuffer = "";
        int comboTicksLeft = 0;
        long lastInputTick = -10L;
        int shiftLmbTaps = 0;
        int shiftLmbWindowTicks = 0;
        int shiftLmbCooldown = 0;
    }

    private final BridgeConfig config;
    private VirtualGuiBridge guiBridge;
    private final Map<UUID, CombatState> states = new HashMap<>();

    public DualCombatEngine(BridgeConfig config) {
        this.config = config;
    }

    public void setGuiBridge(VirtualGuiBridge guiBridge) {
        this.guiBridge = guiBridge;
    }

    private boolean handleShiftTripleLmb(ServerPlayer sp) {
        if (!sp.isShiftKeyDown()) return false;
        CombatState st = states.computeIfAbsent(sp.getUUID(), id -> new CombatState());
        if (st.shiftLmbCooldown > 0) return false;
        long now = sp.level().getGameTime();
        if (now - st.lastInputTick < 2L) return false;
        st.lastInputTick = now;

        if (st.shiftLmbWindowTicks <= 0) {
            st.shiftLmbTaps = 1;
        } else {
            st.shiftLmbTaps++;
        }
        st.shiftLmbWindowTicks = 24;

        if (st.shiftLmbTaps >= 3) {
            st.shiftLmbTaps = 0;
            st.shiftLmbWindowTicks = 0;
            st.shiftLmbCooldown = 20;
            // Direct quick-action per active pet (NO menu!):
            // Fairy Tail (106..108) -> toggle Aera Carry | Kero/Puck (109..110) -> toggle True Form
            MinecraftServer server = ((ServerLevel) sp.level()).getServer();
            int petForm = VersionCompat.getScore(server, sp.getScoreboardName(), "eg.pet_form", 0);
            if (petForm >= 106 && petForm <= 108) {
                VersionCompat.runAsPlayer(server, sp, "trigger eg_pet set 29");
            } else if (petForm == 109 || petForm == 110) {
                VersionCompat.runAsPlayer(server, sp, "trigger eg_pet set 28");
            } else if (guiBridge != null && config.enableVirtualGui) {
                guiBridge.openMenu(sp, "pet");
            } else {
                VersionCompat.sendChat(sp, Component.literal("🐾 [Linh Thú 3D] Dùng /trigger eg_pet để điều khiển!")
                        .withStyle(ChatFormatting.AQUA));
            }
            return true;
        }
        return false;
    }

    public void registerEvents() {
        // Shift + Right-Click on a pet -> open Pet Scroll Hub (fallback to /trigger eg_pet set 10 when no mod GUI)
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (sp.isShiftKeyDown() && VersionCompat.hasTag(entity, "eg_companion")) {
                if (guiBridge != null && config.enableVirtualGui) {
                    guiBridge.openMenu(sp, "pet");
                } else {
                    MinecraftServer server = ((ServerLevel) sp.level()).getServer();
                    VersionCompat.runAsPlayer(server, sp, "trigger eg_pet set 10");
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!config.enableDualCombat || world.isClientSide() || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (handleShiftTripleLmb(sp)) {
                return InteractionResult.PASS;
            }
            if (isCombatActive(sp)) {
                recordComboInput(sp, 'L');
            }
            return InteractionResult.PASS;
        });

        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!config.enableDualCombat || world.isClientSide() || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (handleShiftTripleLmb(sp)) {
                return InteractionResult.PASS;
            }
            if (isCombatActive(sp)) {
                recordComboInput(sp, 'L');
            }
            return InteractionResult.PASS;
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!config.enableDualCombat || world.isClientSide() || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            // Right-Click Skill Separation:
            // Idle Right-Click fires the weapon/item's Right-Click Skill normally.
            // Right-Click ONLY registers as 'R' beat when continuing an active L-started combo!
            CombatState st = states.get(sp.getUUID());
            if (isCombatActive(sp) && st != null && !st.comboBuffer.isEmpty() && st.comboTicksLeft > 0) {
                recordComboInput(sp, 'R');
            }
            return InteractionResult.PASS;
        });
    }

    public void onServerTick(MinecraftServer server) {
        if (!config.enableDualCombat) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            CombatState st = states.get(player.getUUID());
            if (st == null) continue;
            if (st.shiftLmbWindowTicks > 0) {
                st.shiftLmbWindowTicks--;
                if (st.shiftLmbWindowTicks == 0) st.shiftLmbTaps = 0;
            }
            if (st.shiftLmbCooldown > 0) st.shiftLmbCooldown--;
            if (st.comboTicksLeft > 0) {
                if (!isHeldWeapon(player.getMainHandItem())) {
                    st.comboBuffer = "";
                    st.comboTicksLeft = 0;
                    continue;
                }
                st.comboTicksLeft--;
                if (st.comboTicksLeft == 0) {
                    st.comboBuffer = "";
                }
            }
        }
    }

    public void onPlayerDisconnect(UUID uuid) {
        states.remove(uuid);
    }

    public boolean isCombatActive(ServerPlayer player) {
        ItemStack mainHand = player.getMainHandItem();
        // Strictly disabled on bare hands or non-weapon items!
        if (!isHeldWeapon(mainHand)) return false;
        CombatState st = states.get(player.getUUID());
        if (st != null && st.manualCombatMode) return true;
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        if (VersionCompat.getScore(server, player.getScoreboardName(), "eg.combat_mode", 0) == 1) return true;
        return isNbkWeapon(mainHand);
    }

    public boolean isHeldWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (isNbkWeapon(stack)) return true;
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return path.endsWith("_sword")
                || path.endsWith("_axe")
                || path.endsWith("_spear")
                || path.equals("trident")
                || path.equals("mace")
                || path.equals("bow")
                || path.equals("crossbow");
    }

    public boolean isNbkWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return false;
        String raw = cd.toString();
        return raw.contains("nbk_weapon") || raw.contains("er_weapon") || raw.contains("nbk_artifact") || raw.contains("er_item");
    }

    public void toggleCombatMode(ServerPlayer player) {
        CombatState st = states.computeIfAbsent(player.getUUID(), id -> new CombatState());
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();
        boolean currentlyOn = st.manualCombatMode || VersionCompat.getScore(server, name, "eg.combat_mode", 0) == 1;
        st.manualCombatMode = !currentlyOn;
        VersionCompat.setScore(server, name, "eg_mode", st.manualCombatMode ? 1 : 2);
        VersionCompat.runAsPlayer(server, player, "function er_core:skills_keybinds/hotbar_sync");
        Component msg = Component.literal(st.manualCombatMode
                        ? "⚔ [Chế Độ Chiến Đấu] ĐÃ BẬT — Thanh Chiêu Thức (5 ô) & Combo L/R sẵn sàng!"
                        : "⚒ [Chế Độ Chiến Đấu] ĐÃ TẮT — Tự bật khi cầm Vũ Khí / Pháp Bảo NBK.")
                .withStyle(st.manualCombatMode ? ChatFormatting.GOLD : ChatFormatting.GRAY);
        VersionCompat.sendChat(player, msg);
    }

    public void cycleSkillSlot(ServerPlayer player, int delta) {
        CombatState st = states.computeIfAbsent(player.getUUID(), id -> new CombatState());
        int next = st.activeSkillSlot + delta;
        if (next > config.maxSkillSlots) next = 1;
        if (next < 1) next = config.maxSkillSlots;
        st.activeSkillSlot = next;
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        VersionCompat.setScore(server, player.getScoreboardName(), "eg.active_skill", next);
        renderSkillSlotNotice(player, st);
    }

    public void castActiveSkill(ServerPlayer player) {
        CombatState st = states.computeIfAbsent(player.getUUID(), id -> new CombatState());
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        VersionCompat.setScore(server, player.getScoreboardName(), "eg.active_skill", st.activeSkillSlot);
        VersionCompat.setScore(server, player.getScoreboardName(), "eg.cast_slot", st.activeSkillSlot);
        VersionCompat.runAsPlayer(server, player, "function er_core:skills_keybinds/cast_skill_slot");
    }

    private void recordComboInput(ServerPlayer player, char input) {
        CombatState st = states.computeIfAbsent(player.getUUID(), id -> new CombatState());
        long nowTick = player.level().getGameTime();
        // Debounce same-tick double events
        if (nowTick - st.lastInputTick < 3L) return;
        st.lastInputTick = nowTick;

        st.comboBuffer = st.comboBuffer + input;
        st.comboTicksLeft = config.comboWindowTicks;

        if (st.comboBuffer.length() < 3) {
            String preview = formatCombo(st.comboBuffer);
            VersionCompat.sendActionBar(player,
                    Component.literal("⚔ Nhịp Đánh: " + preview + " [Ô Skill #" + st.activeSkillSlot + "]")
                            .withStyle(ChatFormatting.YELLOW));
            return;
        }

        String seq = st.comboBuffer.substring(0, 3);
        st.comboBuffer = "";
        st.comboTicksLeft = 0;
        triggerComboEffect(player, seq);
    }

    private void triggerComboEffect(ServerPlayer player, String seq) {
        if (!(player.level() instanceof ServerLevel sl)) return;
        MinecraftServer server = sl.getServer();

        int comboId;
        String comboTitle;
        ChatFormatting color;

        switch (seq) {
            case "LLL" -> {
                comboId = 1;
                comboTitle = "⚔ [Liên Hoàn Trảm · L-L-L]";
                color = ChatFormatting.GOLD;
                applyMeleeArc(sl, player, 3.6, 5.0f, 0.35);
                sl.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 1.15f);
                sl.sendParticles(ParticleTypes.SWEEP_ATTACK,
                        player.getX() + player.getLookAngle().x * 1.6,
                        player.getY() + 1.1,
                        player.getZ() + player.getLookAngle().z * 1.6,
                        3, 0.4, 0.1, 0.4, 0.0);
            }
            case "LLR" -> {
                comboId = 2;
                comboTitle = "⚡ [Phá Giáp Đột Kích · L-L-R]";
                color = ChatFormatting.AQUA;
                Vec3 look = player.getLookAngle();
                player.setDeltaMovement(look.x * 0.85, 0.18, look.z * 0.85);
                player.hurtMarked = true;
                applyMeleeArc(sl, player, 4.2, 7.0f, 0.9);
                sl.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0f, 0.9f);
                sl.sendParticles(ParticleTypes.CRIT,
                        player.getX() + look.x * 1.8, player.getY() + 1.0, player.getZ() + look.z * 1.8,
                        18, 0.4, 0.3, 0.4, 0.15);
            }
            case "LRL" -> {
                comboId = 3;
                comboTitle = "✦ [Kiếm Khí Hộ Thân · L-R-L]";
                color = ChatFormatting.LIGHT_PURPLE;
                applyMeleeArc(sl, player, 5.5, 5.5f, 0.70);
                sl.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 1.35f);
                sl.sendParticles(ParticleTypes.ENCHANT,
                        player.getX(), player.getY() + 1.0, player.getZ(),
                        24, 1.2, 0.5, 1.2, 0.25);
            }
            default -> {
                comboId = 3;
                comboTitle = "✦ [Kiếm Khí Hộ Thân · " + formatCombo(seq) + "]";
                color = ChatFormatting.LIGHT_PURPLE;
                applyMeleeArc(sl, player, 5.5, 4.5f, 0.65);
                sl.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 1.35f);
                sl.sendParticles(ParticleTypes.ENCHANT,
                        player.getX(), player.getY() + 1.0, player.getZ(),
                        24, 1.2, 0.5, 1.2, 0.25);
            }
        }

        VersionCompat.setScore(server, player.getScoreboardName(), "eg.last_combo", comboId);
        VersionCompat.sendActionBar(player, Component.literal(comboTitle).withStyle(color, ChatFormatting.BOLD));
    }

    private void applyMeleeArc(ServerLevel level, ServerPlayer attacker, double radius, float bonusDamage, double knockback) {
        Vec3 center = attacker.position().add(attacker.getLookAngle().scale(radius * 0.45));
        AABB box = new AABB(center, center).inflate(radius * 0.65, 1.8, radius * 0.65);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != attacker && e.isAlive() && !VersionCompat.hasTag(e, "eg_companion"));
        for (LivingEntity target : targets) {
            target.hurtServer(level, level.damageSources().playerAttack(attacker), bonusDamage);
            Vec3 push = target.position().subtract(attacker.position()).normalize().scale(knockback);
            target.push(push.x, 0.22, push.z);
        }
    }

    private void renderSkillSlotNotice(ServerPlayer player, CombatState st) {
        StringBuilder bar = new StringBuilder("✦ Chiêu Thức: ");
        for (int i = 1; i <= config.maxSkillSlots; i++) {
            if (i == st.activeSkillSlot) {
                bar.append("[").append(i).append("] ");
            } else {
                bar.append(i).append(" ");
            }
        }
        VersionCompat.sendActionBar(player, Component.literal(bar.toString().trim()).withStyle(ChatFormatting.AQUA));
    }

    private static String formatCombo(String raw) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            if (i > 0) sb.append("-");
            sb.append(raw.charAt(i));
        }
        return sb.toString();
    }
}
