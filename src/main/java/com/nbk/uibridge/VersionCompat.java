package com.nbk.uibridge;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.UUID;
import java.util.function.Predicate;

public final class VersionCompat {
    public record PlayerKeys(boolean forward, boolean backward, boolean left, boolean right,
                             boolean jump, boolean shift, boolean sprint) {}

    private static Predicate<CommandSourceStack> adminCheckPredicate;
    private static Method legacySourceHasPermMethod;

    private static Method playerSendOverlayMethod;
    private static Method playerSendSystemMsgMethod;
    private static Method playerDisplayClientMsgMethod;
    private static Method playerGetLastInputMethod;

    private static Method entityGetTagsMethod;
    private static Field entityTagsField;

    private static boolean floodgateChecked = false;
    private static Object floodgateApiInstance = null;
    private static Method floodgateIsPlayerMethod = null;

    private static boolean polymerSguiChecked = false;
    private static boolean polymerSguiAvailable = false;

    private VersionCompat() {}

    public static void init(Logger logger) {
        initAdminPermissionCheck();

        playerSendOverlayMethod = findMethod(ServerPlayer.class, "sendOverlayMessage", Component.class);
        playerSendSystemMsgMethod = findMethod(ServerPlayer.class, "sendSystemMessage", Component.class);
        playerDisplayClientMsgMethod = findMethod(ServerPlayer.class, "displayClientMessage", Component.class, boolean.class);
        playerGetLastInputMethod = findNoArgMethod(ServerPlayer.class, "getLastClientInput", "getPlayerInput");

        entityGetTagsMethod = findNoArgMethod(Entity.class, "getTags", "getCommandTags");
        try {
            entityTagsField = Entity.class.getDeclaredField("tags");
            entityTagsField.setAccessible(true);
        } catch (NoSuchFieldException ignored) {
            entityTagsField = null;
        }

        detectFloodgate();
        detectPolymerSgui();

        logger.info("[NBK UI Bridge] Compat diagnostics: clientInput={}, floodgate={}, polymerSgui={}",
                playerGetLastInputMethod != null,
                floodgateApiInstance != null,
                polymerSguiAvailable);
    }

