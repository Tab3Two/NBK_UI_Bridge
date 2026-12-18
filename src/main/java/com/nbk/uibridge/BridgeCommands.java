package com.nbk.uibridge;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class BridgeCommands {
    private BridgeCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                NBKUiBridgeMod mod) {
        dispatcher.register(Commands.literal("nbkbridge")
                .then(Commands.literal("status")
                        .requires(VersionCompat::isAdmin)
                        .executes(ctx -> {
                            BridgeConfig cfg = mod.getConfig();
                            String summary = String.format(
                                    "━━━ NBK UI & Physics Bridge v1.3.0 ━━━\n"
                                            + "• Wave 3A Physics: %s │ Dual Combat: %s\n"
                                            + "• Wave 3B Abode Guard: %s (%d Động Phủ đang bảo vệ)\n"
                                            + "• Wave 3C Virtual GUI: %s (%s)\n"
                                            + "• Floodgate (Bedrock): %s\n"
                                            + "• Lệnh nhanh: /nbk │ /hub │ /stats",
                                    cfg.enableMovementPhysics ? "ON" : "OFF",
                                    cfg.enableDualCombat ? "ON" : "OFF",
                                    cfg.enableAbodeGuard ? "ON" : "OFF",
                                    mod.getAbodeGuard().getActiveZoneCount(),
                                    cfg.enableVirtualGui ? "ON" : "OFF",
                                    mod.getGuiBridge().getActiveBackendName(),
                                    VersionCompat.isFloodgateAvailable() ? "Detected" : "Not installed (heuristic fallback)"
                            );
                            ctx.getSource().sendSuccess(() -> Component.literal(summary).withStyle(ChatFormatting.AQUA), false);
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("reload")
                        .requires(VersionCompat::isAdmin)
                        .executes(ctx -> {
                            mod.reloadConfig();
                            ctx.getSource().sendSuccess(() -> Component.literal("[NBK UI Bridge] Đã nạp lại config/nbk_ui_bridge.json!")
                                    .withStyle(ChatFormatting.GREEN), true);
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("gui")
                        .then(Commands.literal("open")
                                .then(Commands.argument("menu", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                                            String menu = StringArgumentType.getString(ctx, "menu");
                                            mod.getGuiBridge().openMenu(sp, menu);
                                            return Command.SINGLE_SUCCESS;
                                        }))))
                .then(Commands.literal("skill")
                        .then(Commands.literal("next").executes(ctx -> {
                            mod.getCombatEngine().cycleSkillSlot(ctx.getSource().getPlayerOrException(), 1);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("prev").executes(ctx -> {
                            mod.getCombatEngine().cycleSkillSlot(ctx.getSource().getPlayerOrException(), -1);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("cast").executes(ctx -> {
                            mod.getCombatEngine().castActiveSkill(ctx.getSource().getPlayerOrException());
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("toggle").executes(ctx -> {
                            mod.getCombatEngine().toggleCombatMode(ctx.getSource().getPlayerOrException());
                            return Command.SINGLE_SUCCESS;
                        })))
        );

        // Short player-friendly aliases: /nbk, /hub, /stats
        dispatcher.register(Commands.literal("nbk")
                .executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "hub");
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("hub").executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "hub");
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("stats").executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "stats");
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("skills").executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "skills");
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("bag").executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "bag");
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("shop").executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "shop");
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("auction").executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "auction");
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("combat").executes(ctx -> {
                    mod.getCombatEngine().toggleCombatMode(ctx.getSource().getPlayerOrException());
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("wings").executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "wings_eye");
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("settings").executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "settings");
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("admin").executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "admin");
                    return Command.SINGLE_SUCCESS;
                }))
        );

        dispatcher.register(Commands.literal("hub")
                .executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "hub");
                    return Command.SINGLE_SUCCESS;
                })
        );

        dispatcher.register(Commands.literal("stats")
                .executes(ctx -> {
                    mod.getGuiBridge().openMenu(ctx.getSource().getPlayerOrException(), "stats");
                    return Command.SINGLE_SUCCESS;
                })
        );
    }
}
