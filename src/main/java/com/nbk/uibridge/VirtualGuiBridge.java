package com.nbk.uibridge;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Wave 3C + Full Scroll Hub v1.4 (In-Place Transitions · Zero Border Overlap · Recessed Slot Frames).
 * - All bottom navigation buttons sit cleanly inside row 8 (slots 72..80), never overlapping scroll border!
 * - Switching between Hub / Cultivation / Wings & Eye / Settings / Admin refreshes the SAME open screen in-place!
 * - Live toggles run immediately & refresh the scroll in-place without closing the Hub!
 */
public class VirtualGuiBridge {
    private static final Identifier TOOLTIP_SCROLL = Identifier.fromNamespaceAndPath("er_gen", "nbk_scroll");
    private static final String PUA_SCROLL_HUB   = "\uE582\uE507\uE583";
    private static final String PUA_SCROLL_STATS = "\uE582\uE508\uE583";
    private static final Set<String> COMPOSITE_FRAMED_ICONS = Set.of(
            "nether_star", "book", "experience_bottle", "blaze_powder", "redstone", "elytra", "ender_eye",
            "diamond_sword", "lead", "emerald", "gold_ingot", "writable_book", "clock", "compass",
            "feather", "barrier", "oak_door", "heart_of_the_sea", "water_bucket", "apple", "iron_sword",
            "netherite_sword", "golden_chestplate", "slime_ball", "arrow", "gold_nugget", "amethyst_shard",
            "diamond", "redstone_torch", "bundle", "shulker_shell", "iron_chestplate", "bone", "saddle",
            "ghast_tear", "totem_of_undying", "lime_dye", "gray_dye"
    );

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
            // Fix 6: Intercept red [X] close button in datapack chest GUIs and close immediately!
            if (player.containerMenu != player.inventoryMenu) {
                ItemStack carried = player.containerMenu.getCarried();
                if (carried != null && !carried.isEmpty()) {
                    Identifier model = carried.get(DataComponents.ITEM_MODEL);
                    Component cname = carried.get(DataComponents.CUSTOM_NAME);
                    boolean isCloseBtn = (model != null && model.toString().equals("er_gen:gui_btn_close"))
                            || (cname != null && cname.getString().contains("[Đóng"));
                    if (isCloseBtn) {
                        player.containerMenu.setCarried(ItemStack.EMPTY);
                        player.closeContainer();
                        playClick(player, 1.0f);
                        continue;
                    }
                }
            }
            String name = player.getScoreboardName();
            int req = VersionCompat.getScore(server, name, "eg.open_hub", 0);
            if (req >= 1) {
                VersionCompat.setScore(server, name, "eg.open_hub", 0);
                switch (req) {
                    case 2 -> openMenu(player, "stats");
                    case 3 -> openMenu(player, "wings_eye");
                    case 4 -> openMenu(player, "settings");
                    case 5 -> openMenu(player, "admin");
                    case 6 -> openMenu(player, "cultivation");
                    case 7 -> openMenu(player, "pet");
                    case 8 -> openMenu(player, "storage");
                    case 9 -> openMenu(player, "bloodline");
                    default -> openMenu(player, "hub");
                }
            }
        }
    }

    public void openMenu(ServerPlayer player, String menuId) {
        if (!config.enableVirtualGui || player == null) return;
        switch (menuId.toLowerCase()) {
            case "stats", "5d", "nguduy" -> openStatsScroll(player);
            case "wings", "eye", "wings_eye" -> openHubCanvasPage(player, "wings_eye");
            case "settings", "config" -> openHubCanvasPage(player, "settings");
            case "admin", "test" -> openHubCanvasPage(player, "admin");
            case "cultivation", "break" -> openHubCanvasPage(player, "cultivation");
            case "pet", "companion" -> openHubCanvasPage(player, "pet");
            case "storage", "bag" -> openHubCanvasPage(player, "storage");
            case "bloodline", "bl" -> openHubCanvasPage(player, "bloodline");
            case "shop" -> openAltarDirectly(player, "trigger eg_exchange set 1", "eg_exch_box");
            case "auction" -> openAltarDirectly(player, "trigger eg_exchange set 4", "eg_exch_box");
            case "skills" -> openAltarDirectly(player, "trigger eg_skills set 1", "eg_skill_altar");
            default -> openHubCanvasPage(player, "hub");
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

    private void openHubCanvasPage(ServerPlayer player, String page) {
        SimpleContainer inv = new SimpleContainer(90);
        Map<Integer, Runnable> actions = new HashMap<>();
        renderHubCanvas(player, inv, actions, page);

        Component title = buildScrollTitle(player, PUA_SCROLL_HUB, "✦ TRUNG TÂM TU TIÊN");
        player.openMenu(new SimpleMenuProvider(
                (syncId, playerInv, p) -> new VirtualScrollMenu(syncId, playerInv, inv, actions),
                title
        ));
    }

    private void switchInPlace(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions, String page) {
        playClick(player, 1.35f);
        renderHubCanvas(player, inv, actions, page);
        player.containerMenu.broadcastChanges();
    }

    private void runAndRefreshInPlace(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions,
                                      String cmd, String page) {
        playClick(player, 1.5f);
        runDatapackCmd(player, cmd);
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        server.execute(() -> {
            renderHubCanvas(player, inv, actions, page);
            if (player.containerMenu != null) {
                player.containerMenu.broadcastChanges();
            }
        });
    }

    private void renderHubCanvas(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions, String page) {
        switch (page) {
            case "wings_eye" -> populateWingsEyeScroll(player, inv, actions);
            case "settings" -> populateSettingsScroll(player, inv, actions);
            case "admin" -> populateAdminScroll(player, inv, actions);
            case "cultivation" -> populateCultivationScroll(player, inv, actions);
            case "pet" -> populatePetScroll(player, inv, actions);
            case "storage" -> populateStorageScroll(player, inv, actions);
            case "bloodline" -> populateBloodlineScroll(player, inv, actions);
            default -> populateHubScroll(player, inv, actions);
        }
    }

    // =========================================================================
    // PAGE 1: TRUNG TAM TU TIEN (HUB CHINH)
    // =========================================================================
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

        // Top Center Crest (slot 4) — SEPARATED from Slot 11 (Hồ Sơ)! Opens Cultivation Overview.
        putBtn(inv, actions, 4, Items.NETHER_STAR, "✦ TRUNG TÂM TU TIÊN · NGŨ BỘ KHÚC", ChatFormatting.GOLD,
                List.of(
                        lore("Cảnh Giới: Bước " + step + " · Cấp " + realm, ChatFormatting.AQUA),
                        lore("Chiến Lực: " + cp + " │ Linh Thạch: " + stones, ChatFormatting.YELLOW),
                        lore("Điểm Tiềm Năng: " + pts + " │ Đại Khinh Công: " + qgCharge + "/" + config.qgUltimateChargeRequired,
                                pts > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                        lore("▶ Bấm để mở nhanh Tu Luyện, Đột Phá & Áp Chế", ChatFormatting.YELLOW)
                ),
                () -> switchInPlace(player, inv, actions, "cultivation"));

        // Left Column (11, 20, 29, 38)
        putBtn(inv, actions, 11, Items.BOOK, "📊 Hồ Sơ & Cộng Điểm Ngũ Duy", ChatFormatting.GREEN,
                List.of(
                        lore("Xem đầy đủ 18 Chỉ Số Thực Tế & Tu Vi Dư", ChatFormatting.GRAY),
                        lore("Cộng nhanh [+1] / [+5] Ngũ Duy tại chỗ!", ChatFormatting.YELLOW),
                        lore("▶ Đang có " + pts + " Điểm Tiềm Năng", pts > 0 ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY)
                ),
                () -> openStatsScroll(player));

        putBtn(inv, actions, 20, Items.EXPERIENCE_BOTTLE, "⚡ Tu Luyện, Đột Phá & Áp Chế", ChatFormatting.GOLD,
                List.of(
                        lore("Mở trang Tu Luyện ngay trên Cuộn Tranh!", ChatFormatting.YELLOW),
                        lore("Ngồi Thiền · Đột Phá · Đột Phá Nhanh · Áp Chế", ChatFormatting.AQUA)
                ),
                () -> switchInPlace(player, inv, actions, "cultivation"));

        putBtn(inv, actions, 29, Items.BLAZE_POWDER, "✦ Đài Công Pháp & Chiêu Thức", ChatFormatting.GOLD,
                List.of(lore("Mở THẲNG giao diện 5 Ô Chiêu Thức & Kho Skill!", ChatFormatting.AQUA)),
                () -> openAltarDirectly(player, "trigger eg_skills set 1", "eg_skill_altar"));

        putBtn(inv, actions, 38, Items.REDSTONE, "🩸 Huyết Mạch Tiên Thiên", ChatFormatting.RED,
                List.of(lore("Mở trang Huyết Mạch ngay trên Cuộn Tranh!", ChatFormatting.YELLOW)),
                () -> switchInPlace(player, inv, actions, "bloodline"));

        // Center Column (13, 22, 31, 40)
        putBtn(inv, actions, 13, Items.ELYTRA, "🪽 Cánh 3D & 👁 Pháp Nhãn", ChatFormatting.AQUA,
                List.of(
                        lore("Mở ngay trên Cuộn Tranh (không đóng Hub!)", ChatFormatting.YELLOW),
                        lore("Chọn 5 Hệ Cánh 3D · Bật/Tắt Pháp Nhãn & Thần Thức", ChatFormatting.LIGHT_PURPLE)
                ),
                () -> switchInPlace(player, inv, actions, "wings_eye"));

        putBtn(inv, actions, 22, Items.ENDER_EYE, "🧘 Ngồi Thiền / Thu Công Nhanh", ChatFormatting.GREEN,
                List.of(lore("Bắt đầu hoặc Thu Công tọa thiền ngay", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_cultivate set 1"));

        putBtn(inv, actions, 31, Items.DIAMOND_SWORD, "⚔ Bật/Tắt Chế Độ Chiến Đấu", ChatFormatting.YELLOW,
                List.of(lore("Chuyển đổi Thanh Skill (5–9) & Combo Chuột L/R", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "nbkbridge skill toggle", "hub"));

        putBtn(inv, actions, 40, Items.BUNDLE, "🎒 Nhẫn Trữ Vật Không Gian", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Mở trang Kho Trữ Vật (vào thẳng Túi / Nhẫn / ×3!)", ChatFormatting.AQUA)),
                () -> switchInPlace(player, inv, actions, "storage"));

        // Right Column (15, 24, 33, 42)
        putBtn(inv, actions, 15, Items.LEAD, "🦊 Linh Thú 3D & Biến Thân", ChatFormatting.AQUA,
                List.of(
                        lore("Mở Hub Linh Thú (cũng mở nhanh bằng Shift + 3 Chuột Trái!)", ChatFormatting.YELLOW),
                        lore("Bám Bay Fairy Tail · True Form Kero/Puck · Thân Thiết", ChatFormatting.GRAY)
                ),
                () -> switchInPlace(player, inv, actions, "pet"));

        putBtn(inv, actions, 24, Items.EMERALD, "⚖ Chợ Vạn Bảo Các", ChatFormatting.GREEN,
                List.of(lore("Mở THẲNG Chợ Liên Giới & Sàn P2P!", ChatFormatting.AQUA)),
                () -> openAltarDirectly(player, "trigger eg_exchange set 1", "eg_exch_box"));

        putBtn(inv, actions, 33, Items.GOLD_INGOT, "🏛 Đấu Giá Trường", ChatFormatting.YELLOW,
                List.of(lore("Mở THẲNG Đấu Giá Trường & Túi Mù!", ChatFormatting.AQUA)),
                () -> openAltarDirectly(player, "trigger eg_exchange set 4", "eg_exch_box"));

        putBtn(inv, actions, 42, Items.IRON_CHESTPLATE, "🛡 Trang Bị & Khí Hải", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Mở THẲNG bảng 5 Ô Trang Bị Khí Hải 3D!", ChatFormatting.AQUA)),
                () -> openAltarDirectly(player, "trigger eg_equip set 1", "eg_equip_altar"));

        // Lower Scroll Row 7 (slots 64..70 — safely inside parchment, NEVER overlapping bottom border!)
        putBtn(inv, actions, 64, Items.WRITABLE_BOOK, "🏛 Tông Môn & Bang Hội", ChatFormatting.GOLD,
                List.of(lore("Mở giao diện Tông Môn / Bang Hội", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_sect set 10"));

        putBtn(inv, actions, 65, Items.CLOCK, "✉ Truyền Tin Thần Thức", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Gửi tin nhắn riêng tới đạo hữu", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_msg set 1"));

        putBtn(inv, actions, 66, Items.COMPASS, "⚙ Cài Đặt Thân Pháp & Sách", ChatFormatting.AQUA,
                List.of(lore("Mở ngay trên Cuộn Tranh (không đóng Hub!)", ChatFormatting.YELLOW)),
                () -> switchInPlace(player, inv, actions, "settings"));

        if (isAdminPlayer(player)) {
            putBtn(inv, actions, 67, Items.TOTEM_OF_UNDYING, "🛠 Bảng Test & Bảo Khố (Admin)", ChatFormatting.GOLD,
                    List.of(lore("Mở Bảng Test Admin ngay trên Cuộn Tranh", ChatFormatting.YELLOW)),
                    () -> switchInPlace(player, inv, actions, "admin"));
        } else {
            putBtn(inv, actions, 67, Items.FEATHER, "⚡ Đổi Phím Lướt Nhanh", ChatFormatting.AQUA,
                    List.of(lore("Xoay: Tap Shift / Ctrl Hold / Toggle", ChatFormatting.GRAY)),
                    () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_stam set 2", "hub"));
        }

        putBtn(inv, actions, 68, Items.BOOK, "📘 Nhận Sách Tân Thủ", ChatFormatting.GREEN,
                List.of(lore("Nhận lại Cẩm Nang Tu Tiên mới nhất", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_menu set 6", "hub"));

        putBtn(inv, actions, 69, Items.BARRIER, "🧹 Dọn Hiệu Ứng VFX", ChatFormatting.RED,
                List.of(lore("Xóa toàn bộ hạt/display rác tối ưu FPS", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_clearvfx set 1", "hub"));

        putBtn(inv, actions, 70, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện & trả lại túi đồ", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 2: TU LUYEN, DOT PHA & AP CHE (IN-PLACE!)
    // =========================================================================
    private void populateCultivationScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();
        int step = VersionCompat.getScore(server, name, "eg.step_1", 1);
        int realm = VersionCompat.getScore(server, name, "eg.realm_1", 1);
        int exp = VersionCompat.getScore(server, name, "eg.exp_1", 0);
        int expMax = VersionCompat.getScore(server, name, "eg.exp_max_1", 100);
        int supOn = VersionCompat.getScore(server, name, "eg.suppress_realm", 0);
        int supExp = VersionCompat.getScore(server, name, "eg.sup_exp", 0);
        int fs = VersionCompat.getScore(server, name, "eg.foundation_stability", 100);

        putBtn(inv, actions, 4, Items.NETHER_STAR, "☯ CẢNH GIỚI & ĐẠO CƠ", ChatFormatting.GOLD,
                List.of(
                        lore("Cảnh Giới: Bước " + step + " · Cấp " + realm, ChatFormatting.AQUA),
                        lore("Tu Vi: " + exp + " / " + expMax + " │ Tu Vi Dư: +" + supExp, ChatFormatting.GREEN),
                        lore("Đạo Cơ: " + fs + "% │ Áp Chế: " + (supOn == 1 ? "ĐANG BẬT" : "TẮT"), ChatFormatting.YELLOW)
                ), null);

        putBtn(inv, actions, 20, Items.ENDER_EYE, "🧘 Ngồi Thiền / Thu Công", ChatFormatting.GREEN,
                List.of(lore("Bắt đầu tọa thiền hấp thu linh khí", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_cultivate set 1"));

        putBtn(inv, actions, 22, Items.EXPERIENCE_BOTTLE, "⚡ Đột Phá Cảnh Giới", ChatFormatting.GOLD,
                List.of(
                        lore("Đột phá bình cảnh khi Tu Vi đạt 100%", ChatFormatting.GRAY),
                        lore("Đại Bình Cảnh sẽ mở 7 Con Đường Đột Phá", ChatFormatting.YELLOW)
                ),
                () -> closeAndRun(player, "trigger eg_break set 1"));

        putBtn(inv, actions, 24, Items.HEART_OF_THE_SEA, supOn == 1 ? "☯ Áp Chế Đạo Cơ: ĐANG BẬT" : "☯ Áp Chế Đạo Cơ: ĐANG TẮT",
                supOn == 1 ? ChatFormatting.AQUA : ChatFormatting.GRAY,
                List.of(
                        lore("Khóa đột phá để rèn Đạo Cơ 100% & tích Tu Vi Dư vô hạn!", ChatFormatting.YELLOW),
                        lore("Bấm để Bật / Tắt trực tiếp tại chỗ", ChatFormatting.GREEN)
                ),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_suppress set 1", "cultivation"));

        putBtn(inv, actions, 31, Items.EMERALD, "✦ Đột Phá Nhanh (Tiểu Cảnh Giới)", ChatFormatting.GREEN,
                List.of(
                        lore("Khi tích Tu Vi Dư đủ lên Tiểu Cảnh Giới tiếp theo:", ChatFormatting.AQUA),
                        lore("Bỏ qua bước đột phá nhỏ & tiến giai tức thì!", ChatFormatting.YELLOW),
                        lore("Tu Vi Dư hiện tại: +" + supExp, ChatFormatting.WHITE)
                ),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_break set 2", "cultivation"));

        putBtn(inv, actions, 72, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính (không đóng Hub)", ChatFormatting.GRAY)),
                () -> switchInPlace(player, inv, actions, "hub"));
        putBtn(inv, actions, 80, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 3: HO SO & CONG DIEM NGU DUY (LIVE REFRESH · ZERO BORDER OVERLAP)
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
        int supExp = VersionCompat.getScore(server, name, "eg.sup_exp", 0);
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

        putBtn(inv, actions, 11, Items.NETHER_STAR, "✦ HỒ SƠ TU SĨ: " + name, ChatFormatting.GOLD,
                List.of(
                        lore("Cảnh Giới: Bước " + step + " · Cấp " + realm, ChatFormatting.AQUA),
                        lore("Tu Vi: " + exp + " / " + expMax + " (Dư: +" + supExp + ")", ChatFormatting.GREEN),
                        lore("⚔ CHIẾN LỰC TỔNG: " + cp, ChatFormatting.YELLOW),
                        lore("💎 Điểm Tiềm Năng Dư: " + pts + " điểm", pts > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                ), null);

        putBtn(inv, actions, 29, Items.WATER_BUCKET, "♻ Tẩy Điểm Ngũ Duy (" + pts + " dư)", ChatFormatting.RED,
                List.of(
                        lore("Hoàn lại 100% Điểm Tiềm Năng để đổi build", ChatFormatting.YELLOW),
                        lore("(Lần đầu Miễn Phí · Lần 2+ tốn 200 Linh Thạch)", ChatFormatting.GRAY)
                ),
                () -> closeAndRun(player, "trigger eg_stats set 90"));

        putBtn(inv, actions, 14, Items.APPLE, "♥ Sinh Tồn & Khí Huyết", ChatFormatting.RED,
                List.of(
                        lore("Máu: " + hp + " / " + maxHp + " (Sinh lực hiện tại/tối đa)", ChatFormatting.WHITE),
                        lore("Linh Lực: " + qi + " / " + qiMax + " (+" + qiRegen + "/s · Dùng thi triển chiêu thức)", ChatFormatting.AQUA),
                        lore("Thể Lực: " + stam + " / " + stamMax + " (Chạy nhanh, Lướt, Khinh Công)", ChatFormatting.YELLOW),
                        lore("Nhục Thân: " + body + " (Sức bền thân xác & độ chịu đòn)", ChatFormatting.GOLD)
                ), null);

        putBtn(inv, actions, 16, Items.IRON_SWORD, "⚔ Công Kích & Xuyên Phá", ChatFormatting.GOLD,
                List.of(
                        lore("Công Kích: " + extAtk + " (ST đánh thường & chiêu vật lý)", ChatFormatting.RED),
                        lore("Phá Phòng: " + armorPen + "% (Bỏ qua phòng thủ vật lý địch)", ChatFormatting.YELLOW),
                        lore("Công Nguyên Tố: " + elemAtk + " (ST linh lực & ngũ hành)", ChatFormatting.AQUA),
                        lore("Phá Thuẫn: " + shieldPen + "% (Xuyên khiên & hộ thể địch)", ChatFormatting.LIGHT_PURPLE)
                ), null);

        putBtn(inv, actions, 32, Items.IRON_CHESTPLATE, "🛡 Chí Mạng & Phòng Thủ", ChatFormatting.GREEN,
                List.of(
                        lore("Chí Mạng: " + critRate + "% (Tỉ lệ nổ đòn chí mạng)", ChatFormatting.YELLOW),
                        lore("ST Chí Mạng: " + critDmg + "% (Bội số ST khi nổ chí mạng)", ChatFormatting.GOLD),
                        lore("Đỡ Đòn: " + parry + "% (Tỉ lệ chặn đòn giảm ST nhận)", ChatFormatting.GREEN),
                        lore("Kháng Chí Mạng: " + critRes + "% (Giảm tỉ lệ bị địch chí mạng)", ChatFormatting.AQUA),
                        lore("Kháng Nguyên Tố: " + elemRes + "% (Giảm ST nguyên tố nhận vào)", ChatFormatting.BLUE),
                        lore("Thần Thức: " + soul + " (Uy lực Pháp Nhãn & khống chế)", ChatFormatting.LIGHT_PURPLE)
                ), null);

        putBtn(inv, actions, 34, Items.REDSTONE, "🩸 Huyết Mạch Tiên Thiên", ChatFormatting.DARK_RED,
                List.of(
                        lore("Huyết Mạch Ô 1: Bậc " + blTier, ChatFormatting.GOLD),
                        lore("Độ Thuần Khiết: " + blPure + "%", ChatFormatting.YELLOW),
                        lore("▶ Bấm để mở Chi Tiết Huyết Mạch", ChatFormatting.GRAY)
                ),
                () -> openHubCanvasPage(player, "bloodline"));

        addNguDuyColumn(player, inv, actions, 56, Items.NETHERITE_SWORD, "⚔ Lực Lượng", sStr, ChatFormatting.RED,
                "+0.8 Công Kích · +1.2% Phá Phòng · +1.5% ST Chí Mạng", 11, 21);
        addNguDuyColumn(player, inv, actions, 57, Items.HEART_OF_THE_SEA, "⚡ Khí Hải", sQi, ChatFormatting.AQUA,
                "+3 Công Nguyên Tố · +20 Linh Lực · +1.5 Hồi/s · +1.2% Phá Thuẫn", 12, 22);
        addNguDuyColumn(player, inv, actions, 58, Items.FEATHER, "🍃 Thân Pháp", sAgi, ChatFormatting.GREEN,
                "+1.5 Tốc Đánh · +1% Chí Mạng · +1% Né · -CD Chiêu", 13, 23);
        addNguDuyColumn(player, inv, actions, 59, Items.GOLDEN_CHESTPLATE, "🛡 Căn Cốt", sVit, ChatFormatting.GOLD,
                "+5 Máu · +0.5% Kháng Chí Mạng · +1% Kháng Nguyên Tố", 14, 24);
        addNguDuyColumn(player, inv, actions, 60, Items.SLIME_BALL, "💪 Nại Lực", sEnd, ChatFormatting.YELLOW,
                "+10 Thể Lực · +0.5 Hồi/s · +1% Kháng Chí Mạng · Phản Chấn", 15, 25);

        // Row 8 corners (slots 72 & 80 — safely above bottom scroll border!)
        putBtn(inv, actions, 72, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính", ChatFormatting.GRAY)),
                () -> openHubCanvasPage(player, "hub"));

        putBtn(inv, actions, 80, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện & trả lại túi đồ", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 4: CANH 3D & PHAP NHAN (LIVE IN-PLACE TOGGLES!)
    // =========================================================================
    private void populateWingsEyeScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();
        int wingsOn = VersionCompat.getScore(server, name, "eg.wings_on", 0);
        int eyeOn = VersionCompat.getScore(server, name, "eg.eye_active", 0);
        int eyeAtk = VersionCompat.getScore(server, name, "eg.eye_atk", 0);
        int eyeGlow = VersionCompat.getScore(server, name, "eg.eye_glow", 1);

        putBtn(inv, actions, 13, Items.ELYTRA, wingsOn == 1 ? "🪽 Cánh 3D: ĐANG BẬT (Bấm Tắt)" : "🪽 Cánh 3D: ĐANG TẮT (Bấm Bật)",
                wingsOn == 1 ? ChatFormatting.GREEN : ChatFormatting.YELLOW,
                List.of(
                        lore("Cường hóa Khinh Công (+25% lực, -25% tiêu hao)", ChatFormatting.AQUA),
                        lore("Bấm bật/tắt ngay tại chỗ (Ấn F5 ngắm sau lưng!)", ChatFormatting.GRAY)
                ),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_wings set 1", "wings_eye"));

        putBtn(inv, actions, 20, Items.FEATHER, "❄ Hệ 1: Băng Tuyết Tinh Hạc Dực", ChatFormatting.AQUA,
                List.of(lore("Chuyển sang Cánh Hạc Băng Tuyết & Bật ngay", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_wings set 11", "wings_eye"));
        putBtn(inv, actions, 21, Items.AMETHYST_SHARD, "⚡ Hệ 2: Cực Cảnh Lôi Hoàn Dực", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Chuyển sang Cánh Lôi Hoàn & Bật ngay", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_wings set 12", "wings_eye"));
        putBtn(inv, actions, 22, Items.BLAZE_POWDER, "🔥 Hệ 3: Lục Dực Phượng Hoàng", ChatFormatting.RED,
                List.of(lore("Chuyển sang Cánh Phượng Hoàng & Bật ngay", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_wings set 13", "wings_eye"));
        putBtn(inv, actions, 23, Items.ENDER_EYE, "🌑 Hệ 4: Tiên Di U Minh Cốt Dực", ChatFormatting.DARK_PURPLE,
                List.of(lore("Chuyển sang U Minh Cốt Dực & Bật ngay", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_wings set 14", "wings_eye"));
        putBtn(inv, actions, 24, Items.NETHER_STAR, "👑 Hệ 5: Đạp Thiên Bát Dực Hoàng Kim", ChatFormatting.GOLD,
                List.of(lore("Chuyển sang Bát Dực Hoàng Kim & Bật ngay", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_wings set 15", "wings_eye"));

        putBtn(inv, actions, 65, Items.ENDER_EYE, eyeOn == 1 ? "👁 Pháp Nhãn: ĐANG BẬT" : "👁 Pháp Nhãn: ĐANG TẮT",
                eyeOn == 1 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY,
                List.of(lore("Bật/Tắt Pháp Nhãn soi cảnh giới & nhìn đêm", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_eye set 1", "wings_eye"));

        putBtn(inv, actions, 67, Items.DIAMOND_SWORD, eyeAtk == 1 ? "⚔ Thần Thức Công Kích: BẬT" : "⚔ Thần Thức Công Kích: TẮT",
                eyeAtk == 1 ? ChatFormatting.RED : ChatFormatting.YELLOW,
                List.of(lore("Ngắm địch để công kích Thần Thức (-25 Linh Lực · Cấp 3+)", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_eye set 2", "wings_eye"));

        putBtn(inv, actions, 69, Items.DIAMOND, eyeGlow == 1 ? "✨ Viền Sáng Mục Tiêu: BẬT" : "✨ Viền Sáng Mục Tiêu: TẮT",
                eyeGlow == 1 ? ChatFormatting.AQUA : ChatFormatting.GRAY,
                List.of(lore("Bật/Tắt viền phát sáng quanh địch bị Pháp Nhãn soi", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_eye set 3", "wings_eye"));

        putBtn(inv, actions, 72, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính (không đóng Hub)", ChatFormatting.GRAY)),
                () -> switchInPlace(player, inv, actions, "hub"));
        putBtn(inv, actions, 80, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 5: CAI DAT THAN PHAP & CAM NANG (LIVE IN-PLACE!)
    // =========================================================================
    private void populateSettingsScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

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
                        lore("Bấm đổi ngay tại chỗ giữa 3 kiểu phím Lướt", ChatFormatting.GRAY),
                        lore("Khinh Công: Space · Thăng Không: Nhìn trời + Space", ChatFormatting.YELLOW)
                ),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_stam set 2", "settings"));

        putBtn(inv, actions, 22, Items.HEART_OF_THE_SEA, "💠 Kiểu Thanh Thể Lực: " + (stamStyle == 1 ? "Vòng Tròn" : "Lục Giác"), ChatFormatting.GREEN,
                List.of(lore("Đổi biểu tượng Thể Lực góc 1/4 trên phải", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_stam set 1", "settings"));

        putBtn(inv, actions, 24, Items.IRON_CHESTPLATE, allyAssist == 1 ? "⚔ Hộ Đạo Đánh Theo Chủ: BẬT" : "🛡 Hộ Đạo Đánh Theo Chủ: TẮT",
                allyAssist == 1 ? ChatFormatting.GREEN : ChatFormatting.YELLOW,
                List.of(lore("Chuyển chế độ hỗ trợ tấn công của Linh Thú / Hộ Vệ", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_menu set 7", "settings"));

        putBtn(inv, actions, 66, Items.BOOK, "📘 Nhận Sách Tân Thủ", ChatFormatting.GREEN,
                List.of(lore("Nhận lại Cẩm Nang Tu Tiên mới nhất", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_menu set 6", "settings"));

        putBtn(inv, actions, 68, Items.WRITABLE_BOOK, "📚 Nhận Sách Nghề", ChatFormatting.AQUA,
                List.of(lore("Nhận lại Cẩm Nang Luyện Đan / Luyện Khí / Phù Đạo", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_job set 70", "settings"));

        putBtn(inv, actions, 72, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính (không đóng Hub)", ChatFormatting.GRAY)),
                () -> switchInPlace(player, inv, actions, "hub"));
        putBtn(inv, actions, 80, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 6: BANG TEST ADMIN (IN-PLACE!)
    // =========================================================================
    private void populateAdminScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

        if (!isAdminPlayer(player)) {
            VersionCompat.sendChat(player, Component.literal("🔒 [Admin] Chỉ Creative hoặc tag nbk_admin mới mở được Bảng Test!")
                    .withStyle(ChatFormatting.RED));
            populateHubScroll(player, inv, actions);
            return;
        }

        putBtn(inv, actions, 11, Items.SHULKER_SHELL, "📦 Bảo Khố Sáng Tạo 3D", ChatFormatting.GOLD,
                List.of(lore("Mở THẲNG Bảo Khố 5 Trang chứa toàn bộ Pháp Bảo & Đan Dược", ChatFormatting.AQUA)),
                () -> openAltarDirectly(player, "trigger eg_kit set 1", "eg_kit_vault"));
        putBtn(inv, actions, 12, Items.BUNDLE, "🎁 Nhận 5 Rương Kit Tiên Nghịch", ChatFormatting.AQUA,
                List.of(lore("Trao 5 Shulker Box đầy đủ trang bị test", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "function tien_nghich:give_kit", "admin"));
        putBtn(inv, actions, 13, Items.EXPERIENCE_BOTTLE, "⚡ +1000 Tu Vi & +500 Linh Lực", ChatFormatting.YELLOW,
                List.of(lore("Bơm nhanh Tu Vi & Linh Lực tối đa", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_test set 5", "admin"));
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
        putBtn(inv, actions, 31, Items.TOTEM_OF_UNDYING, "🤖 Thử Hệ Thống Bí Ẩn", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Mở khóa Ký Chủ & Không Gian Hệ Thống", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 4"));
        putBtn(inv, actions, 32, Items.COMPASS, "🗿 Dựng Bia Thiên Cơ Bảng", ChatFormatting.AQUA,
                List.of(lore("Dựng Bia Thiên Cơ Bảng 3D giám sát đột phá 50m", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 6"));
        putBtn(inv, actions, 33, Items.LEAD, "🦟⚡ Gọi Linh Thú Dạng 2", ChatFormatting.GOLD,
                List.of(lore("Tử Kim Văn Vương & Lôi Hoàng Thiềm", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_test set 7"));

        putBtn(inv, actions, 47, Items.EMERALD, "⏱ RealTime: TEST MODE BẬT", ChatFormatting.GREEN,
                List.of(lore("Khóa=15s · Tua về thực=10s · Xác nhận giường=1s", ChatFormatting.YELLOW)),
                () -> runAndRefreshInPlace(player, inv, actions, "rt test on", "admin"));
        putBtn(inv, actions, 48, Items.BARRIER, "⏱ RealTime: TEST MODE TẮT", ChatFormatting.GRAY,
                List.of(lore("Trả về cấu hình gốc 60 phút / 120s", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "rt test off", "admin"));
        putBtn(inv, actions, 49, Items.GOLD_NUGGET, "🔓 Mở Khóa Ngủ 60p", ChatFormatting.AQUA,
                List.of(lore("Gỡ OVERRIDE_HOLD tức thì để test ngủ tiếp", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "rt test unlock", "admin"));
        putBtn(inv, actions, 50, Items.CLOCK, "☀ Test Ban Ngày (6000)", ChatFormatting.YELLOW,
                List.of(lore("Đặt trời trưa & gỡ khóa để test ngủ ngày", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "rt test day", "admin"));
        putBtn(inv, actions, 51, Items.ENDER_EYE, "🌙 Test Ban Đêm (14000)", ChatFormatting.BLUE,
                List.of(lore("Đặt trời đêm & gỡ khóa để test ngủ đêm", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "rt test night", "admin"));

        putBtn(inv, actions, 66, Items.REDSTONE_TORCH, "🔇 Bật/Tắt Dòng Trigger Chat", ChatFormatting.YELLOW,
                List.of(lore("Ẩn/Hiện dòng Triggered [...] trong khung chat", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_test set 8", "admin"));
        putBtn(inv, actions, 68, Items.BOOK, "🔎 Chạy Debug Status", ChatFormatting.GRAY,
                List.of(lore("Kiểm tra trạng thái hệ thống & đếm entity", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_test set 9", "admin"));

        putBtn(inv, actions, 72, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính (không đóng Hub)", ChatFormatting.GRAY)),
                () -> switchInPlace(player, inv, actions, "hub"));
        putBtn(inv, actions, 80, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);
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

    // =========================================================================
    // PAGE 7: HUB LINH THU 3D (ALSO OPENED BY SHIFT + 3 LEFT-CLICKS!)
    // =========================================================================
    private void populatePetScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();
        int carry = VersionCompat.getScore(server, name, "eg.pet_carry", 0);
        int energy = VersionCompat.getScore(server, name, "eg.pet_energy", 100);
        int affLv = VersionCompat.getScore(server, name, "eg.pet_aff_lv", 1);

        putBtn(inv, actions, 4, Items.NETHER_STAR, "🐾 TRUNG TÂM LINH THÚ 3D", ChatFormatting.GOLD,
                List.of(
                        lore("Mở nhanh bất cứ lúc nào: Shift + 3 Chuột Trái liên tục!", ChatFormatting.AQUA),
                        lore("Thân Thiết Lv" + affLv + " │ Năng Lượng Ma Thuật: " + energy + "/100", ChatFormatting.YELLOW),
                        lore("Trạng thái Bám Bay: " + (carry == 1 ? "ĐANG BAY" : "NGHỈ"), carry == 1 ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                ), null);

        putBtn(inv, actions, 20, Items.LEAD, "🦊 Gọi / Thu Linh Thú Đang Chọn", ChatFormatting.AQUA,
                List.of(lore("Triệu hồi hoặc thu hồi bạn đồng hành 3D", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_pet set 1", "pet"));

        putBtn(inv, actions, 22, Items.FEATHER, carry == 1 ? "🪽 Aera Bám Bay: ĐANG BẬT (Bấm Thả)" : "🪽 Aera Bám Bay (Fairy Tail)", ChatFormatting.AQUA,
                List.of(
                        lore("Happy / Carla / Panther Lily bám sát lưng nhấc bay", ChatFormatting.GRAY),
                        lore("Trên không Shift + Space: Thả nhanh (bắt gần đất, ≤2.5 tim ST)", ChatFormatting.YELLOW)
                ),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_pet set 29", "pet"));

        putBtn(inv, actions, 24, Items.SADDLE, "🦁 True Form (Keroberos / Puck)", ChatFormatting.GOLD,
                List.of(
                        lore("Biến thân / Thu hồi dạng True Form để cưỡi & bay", ChatFormatting.YELLOW),
                        lore("Yêu cầu Thân Thiết Lv5 (hoặc Admin test trực tiếp)", ChatFormatting.GRAY)
                ),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_pet set 28", "pet"));

        putBtn(inv, actions, 29, Items.BONE, "🔄 Chuyển Trạng Thái Đi / Ngồi / Bay", ChatFormatting.GREEN,
                List.of(lore("Đổi hành vi đi theo, ngồi nghỉ hoặc bay tự nhiên", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_pet set 2", "pet"));

        putBtn(inv, actions, 31, Items.GHAST_TEAR, "🎭 Chọn Dạng / Đổi Pet 3D", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Mở danh sách chọn 10 Pet 3D & Pet Vanilla", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_pet set 10"));

        putBtn(inv, actions, 33, Items.APPLE, "🍖 Cho Ăn / Tăng Thân Thiết", ChatFormatting.GOLD,
                List.of(lore("Tăng điểm Thân Thiết mở khóa True Form & quà tặng", ChatFormatting.GRAY)),
                () -> runAndRefreshInPlace(player, inv, actions, "trigger eg_pet set 30", "pet"));

        putBtn(inv, actions, 72, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính (không đóng Hub)", ChatFormatting.GRAY)),
                () -> switchInPlace(player, inv, actions, "hub"));
        putBtn(inv, actions, 80, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 8: KHO KHI HAI & TRU VAT (DIRECT OPEN!)
    // =========================================================================
    private void populateStorageScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

        putBtn(inv, actions, 4, Items.BUNDLE, "🌌 KHO KHÔNG GIAN & TRỮ VẬT", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Mở THẲNG từng kho đồ — không qua entity trung gian!", ChatFormatting.AQUA)), null);

        putBtn(inv, actions, 20, Items.BUNDLE, "🎒 Mở Kho Túi (Khí Hải Ô 1)", ChatFormatting.AQUA,
                List.of(lore("Mở trực tiếp Túi Trữ Vật gắn trên Khí Hải", ChatFormatting.GRAY)),
                () -> openAltarDirectly(player, "trigger eg_bag set 21", "eg_spatial_bag"));
        putBtn(inv, actions, 22, Items.AMETHYST_SHARD, "💍 Mở Kho Nhẫn (Khí Hải Ô 2)", ChatFormatting.LIGHT_PURPLE,
                List.of(lore("Mở trực tiếp Nhẫn Trữ Vật gắn trên Khí Hải", ChatFormatting.GRAY)),
                () -> openAltarDirectly(player, "trigger eg_bag set 22", "eg_spatial_bag"));
        putBtn(inv, actions, 24, Items.NETHER_STAR, "🌌 Mở Chí Bảo ×3 (Khí Hải Ô 3)", ChatFormatting.GOLD,
                List.of(lore("Mở trực tiếp Không Gian Thiên Nghịch Châu 75 Ô", ChatFormatting.GRAY)),
                () -> openAltarDirectly(player, "trigger eg_bag set 23", "eg_spatial_bag"));
        putBtn(inv, actions, 31, Items.IRON_CHESTPLATE, "🛡 Mở Đài Khí Hải (5 Pháp Bảo + 3 Kho)", ChatFormatting.GREEN,
                List.of(lore("Mở thẳng giao diện quản lý Trang Bị & Khí Hải", ChatFormatting.GRAY)),
                () -> openAltarDirectly(player, "trigger eg_equip set 1", "eg_equip_altar"));

        putBtn(inv, actions, 72, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính", ChatFormatting.GRAY)),
                () -> switchInPlace(player, inv, actions, "hub"));
        putBtn(inv, actions, 80, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    // =========================================================================
    // PAGE 9: HUYET MACH TIEN THIEN (IN-PLACE!)
    // =========================================================================
    private void populateBloodlineScroll(ServerPlayer player, SimpleContainer inv, Map<Integer, Runnable> actions) {
        inv.clearContent();
        actions.clear();

        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        String name = player.getScoreboardName();
        int blTier = VersionCompat.getScore(server, name, "eg.bl1_tier", 0);
        int blPure = VersionCompat.getScore(server, name, "eg.bl1_purity", 0);

        putBtn(inv, actions, 4, Items.REDSTONE, "🩸 HUYẾT MẠCH TIÊN THIÊN", ChatFormatting.RED,
                List.of(
                        lore("Huyết Mạch Ô 1: Bậc " + blTier, ChatFormatting.GOLD),
                        lore("Độ Thuần Khiết: " + blPure + "%", ChatFormatting.YELLOW)
                ), null);

        putBtn(inv, actions, 22, Items.BOOK, "📜 Xem Bảng Chi Tiết Huyết Mạch", ChatFormatting.AQUA,
                List.of(lore("Hiện đầy đủ kỹ năng, nhánh & nâng bậc Huyết Mạch", ChatFormatting.GRAY)),
                () -> closeAndRun(player, "trigger eg_bloodline set 1"));

        putBtn(inv, actions, 72, Items.ARROW, "◀ Về Trung Tâm Tu Tiên", ChatFormatting.YELLOW,
                List.of(lore("Quay lại Cuộn Tranh Chính", ChatFormatting.GRAY)),
                () -> switchInPlace(player, inv, actions, "hub"));
        putBtn(inv, actions, 80, Items.OAK_DOOR, "✖ Đóng Cuộn Tranh", ChatFormatting.GRAY,
                List.of(lore("Đóng giao diện", ChatFormatting.GRAY)),
                player::closeContainer);
    }

    private void closeAndRun(ServerPlayer player, String cmd) {
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        player.closeContainer();
        server.execute(() -> runDatapackCmd(player, cmd));
    }

    /**
     * Standing Rule: Hub buttons for Altars/Stations MUST open the GUI directly,
     * never leave the player staring at an entity they have to right-click again!
     */
    private void openAltarDirectly(ServerPlayer player, String triggerCmd, String cartTag) {
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        player.closeContainer();
        server.execute(() -> {
            runDatapackCmd(player, triggerCmd);
            server.execute(() -> {
                if (!(player.level() instanceof ServerLevel sl)) return;
                AABB box = player.getBoundingBox().inflate(7.0);
                List<Entity> carts = sl.getEntitiesOfClass(Entity.class, box,
                        e -> VersionCompat.hasTag(e, cartTag) && e instanceof MenuProvider);
                if (!carts.isEmpty()) {
                    Entity nearest = carts.get(0);
                    double bestDist = nearest.distanceToSqr(player);
                    for (int i = 1; i < carts.size(); i++) {
                        double d = carts.get(i).distanceToSqr(player);
                        if (d < bestDist) {
                            bestDist = d;
                            nearest = carts.get(i);
                        }
                    }
                    player.openMenu((MenuProvider) nearest);
                }
            });
        });
    }

    private void runDatapackCmd(ServerPlayer player, String cmd) {
        MinecraftServer server = ((ServerLevel) player.level()).getServer();
        VersionCompat.runAsPlayer(server, player, cmd);
    }

    private void playClick(ServerPlayer player, float pitch) {
        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.35f, pitch);
        }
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
        String iconPath = BuiltInRegistries.ITEM.getKey(item).getPath();
        if (COMPOSITE_FRAMED_ICONS.contains(iconPath)) {
            stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("er_gen", "hub_btn_" + iconPath));
        }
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