    @SuppressWarnings("unchecked")
    private static void initAdminPermissionCheck() {
        adminCheckPredicate = null;
        legacySourceHasPermMethod = null;
        try {
            Field gmField = Commands.class.getField("LEVEL_GAMEMASTERS");
            Object gmCheck = gmField.get(null);
            for (Method m : Commands.class.getMethods()) {
                if (m.getName().equals("hasPermission") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInstance(gmCheck)) {
                    Object pred = m.invoke(null, gmCheck);
                    if (pred instanceof Predicate<?> p) {
                        adminCheckPredicate = (Predicate<CommandSourceStack>) p;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (adminCheckPredicate == null) {
            legacySourceHasPermMethod = findMethod(CommandSourceStack.class, "hasPermission", int.class);
        }
    }

    public static boolean isAdmin(CommandSourceStack source) {
        if (source == null) return false;
        if (source.getEntity() == null) return true;
        if (adminCheckPredicate != null) {
            try {
                return adminCheckPredicate.test(source);
            } catch (Throwable ignored) {}
        }
        if (legacySourceHasPermMethod != null) {
            try {
                return Boolean.TRUE.equals(legacySourceHasPermMethod.invoke(source, 2));
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public static boolean isPolymerSguiAvailable() {
        if (!polymerSguiChecked) detectPolymerSgui();
        return polymerSguiAvailable;
    }

    private static void detectPolymerSgui() {
        polymerSguiChecked = true;
        try {
            Class.forName("eu.pb4.sgui.api.gui.SimpleGui");
            polymerSguiAvailable = true;
        } catch (Throwable ignored) {
            polymerSguiAvailable = false;
        }
    }

    public static boolean isFloodgateAvailable() {
        if (!floodgateChecked) detectFloodgate();
        return floodgateApiInstance != null && floodgateIsPlayerMethod != null;
    }

    private static void detectFloodgate() {
        floodgateChecked = true;
        try {
            Class<?> apiCls = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Method getInst = apiCls.getMethod("getInstance");
            floodgateApiInstance = getInst.invoke(null);
            floodgateIsPlayerMethod = apiCls.getMethod("isFloodgatePlayer", UUID.class);
        } catch (Throwable ignored) {
            floodgateApiInstance = null;
            floodgateIsPlayerMethod = null;
        }
    }

    public static boolean isBedrockPlayer(ServerPlayer player) {
        if (player == null) return false;
        if (!floodgateChecked) detectFloodgate();
        if (floodgateApiInstance != null && floodgateIsPlayerMethod != null) {
            try {
                return Boolean.TRUE.equals(floodgateIsPlayerMethod.invoke(floodgateApiInstance, player.getUUID()));
            } catch (Throwable ignored) {}
        }
        // Fallback heuristic: Geyser prefix "."
        return player.getScoreboardName().startsWith(".");
    }

    public static String stripPua(String input) {
        if (input == null) return "";
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c < '\uE000' || c > '\uF8FF') {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    public static PlayerKeys readClientKeys(ServerPlayer player) {
        if (playerGetLastInputMethod != null) {
            try {
                Object in = playerGetLastInputMethod.invoke(player);
                if (in != null) {
                    Class<?> cls = in.getClass();
                    boolean f = invokeBool(cls, in, "forward");
                    boolean b = invokeBool(cls, in, "backward");
                    boolean l = invokeBool(cls, in, "left");
                    boolean r = invokeBool(cls, in, "right");
                    boolean j = invokeBool(cls, in, "jump");
                    boolean sh = invokeBool(cls, in, "shift") || player.isShiftKeyDown();
                    boolean sp = invokeBool(cls, in, "sprint") || player.isSprinting();
                    return new PlayerKeys(f, b, l, r, j, sh, sp);
                }
            } catch (Throwable ignored) {}
        }
        return new PlayerKeys(false, false, false, false, false, player.isShiftKeyDown(), player.isSprinting());
    }

    private static boolean invokeBool(Class<?> cls, Object obj, String method) {
        try {
            Method m = cls.getMethod(method);
            return Boolean.TRUE.equals(m.invoke(obj));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int getScore(MinecraftServer server, String holderName, String objectiveName, int fallback) {
        try {
            ServerScoreboard sb = server.getScoreboard();
            Objective obj = sb.getObjective(objectiveName);
            if (obj == null) return fallback;
            ReadOnlyScoreInfo info = sb.getPlayerScoreInfo(ScoreHolder.forNameOnly(holderName), obj);
            return info != null ? info.value() : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public static void setScore(MinecraftServer server, String holderName, String objectiveName, int value) {
        try {
            ServerScoreboard sb = server.getScoreboard();
            Objective obj = sb.getObjective(objectiveName);
            if (obj == null) {
                obj = sb.addObjective(
                        objectiveName,
                        ObjectiveCriteria.DUMMY,
                        Component.literal(objectiveName),
                        ObjectiveCriteria.RenderType.INTEGER,
                        true,
                        (NumberFormat) null
                );
            }
            if (obj != null) {
                sb.getOrCreatePlayerScore(ScoreHolder.forNameOnly(holderName), obj).set(value);
            }
        } catch (Throwable ignored) {}
    }

    public static void runAsPlayer(MinecraftServer server, ServerPlayer player, String command) {
        try {
            String full = "execute as " + player.getScoreboardName() + " at @s run " + command;
            server.getCommands().performPrefixedCommand(
                    server.createCommandSourceStack().withSuppressedOutput(),
                    full
            );
        } catch (Throwable ignored) {}
    }

    public static boolean hasTag(Entity entity, String tag) {
        if (entity == null || tag == null || tag.isBlank()) return false;
        try {
            if (entityGetTagsMethod != null) {
                Object raw = entityGetTagsMethod.invoke(entity);
                if (raw instanceof Collection<?> col) return col.contains(tag);
            }
            if (entityTagsField != null) {
                Object raw = entityTagsField.get(entity);
                if (raw instanceof Collection<?> col) return col.contains(tag);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static Style applyFont(Style style, String namespace, String path) {
        if (style == null) return Style.EMPTY;
        try {
            Identifier id = Identifier.fromNamespaceAndPath(namespace, path);
            // Try MC 1.21.9–26.2+ FontDescription.Resource(Identifier)
            try {
                Class<?> fdRes = Class.forName("net.minecraft.network.chat.FontDescription$Resource");
                Object desc = fdRes.getConstructor(Identifier.class).newInstance(id);
                Class<?> fdBase = Class.forName("net.minecraft.network.chat.FontDescription");
                Method m = Style.class.getMethod("withFont", fdBase);
                Object res = m.invoke(style, desc);
                if (res instanceof Style s) return s;
            } catch (Throwable ignored) {}
            // Fallback: direct withFont(Identifier)
            Method m2 = Style.class.getMethod("withFont", Identifier.class);
            Object res2 = m2.invoke(style, id);
            if (res2 instanceof Style s) return s;
        } catch (Throwable ignored) {}
        return style;
    }

    public static void sendActionBar(ServerPlayer player, Component msg) {
        if (player == null || msg == null) return;
        try {
            if (playerSendOverlayMethod != null) {
                playerSendOverlayMethod.invoke(player, msg);
                return;
            }
            if (playerDisplayClientMsgMethod != null) {
                playerDisplayClientMsgMethod.invoke(player, msg, true);
                return;
            }
            player.sendOverlayMessage(msg);
        } catch (Throwable ignored) {}
    }

    public static void sendChat(ServerPlayer player, Component msg) {
        if (player == null || msg == null) return;
        try {
            if (playerSendSystemMsgMethod != null) {
                playerSendSystemMsgMethod.invoke(player, msg);
                return;
            }
            if (playerDisplayClientMsgMethod != null) {
                playerDisplayClientMsgMethod.invoke(player, msg, false);
            }
        } catch (Throwable ignored) {}
    }

    private static Method findNoArgMethod(Class<?> cls, String... names) {
        for (String name : names) {
            try {
                Method m = cls.getMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {}
        }
        return null;
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            Method m = cls.getMethod(name, params);
            m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }
}
