package com.nbk.uibridge;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wave 3C + Full Scroll Hub v1.3 (Full-90-Slot Live Refresh Canvas).
 * - Replaces all legacy /trigger chat menus with seamless Xuanhuan Ink-Wash Scroll pages:
 *     * hub       : Trung Tam Tu Tien (all core actions + context Admin Test)
 *     * stats     : Ho So & Cong Diem Ngu Duy (+1 / +5 live refresh)
 *     * wings_eye : Canh 3D (5 forms) & Phap Nhan (Toggle / Attack / Glow)
 *     * settings  : Cai Dat Than Phap, The Luc, Ho Dao & Cam Nang
 *     * admin     : Bang Test Nhanh & Bao Kho (Creative / tag nbk_admin only)
 */
public class VirtualGuiBridge {
    private static final Identifier TOOLTIP_SCROLL = Identifier.fromNamespaceAndPath("er_gen", "nbk_scroll");
    private static final String PUA_SCROLL_HUB   = "\uE582\uE507\uE583";
    private static final String PUA_SCROLL_STATS = "\uE582\uE508\uE583";

    private final BridgeConfig config;

    public VirtualGuiBridge(BridgeConfig config) {
        this.config = config;
    }

    public String getActiveBackendName() {
        if (config.preferPolymerSgui && VersionCompat.isPolymerSguiAvailable()) {
            return "Polymer/SGUI + Full-90-Slot Scroll Canvas";
        }
        return "Full-90-Slot Scroll Canvas (0-dep)";
    }

