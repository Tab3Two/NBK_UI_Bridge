package com.nbk.uibridge;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class NBKUiBridgeMod implements ModInitializer {
    public static final String MOD_ID = "nbk_ui_bridge";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private BridgeConfig config;
    private MovementPhysicsEngine movementEngine;
    private FairyTailFlightEngine fairyTailFlightEngine;
    private DualCombatEngine combatEngine;
    private CircularAbodeGuard abodeGuard;
    private VirtualGuiBridge guiBridge;
    private int heartbeatTicks = 0;

    @Override
    public void onInitialize() {
        config = BridgeConfig.load(LOGGER);
        VersionCompat.init(LOGGER);

        combatEngine = new DualCombatEngine(config);
        abodeGuard = new CircularAbodeGuard(config);
        guiBridge = new VirtualGuiBridge(config);
        combatEngine.setGuiBridge(guiBridge);
        movementEngine = new MovementPhysicsEngine(config, combatEngine, guiBridge);
        fairyTailFlightEngine = new FairyTailFlightEngine(config);

        combatEngine.registerEvents();
        abodeGuard.registerEvents();

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            VersionCompat.setScore(server, "#active", "nbk_bridge", 1);
            abodeGuard.refreshAbodeZones(server);
            LOGGER.info("[NBK UI Bridge] Server started! GUI Backend={}, Abodes={}",
                    guiBridge.getActiveBackendName(), abodeGuard.getActiveZoneCount());
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            heartbeatTicks++;
            if (heartbeatTicks % 20 == 0) {
                VersionCompat.setScore(server, "#active", "nbk_bridge", 1);
            }
            movementEngine.onServerTick(server);
            fairyTailFlightEngine.onServerTick(server);
            combatEngine.onServerTick(server);
            abodeGuard.onServerTick(server);
            guiBridge.onServerTick(server);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            movementEngine.onPlayerDisconnect(handler.player.getUUID());
            fairyTailFlightEngine.onPlayerDisconnect(handler.player.getUUID());
            combatEngine.onPlayerDisconnect(handler.player.getUUID());
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                BridgeCommands.register(dispatcher, this)
        );

        LOGGER.info("[NBK UI Bridge] Initialized (Zero-Mixin Server-Side Bridge for MC 26.2+)!");
    }

    public BridgeConfig getConfig() {
        return config;
    }

    public void reloadConfig() {
        config = BridgeConfig.load(LOGGER);
    }

    public MovementPhysicsEngine getMovementEngine() {
        return movementEngine;
    }

    public DualCombatEngine getCombatEngine() {
        return combatEngine;
    }

    public CircularAbodeGuard getAbodeGuard() {
        return abodeGuard;
    }

    public VirtualGuiBridge getGuiBridge() {
        return guiBridge;
    }
}