    public void onServerTick(MinecraftServer server) {
        if (!config.enableVirtualGui) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            String name = player.getScoreboardName();
            int req = VersionCompat.getScore(server, name, "eg.open_hub", 0);
            if (req >= 1) {
                VersionCompat.setScore(server, name, "eg.open_hub", 0);
                switch (req) {
                    case 2 -> openMenu(player, "stats");
                    case 3 -> openMenu(player, "wings_eye");
                    case 4 -> openMenu(player, "settings");
                    case 5 -> openMenu(player, "admin");
                    default -> openMenu(player, "hub");
                }
            }
        }
    }

    public void openMenu(ServerPlayer player, String menuId) {
        if (!config.enableVirtualGui || player == null) return;
        switch (menuId.toLowerCase()) {
            case "stats", "5d", "nguduy" -> openStatsScroll(player);
            case "wings", "eye", "wings_eye" -> openWingsEyeScroll(player);
            case "settings", "config" -> openSettingsScroll(player);
            case "admin", "test" -> openAdminScroll(player);
            case "shop" -> runDatapackCmd(player, "trigger eg_exchange set 1");
            case "auction" -> runDatapackCmd(player, "trigger eg_exchange set 4");
            case "bag" -> runDatapackCmd(player, "trigger eg_bag set 1");
            case "skills" -> runDatapackCmd(player, "trigger eg_skills set 1");
            default -> openHubScroll(player);
        }
    }

    private Component buildScrollTitle(ServerPlayer player, String puaGlyph, String fallbackTitle) {
        if (config.stripPuaTitleForBedrock && VersionCompat.isBedrockPlayer(player)) {
            return Component.literal(fallbackTitle).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        }
        Style fontStyle = VersionCompat.applyFont(Style.EMPTY.withColor(ChatFormatting.WHITE), "er_gen", "gui");
        return Component.literal(puaGlyph).withStyle(fontStyle);
    }

    private boolean isAdminPlayer(ServerPlayer player) {
        return player.isCreative() || VersionCompat.hasTag(player, "nbk_admin");
    }

    // =========================================================================
    // PAGE 1: TRUNG TAM TU TIEN (HUB CHINH)
    // =========================================================================
    private void openHubScroll(ServerPlayer player) {
        SimpleContainer inv = new SimpleContainer(90);
        Map<Integer, Runnable> actions = new HashMap<>();
        populateHubScroll(player, inv, actions);

        Component title = buildScrollTitle(player, PUA_SCROLL_HUB, "✦ TRUNG TÂM TU TIÊN");
        player.openMenu(new SimpleMenuProvider(
                (syncId, playerInv, p) -> new VirtualScrollMenu(syncId, playerInv, inv, actions),
                title
        ));
    }

    private void populateHubScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();
        int step = VersionCompat.getScore(server, name, "eg.step_1", 1);
        int realm = VersionCompat.getScore(server, name, "eg.realm_1", 1);
        int cp = VersionCompat.getScore(server, name, "eg.combat_power", 0);
        int pts = VersionCompat.getScore(server, name, "eg.stat_pts", 0);
        int stones = VersionCompat.getScore(server, name, "eg.spirit_stones", 0);
        int qgCharge = VersionCompat.getScore(server, name, "eg.qg_charge", 0);

        // Top Center Crest (slot 4)
        putBtn(inv, actions, 4, Items.NETHER_STAR, "✦ TRUNG TÂM TU TIÊN · NGŨ BỘ KHÚC", ChatFormatting.GOLD,
                List.of(
                        lore("Cảnh Giới: Bước " + step + " · Cấp " + realm, ChatFormatting.AQUA),
                        lore("Chiến Lực: " + cp + " │ Linh Thạch: " + stones, ChatFormatting.YELLOW),
                        lore("Điểm Tiềm Năng: " + pts + " │ Đại Khinh Công: " + qgCharge + "/" + config.qgUltimateChargeRequired,
                                pts > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                        lore("▶ Bấm để mở Hồ Sơ & Cộng Điểm Ngũ Duy", ChatFormatting.YELLOW)
                ),
                () -> openStatsScroll(player));

        // Left Column (slots 11, 20, 29, 38)
        putBtn(inv, actions, 11, Items.BOOK, "📊 Hồ Sơ & Cộng Điểm Ngũ Duy", ChatFormatting.GREEN,
                List.of(
                        lore("Xem đầy đủ 18 Chỉ Số Thực Tế", ChatFormatting.GRAY),
                        lore("Cộng nhanh [+1] / [+5] Ngũ Duy tại chỗ!", ChatFormatting.YELLOW),
                        lore("▶ Đang có " + pts + " Điểm Tiềm Năng", pts > 0 ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY)
                ),
                () -> openStatsScroll(player));

        putBtn(inv, actions, 20, Items.EXPERIENCE_BOTTLE, "⚡ Cảnh Giới & Đột Phá", ChatFormatting.GOLD,
                List.of(
                        lore("Đột phá bình cảnh khi Tu Vi đạt 100%", ChatFormatting.GRAY),
                        lore("Mở trang Đột Phá / Áp Chế Đạo Cơ", ChatFormatting.AQUA)
                ),
                () -> closeAndRun(player, "trigger eg_break set 1"));

        putBtn(inv, actions, 29, Items.BLAZE_POWDER, "✦ Đài Công Pháp & Chiêu Thức", ChatFormatting.GOLD,
                List.of(lore("Quản lý 5 Ô Chiêu Thức & Học Công Pháp", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_skills set 1"));

        putBtn(inv, actions, 38, Items.REDSTONE, "🩸 Huyết Mạch & Pháp Nhãn", ChatFormatting.RED,
                List.of(
                        lore("Mở Huyết Mạch Tiên Thiên", ChatFormatting.GRAY),
                        lore("(Cánh 3D & Pháp Nhãn nằm ở nút Cánh bên dưới)", ChatFormatting.DARK_GRAY)
                ),
                () -> closeAndRun(player, "trigger eg_bloodline set 1"));

        // Center Column (slots 13, 22, 31, 40)
        putBtn(inv, actions, 13, Items.HEART_OF_THE_SEA, "☯ Áp Chế Đạo Cơ Hoàn Mỹ", ChatFormatting.AQUA,
                List.of(lore("Nén tu vi củng cố Đạo Cơ trước khi Đột Phá", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_suppress set 1"));

        putBtn(inv, actions, 22, Items.ENDER_EYE, "🧘 Ngồi Thiền / Thu Công", ChatFormatting.GREEN,
                List.of(lore("Tọa thiền hấp thu linh khí (+2/s · Động Phủ x2)", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_cultivate set 1"));

        putBtn(inv, actions, 31, Items.ELYTRA, "🪽 Cánh 3D & 👁 Pháp Nhãn", ChatFormatting.AQUA,
                List.of(
                        lore("Chọn trực tiếp 5 Hệ Cánh 3D ngay trên Cuộn Tranh", ChatFormatting.YELLOW),
                        lore("Bật/Tắt Pháp Nhãn, Thần Thức Công Kích & Viền Soi", ChatFormatting.LIGHT_PURPLE)
                ),
                () -> openWingsEyeScroll(player));

        putBtn(inv, actions, 40, Items.CHEST, "🎒 Nhẫn Trữ Vật Không Gian", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Mở Kho Nhẫn Trữ Vật (từ xa mọi nơi)", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_bag set 1"));

        // Right Column (slots 15, 24, 33, 42)
        putBtn(inv, actions, 15, Items.LEAD, "🦊 Gọi / Thu Linh Thú 3D", ChatFormatting.AQUA,
                List.of(lore("Triệu hồi hoặc thu hồi Bạn Đồng Hành 3D", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_pet set 1"));

        putBtn(inv, actions, 24, Items.EMERALD, "⚖ Chợ Vạn Bảo Các", ChatFormatting.GREEN,
                List.of(lore("Mở Chợ Liên Giới & Sàn Giao Dịch P2P", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_exchange set 1"));

        putBtn(inv, actions, 33, Items.GOLD_INGOT, "🏛 Đấu Giá Trường", ChatFormatting.YELLOW,
                List.of(lore("Tham gia đấu giá bảo vật & Túi Mù", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_exchange set 4"));

        putBtn(inv, actions, 42, Items.ENDER_CHEST, "🛡 Trang Bị & Khí Hải", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Mở bảng 5 Ô Trang Bị Khí Hải 3D", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_equip set 1"));

        // Lower Scroll Utility Row (slots 64..70)
        putBtn(inv, actions, 64, Items.DIAMOND_SWORD, "⚔ Chế Độ Chiến Đấu", ChatFormatting.YELLOW,
                List.of(lore("Bật/Tắt Thanh Skill (5–9) & Combo Chuột L/R", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "nbkbridge skill toggle"));

        putBtn(inv, actions, 65, Items.WRITABLE_BOOK, "🏛 Tông Môn & Truyền Tin", ChatFormatting.GOLD,
                List.of(lore("Mở giao diện Tông Môn / Bang Hội", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_sect set 10"));

        putBtn(inv, actions, 66, Items.COMPASS, "⚙ Cài Đặt Thân Pháp & Sách", ChatFormatting.AQUA,
                List.of(
                        lore("Đổi Phím Lướt, Kiểu Stamina, Hộ Đạo", ChatFormatting.GRAY),
                        lore("Nhận lại Sách Tân Thủ & Sách Nghề", ChatFormatting.YELLOW)
                ),
                () -> openSettingsScroll(player));

        if (isAdminPlayer(player)) {
            putBtn(inv, actions, 67, Items.BEACON, "🛠 Bảng Test & Bảo Khố (Admin)", ChatFormatting.GOLD,
                    List.of(lore("Mở toàn bộ công cụ Test & Bảo Khố 3D trên Cuộn Tranh", ChatFormatting.YELLOW)),
                    () -> openAdminScroll(player));
        } else {
            putBtn(inv, actions, 67, Items.FEATHER, "⚡ Đổi Phím Lướt Nhanh", ChatFormatting.AQUA,
                    List.of(lore("Xoay: Tap Shift (Mặc định) / Ctrl Hold / Toggle", ChatFormatting.GRAY)),
                    () -> closeAndRun(player, "trigger eg_stam set 2"));
        }

        putBtn(inv, actions, 68, Items.CLOCK, "✉ Truyền Tin Thần Thức", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Gửi tin nhắn riêng tới đạo hữu", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_msg set 1"));

        putBtn(inv, actions, 69, Items.BARRIER, "🧹 Dọn Hiệu Ứng VFX", ChatFormatting.RED,
                List.of(lore("Xóa toàn bộ hạt/display rác tối ưu FPS", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_clearvfx set 1"));

        putBtn(inv, actions, 70, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện & trả lại túi đồ", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 2: HO SO & CONG DIEM NGU DUY (LIVE REFRESH)
    // =========================================================================
    private void openStatsScroll(ServerPlayer player) {
        SimpleContainer inv = new SimpleContainer(90);
        Map<Integer, Runnable> actions = new HashMap<>();
        populateStatsScroll(player, inv, actions);

        Component title = buildScrollTitle(player, PUA_SCROLL_STATS, "📊 HỒ SƠ & NGŨ DUY RPG");
        player.openMenu(new SimpleMenuProvider(
                (syncId, playerInv, p) -> new VirtualScrollMenu(syncId, playerInv, inv, actions),
                title
        ));
    }

    private void populateStatsScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();

        int step = VersionCompat.getScore(server, name, "eg.step_1", 1);
        int realm = VersionCompat.getScore(server, name, "eg.realm_1", 1);
        int exp = VersionCompat.getScore(server, name, "eg.exp_1", 0);
        int expMax = VersionCompat.getScore(server, name, "eg.exp_max_1", 100);
        int cp = VersionCompat.getScore(server, name, "eg.combat_power", 0);
        int hp = VersionCompat.getScore(server, name, "eg.hp", 20);
        int maxHp = VersionCompat.getScore(server, name, "eg.max_hp", 20);
        int body = VersionCompat.getScore(server, name, "eg.body_power", 0);
        int qi = VersionCompat.getScore(server, name, "eg.qi", 0);
        int qiMax = VersionCompat.getScore(server, name, "eg.qi_max", 100);
        int qiRegen = VersionCompat.getScore(server, name, "eg.qi_regen", 0);
        int stam = VersionCompat.getScore(server, name, "eg.stam", 100);
        int stamMax = VersionCompat.getScore(server, name, "eg.stam_max", 100);
        int extAtk = VersionCompat.getScore(server, name, "eg.ext_atk", 0);
        int armorPen = VersionCompat.getScore(server, name, "eg.armor_pen", 0);
        int elemAtk = VersionCompat.getScore(server, name, "eg.elem_atk", 0);
        int shieldPen = VersionCompat.getScore(server, name, "eg.shield_pen", 0);
        int critRate = VersionCompat.getScore(server, name, "eg.crit_rate", 0);
        int critDmg = VersionCompat.getScore(server, name, "eg.crit_dmg", 150);
        int parry = VersionCompat.getScore(server, name, "eg.parry_rate", 0);
        int critRes = VersionCompat.getScore(server, name, "eg.crit_res", 0);
        int elemRes = VersionCompat.getScore(server, name, "eg.elem_res", 0);
        int soul = VersionCompat.getScore(server, name, "eg.soul_power", 0);
        int blTier = VersionCompat.getScore(server, name, "eg.bl1_tier", 0);
        int blPure = VersionCompat.getScore(server, name, "eg.bl1_purity", 0);

        int pts = VersionCompat.getScore(server, name, "eg.stat_pts", 0);
        int sStr = VersionCompat.getScore(server, name, "eg.s_str", 0);
        int sQi  = VersionCompat.getScore(server, name, "eg.s_qihai", 0);
        int sAgi = VersionCompat.getScore(server, name, "eg.s_agi", 0);
        int sVit = VersionCompat.getScore(server, name, "eg.s_vit", 0);
        int sEnd = VersionCompat.getScore(server, name, "eg.s_end", 0);

        putBtn(inv, actions, 11, Items.PLAYER_HEAD, "✦ HỒ SƠ TU SĨ: " + name, ChatFormatting.GOLD,
                List.of(
                        lore("Cảnh Giới: Bước " + step + " · Cấp " + realm, ChatFormatting.AQUA),
                        lore("Tu Vi: " + exp + " / " + expMax, ChatFormatting.GREEN),
                        lore("⚔ CHIẾN LỰC TỔNG: " + cp, ChatFormatting.YELLOW),
                        lore("💎 Điểm Tiềm Năng Dư: " + pts + " điểm", pts > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                ), null);

        putBtn(inv, actions, 29, Items.EXPERIENCE_BOTTLE, "⚡ Điểm Tiềm Năng Dư: " + pts, pts > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY,
                List.of(
                        lore("Bấm nút [+1] hoặc [+5] bên dưới", ChatFormatting.YELLOW),
                        lore("Chỉ số tự tính lại tức thì tại chỗ!", ChatFormatting.AQUA)
                ), null);

        putBtn(inv, actions, 14, Items.APPLE, "♥ Sinh Tồn & Khí Huyết", ChatFormatting.RED,
                List.of(
                        lore("Máu: " + hp + " / " + maxHp, ChatFormatting.WHITE),
                        lore("Linh Lực: " + qi + " / " + qiMax + " (+" + qiRegen + "/s)", ChatFormatting.AQUA),
                        lore("Thể Lực: " + stam + " / " + stamMax, ChatFormatting.YELLOW),
                        lore("Nhục Thân: " + body, ChatFormatting.GOLD)
                ), null);

        putBtn(inv, actions, 16, Items.IRON_SWORD, "⚔ Công Kích & Xuyên Phá", ChatFormatting.GOLD,
                List.of(
                        lore("Ngoại Công: " + extAtk + " │ Phá Giáp: " + armorPen + "%", ChatFormatting.RED),
                        lore("Nội Tố: " + elemAtk + " │ Phá Thuẫn: " + shieldPen + "%", ChatFormatting.AQUA)
                ), null);

        putBtn(inv, actions, 32, Items.SHIELD, "🛡 Bạo Kích & Phòng Thủ", ChatFormatting.GREEN,
                List.of(
                        lore("Hội Tâm: " + critRate + "% │ ST Bạo: " + critDmg + "%", ChatFormatting.YELLOW),
                        lore("Cách Đáng: " + parry + "% │ Kháng Bạo: " + critRes + "%", ChatFormatting.GREEN),
                        lore("Kháng Nguyên Tố: " + elemRes + "% │ Thần Thức: " + soul, ChatFormatting.LIGHT_PURPLE)
                ), null);

        putBtn(inv, actions, 34, Items.REDSTONE, "🩸 Huyết Mạch Tiên Thiên", ChatFormatting.DARK_RED,
                List.of(
                        lore("Huyết Mạch Ô 1: Bậc " + blTier, ChatFormatting.GOLD),
                        lore("Độ Thuần Khiết: " + blPure + "%", ChatFormatting.YELLOW),
                        lore("▶ Bấm để mở Chi Tiết Huyết Mạch", ChatFormatting.GRAY)
                ),
                () -> closeAndRun(player, "trigger eg_bloodline set 1"));

        addNguDuyColumn(player, inv, actions, 56, Items.NETHERITE_SWORD, "⚔ Lực Lượng", sStr, ChatFormatting.RED,
                "+0.8 Ngoại Công · +1.2% Phá Phòng · +1.5% Hội Thương", 11, 21);
        addNguDuyColumn(player, inv, actions, 57, Items.HEART_OF_THE_SEA, "⚡ Khí Hải", sQi, ChatFormatting.AQUA,
                "+3 Nội Công · +20 Linh Lực · +1.5 Hồi/s · +1.2% Phá Thuẫn", 12, 22);
        addNguDuyColumn(player, inv, actions, 58, Items.FEATHER, "🍃 Thân Pháp", sAgi, ChatFormatting.GREEN,
                "+1.5 Tốc Đánh · +1% Hội Thương · +1% Né · -CD Skill", 13, 23);
        addNguDuyColumn(player, inv, actions, 59, Items.GOLDEN_CHESTPLATE, "🛡 Căn Cốt", sVit, ChatFormatting.GOLD,
                "+5 HP · +0.5% Kháng Bạo · +1% Kháng Tố · Miễn Choáng", 14, 24);
        addNguDuyColumn(player, inv, actions, 60, Items.SLIME_BALL, "💪 Nại Lực", sEnd, ChatFormatting.YELLOW,
                "+10 Thể Lực · +0.5 Hồi/s · +1% Kháng Bạo · Phản Chấn", 15, 25);

        putBtn(inv, actions, 81, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính", ChatFormatting.GRAY)),
                () -> openHubScroll(player));

        putBtn(inv, actions, 85, Items.WATER_BUCKET, "♻ Tẩy Điểm Ngũ Duy", ChatFormatting.RED,
                List.of(
                        lore("Hoàn lại 100% Điểm Tiềm Năng để đổi build", ChatFormatting.YELLOW),
                        lore("(Lần đầu Miễn Phí · Lần 2+ tốn 200 Linh Thạch)", ChatFormatting.GRAY)
                ),
                () -> closeAndRun(player, "trigger eg_stats set 90"));

        putBtn(inv, actions, 89, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện & trả lại túi đồ", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 3: CANH 3D & PHAP NHAN (TRUC TIEP TREN CUON TRANH!)
    // =========================================================================
    private void openWingsEyeScroll(ServerPlayer player) {
        SimpleContainer inv = new SimpleContainer(90);
        Map<Integer, Runnable> actions = new HashMap<>();
        populateWingsEyeScroll(player, inv, actions);

        Component title = buildScrollTitle(player, PUA_SCROLL_HUB, "🪽 CÁNH 3D & PHÁP NHÃN");
        player.openMenu(new SimpleMenuProvider(
                (syncId, playerInv, p) -> new VirtualScrollMenu(syncId, playerInv, inv, actions),
                title
        ));
    }

    private void populateWingsEyeScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();
        int wingsOn = VersionCompat.getScore(server, name, "eg.wings_on", 0);
        int eyeOn = VersionCompat.getScore(server, name, "eg.eye_active", 0);
        int eyeAtk = VersionCompat.getScore(server, name, "eg.eye_atk", 0);
        int eyeGlow = VersionCompat.getScore(server, name, "eg.eye_glow", 1);

        // Upper: Wings 3D
        putBtn(inv, actions, 13, Items.ELYTRA, wingsOn == 1 ? "🪽 Cánh 3D: ĐANG BẬT (Bấm Tắt)" : "🪽 Cánh 3D: ĐANG TẮT (Bấm Bật)",
                wingsOn == 1 ? ChatFormatting.GREEN : ChatFormatting.YELLOW,
                List.of(
                        lore("Cường hóa Khinh Công (+25% lực, -25% tiêu hao)", ChatFormatting.AQUA),
                        lore("Mẹo: Ấn F5 (góc nhìn thứ 3) để ngắm Cánh 3D sau lưng!", ChatFormatting.GRAY)
                ),
                () -> closeAndRun(player, "trigger eg_wings set 1"));

        putBtn(inv, actions, 20, Items.FEATHER, "❄ Hệ 1: Băng Tuyết Tinh Hạc Dực", ChatFormatting.AQUA,
                List.of(lore("Chuyển sang Cánh Hạc Băng Tuyết & Bật ngay", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_wings set 11"));
        putBtn(inv, actions, 21, Items.AMETHYST_SHARD, "⚡ Hệ 2: Cực Cảnh Lôi Hoàn Dực", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Chuyển sang Cánh Lôi Hoàn & Bật ngay", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_wings set 12"));
        putBtn(inv, actions, 22, Items.BLAZE_POWDER, "🔥 Hệ 3: Lục Dực Phượng Hoàng", ChatFormatting.RED,
                List.of(lore("Chuyển sang Cánh Phượng Hoàng & Bật ngay", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_wings set 13"));
        putBtn(inv, actions, 23, Items.ENDER_EYE, "🌑 Hệ 4: Tiên Di U Minh Cốt Dực", ChatFormatting.DARK_PURPLE,
                List.of(lore("Chuyển sang U Minh Cốt Dực & Bật ngay", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_wings set 14"));
        putBtn(inv, actions, 24, Items.NETHER_STAR, "👑 Hệ 5: Đạp Thiên Bát Dực Hoàng Kim", ChatFormatting.GOLD,
                List.of(lore("Chuyển sang Bát Dực Hoàng Kim & Bật ngay", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_wings set 15"));

        // Lower: Phap Nhan
        putBtn(inv, actions, 65, Items.ENDER_EYE, eyeOn == 1 ? "👁 Pháp Nhãn: ĐANG BẬT" : "👁 Pháp Nhãn: ĐANG TẮT",
                eyeOn == 1 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY,
                List.of(lore("Bật/Tắt Pháp Nhãn soi cảnh giới & nhìn đêm", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_eye set 1"));

        putBtn(inv, actions, 67, Items.DIAMOND_SWORD, eyeAtk == 1 ? "⚔ Thần Thức Công Kích: BẬT" : "⚔ Thần Thức Công Kích: TẮT",
                eyeAtk == 1 ? ChatFormatting.RED : ChatFormatting.YELLOW,
                List.of(lore("Ngắm địch để công kích Thần Thức (-25 Linh Lực · Cấp 3+)", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_eye set 2"));

        putBtn(inv, actions, 69, Items.DIAMOND, eyeGlow == 1 ? "✨ Viền Sáng Mục Tiêu: BẬT" : "✨ Viền Sáng Mục Tiêu: TẮT",
                eyeGlow == 1 ? ChatFormatting.AQUA : ChatFormatting.GRAY,
                List.of(lore("Bật/Tắt viền phát sáng quanh địch bị Pháp Nhãn soi", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_eye set 3"));

        putBtn(inv, actions, 81, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính", ChatFormatting.GRAY)),
                () -> openHubScroll(player));
        putBtn(inv, actions, 89, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 4: CAI DAT THAN PHAP & CAM NANG
    // =========================================================================
    private void openSettingsScroll(ServerPlayer player) {
        SimpleContainer inv = new SimpleContainer(90);
        Map<Integer, Runnable> actions = new HashMap<>();

        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();
        int dashMode = VersionCompat.getScore(server, name, "eg.dash_key_mode", 0);
        int stamStyle = VersionCompat.getScore(server, name, "eg.stam_style", 0);
        int allyAssist = VersionCompat.getScore(server, name, "eg.ally_assist", 1);

        String dashLabel = switch (dashMode) {
            case 1 -> "Giữ Ctrl (Sprint)";
            case 2 -> "Bật/Tắt Ctrl (Toggle)";
            default -> "Tap Shift + WASD (Mặc định)";
        };

        putBtn(inv, actions, 20, Items.FEATHER, "⚡ Phím Lướt: " + dashLabel, ChatFormatting.AQUA,
                List.of(
                        lore("Bấm để xoay vòng giữa 3 kiểu phím Lướt", ChatFormatting.GRAY),
                        lore("Khinh Công: Space trên không · Thăng Không: Shift+Space", ChatFormatting.YELLOW)
                ),
                () -> closeAndRun(player, "trigger eg_stam set 2"));

        putBtn(inv, actions, 22, Items.HEART_OF_THE_SEA, "💠 Kiểu Thanh Thể Lực: " + (stamStyle == 1 ? "Vòng Tròn" : "Lục Giác"), ChatFormatting.GREEN,
                List.of(lore("Đổi giao diện biểu tượng Thể Lực bên góc phải", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_stam set 1"));

        putBtn(inv, actions, 24, Items.SHIELD, allyAssist == 1 ? "⚔ Hộ Đạo Đánh Theo Chủ: BẬT" : "🛡 Hộ Đạo Đánh Theo Chủ: TẮT",
                allyAssist == 1 ? ChatFormatting.GREEN : ChatFormatting.YELLOW,
                List.of(lore("Chuyển chế độ hỗ trợ tấn công của Linh Thú / Hộ Vệ", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_menu set 7"));

        putBtn(inv, actions, 66, Items.BOOK, "📘 Nhận Sách Tân Thủ", ChatFormatting.GREEN,
                List.of(lore("Nhận lại Cẩm Nang Tu Tiên v5.8+", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_menu set 6"));

        putBtn(inv, actions, 68, Items.WRITABLE_BOOK, "📚 Nhận Sách Nghề", ChatFormatting.AQUA,
                List.of(lore("Nhận lại Cẩm Nang Luyện Đan / Luyện Khí / Phù Đạo", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_job set 70"));

        putBtn(inv, actions, 81, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính", ChatFormatting.GRAY)),
                () -> openHubScroll(player));
        putBtn(inv, actions, 89, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);

        Component title = buildScrollTitle(player, PUA_SCROLL_HUB, "⚙ CÀI ĐẶT THÂN PHÁP");
        player.openMenu(new SimpleMenuProvider(
                (syncId, playerInv, p) -> new VirtualScrollMenu(syncId, playerInv, inv, actions),
                title
        ));
    }

    // =========================================================================
    // PAGE 5: BANG TEST ADMIN (CHUẨN CREATIVE / TAG NBK_ADMIN)
    // =========================================================================
    private void openAdminScroll(ServerPlayer player) {
        if (!isAdminPlayer(player)) {
            VersionCompat.sendChat(player, Component.literal("🔒 [Admin] Chỉ Creative hoặc tag nbk_admin mới mở được Bảng Test!")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        SimpleContainer inv = new SimpleContainer(90);
        Map<Integer, Runnable> actions = new HashMap<>();

        putBtn(inv, actions, 11, Items.ENDER_CHEST, "📦 Bảo Khố Sáng Tạo 3D", ChatFormatting.GOLD,
                List.of(lore("Mở Bảo Khố 5 Trang chứa toàn bộ Pháp Bảo & Đan Dược", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_kit set 1"));
        putBtn(inv, actions, 12, Items.CHEST, "🎁 Nhận 5 Rương Kit Tiên Nghịch", ChatFormatting.AQUA,
                List.of(lore("Trao 5 Shulker Box đầy đủ trang bị test", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "function tien_nghich:give_kit"));
        putBtn(inv, actions, 13, Items.EXPERIENCE_BOTTLE, "⚡ +1000 Tu Vi & +500 Linh Lực", ChatFormatting.YELLOW,
                List.of(lore("Bơm nhanh Tu Vi & Linh Lực tối đa", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 5"));
        putBtn(inv, actions, 14, Items.NETHER_STAR, "🎲 Mở Đài Roll Huyết Mạch", ChatFormatting.GOLD,
                List.of(lore("Mở lại Đài Thiên Mệnh (xác nhận 3 bước)", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_menu set 3"));
        putBtn(inv, actions, 15, Items.DIAMOND_SWORD, "🎯 Triệu Hồi Hình Nhân DPS", ChatFormatting.RED,
                List.of(lore("Hình Nhân Bất Tử đo sát thương Nghịch Thủy Hàn", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_dps set 1"));

        putBtn(inv, actions, 29, Items.IRON_SWORD, "🧟 Gọi Quái & Tiểu Thi Vương", ChatFormatting.GREEN,
                List.of(lore("Triệu hồi 3 cấp quái Tu Luyện (C18/C32/C42)", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 2"));
        putBtn(inv, actions, 30, Items.NETHERITE_SWORD, "👹 Gọi Mini-Boss & NPC", ChatFormatting.RED,
                List.of(lore("Huyền Pháp Lão Tổ & các NPC Tiên Nghịch", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 3"));
        putBtn(inv, actions, 31, Items.BEACON, "🤖 Thử Hệ Thống Bí Ẩn", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Mở khóa Ký Chủ & Không Gian Hệ Thống", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 4"));
        putBtn(inv, actions, 32, Items.COMPASS, "🗿 Dựng Bia Thiên Cơ Bảng", ChatFormatting.AQUA,
                List.of(lore("Dựng Bia Thiên Cơ Bảng 3D giám sát đột phá 50m", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 6"));
        putBtn(inv, actions, 33, Items.LEAD, "🦟⚡ Gọi Linh Thú Dạng 2", ChatFormatting.GOLD,
                List.of(lore("Tử Kim Văn Vương & Lôi Hoàng Thiềm", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 7"));

        putBtn(inv, actions, 66, Items.REDSTONE_TORCH, "🔇 Bật/Tắt Dòng Trigger Chat", ChatFormatting.YELLOW,
                List.of(lore("Ẩn/Hiện dòng Triggered [...] trong khung chat", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 8"));
        putBtn(inv, actions, 68, Items.BOOK, "🔎 Chạy Debug Status", ChatFormatting.GRAY,
                List.of(lore("Kiểm tra trạng thái hệ thống & đếm entity", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 9"));

        putBtn(inv, actions, 81, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính", ChatFormatting.GRAY)),
                () -> openHubScroll(player));
        putBtn(inv, actions, 89, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);

        Component title = buildScrollTitle(player, PUA_SCROLL_HUB, "🛠 BẢNG TEST ADMIN");
        player.openMenu(new SimpleMenuProvider(
                (syncId, playerInv, p) -> new VirtualScrollMenu(syncId, playerInv, inv, actions),
                title
        ));
    }

    private void addNguDuyColumn(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions,
                                 int topSlot, Item icon, String label, int val, ChatFormatting color,
                                 String effectDesc, int trigPlus1, int trigPlus5) {
        putBtn(inv, actions, topSlot, icon, label + ": " + val, color,
                List.of(
                        lore(effectDesc, ChatFormatting.GRAY),
                        lore("Mốc thức tỉnh: 15 / 30 / 50 điểm", ChatFormatting.YELLOW)
                ), null);

        putBtn(inv, actions, topSlot + 9, Items.EMERALD, "[+1] " + label, ChatFormatting.GREEN,
                List.of(lore("Cộng +1 điểm vào " + label + " (cập nhật tức thì!)", ChatFormatting.GRAY)),
                () -> applyStatAndRefresh(player, inv, actions, trigPlus1));

        putBtn(inv, actions, topSlot + 18, Items.GOLD_NUGGET, "[+5] " + label, ChatFormatting.GOLD,
                List.of(lore("Cộng +5 điểm (hoặc hết điểm dư) vào " + label, ChatFormatting.GRAY)),
                () -> applyStatAndRefresh(player, inv, actions, trigPlus5));
    }

    private void applyStatAndRefresh(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions, int triggerVal) {
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();
        int beforePts = VersionCompat.getScore(server, name, "eg.stat_pts", 0);
        if (beforePts <= 0) {
            if (player.level() instanceof ServerLevel sl) {
                sl.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6f, 0.8f);
            }
            return;
        }
        VersionCompat.setScore(server, name, "eg_stats", triggerVal);
        VersionCompat.runAsPlayer(server, player, "function er_core:player/stats_hub");
        populateStatsScroll(player, inv, actions);
        player.containerMenu.broadcastChanges();
    }

    private void closeAndRun(ServerPlayer player, String cmd) {
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        player.closeContainer();
        server.execute(() -> runDatapackCmd(player, cmd));
    }

    private void runDatapackCmd(ServerPlayer player, String cmd) {
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        VersionCompat.runAsPlayer(server, player, cmd);
    }

    private static void putBtn(SimpleContainer inv, Map<Integer, Runnable> actions, int slot,
                               Item item, String label, ChatFormatting color,
                               List<Component> loreLines, Runnable onClick) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME,
                Component.literal(label).withStyle(s -> s.withColor(color).withBold(true).withItalic(false)));
        if (loreLines != null && !loreLines.isEmpty()) {
            stack.set(DataComponents.LORE, new ItemLore(loreLines));
        }
        stack.set(DataComponents.TOOLTIP_STYLE, TOOLTIP_SCROLL);
        inv.setItem(slot, stack);
        if (onClick != null) {
            actions.put(slot, onClick);
        }
    }

    private static Component lore(String text, ChatFormatting color) {
        return Component.literal(text).withStyle(s -> s.withColor(color).withItalic(false));
    }

    private static final class VirtualScrollMenu extends ChestMenu {
        private long lastClickTick = -10L;

        VirtualScrollMenu(int syncId, Inventory playerInv, Container virtual90, Map<Integer, Runnable> actions) {
            super(MenuType.GENERIC_9x6, syncId, playerInv, virtual90, 6);
            for (int i = 0; i < 90 && i < this.slots.size(); i++) {
                final int slotIdx = i;
                Slot orig = this.slots.get(i);
                Slot btnSlot = new Slot(virtual90, slotIdx, orig.x, orig.y) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return false;
                    }

                    @Override
                    public boolean mayPickup(Player player) {
                        if (player instanceof ServerPlayer sp) {
                            long now = sp.level().getGameTime();
                            if (now - lastClickTick >= 2L) {
                                lastClickTick = now;
                                setCarried(ItemStack.EMPTY);
                                Runnable action = actions.get(slotIdx);
                                if (action != null) {
                                    action.run();
                                }
                                broadcastChanges();
                            }
                        }
                        return false;
                    }
                };
                btnSlot.index = orig.index;
                this.slots.set(i, btnSlot);
            }
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public void removed(Player player) {
            super.removed(player);
            if (player instanceof ServerPlayer sp) {
                sp.inventoryMenu.sendAllDataToRemote();
            }
        }
    }
}
