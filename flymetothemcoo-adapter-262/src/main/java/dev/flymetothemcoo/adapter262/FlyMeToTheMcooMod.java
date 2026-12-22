package dev.flymetothemcoo.adapter262;

import dev.flymetothemcoo.adapter262.compat.ImmersiveAircraftCompat;
import dev.flymetothemcoo.adapter262.definition.DefinitionManager;
import dev.flymetothemcoo.adapter262.net.VehicleProtocol;
import dev.flymetothemcoo.adapter262.server.PackSyncManager;
import dev.flymetothemcoo.adapter262.server.ProxyEntityController;
import dev.flymetothemcoo.adapter262.server.ServerConfig;
import dev.flymetothemcoo.adapter262.server.VehicleBenchmark;
import dev.flymetothemcoo.adapter262.server.VehicleRuntimeRegistry;
import dev.flymetothemcoo.adapter262.server.VehicleService;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.nio.file.Path;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entrypoint. Registers no registry entries; vehicles use vanilla proxy entities and
 * custom payloads only.
 */
public final class FlyMeToTheMcooMod implements ModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID);

    @Override
    public void onInitialize() {
        // FR-13: coexistence is supported but must be visible once at startup (never blocks boot).
        ImmersiveAircraftCompat.warnIfPresent();
        Path configDir = FabricLoader.getInstance().getConfigDir();
        DefinitionManager.ensurePacksDirectory(configDir, LOGGER);
        DefinitionManager.reload(configDir, LOGGER);
        ServerConfig.load();
        LOGGER.info("Fly Me to the Mcoo protocol {} initialized ({} vehicle definitions; no registry entries).",
                FlyMeToTheMcoo.PROTOCOL_VERSION, DefinitionManager.current().size());
        LOGGER.info("Development hooks {} (enable with -D{}=true).",
                DevHooks.enabled() ? "ENABLED" : "disabled", DevHooks.GATE_PROPERTY);
        VehicleNetworking.register();
        VehicleProtocol.register();
        PackSyncManager.register();
        ProxyEntityController.register();
        VehicleRuntimeRegistry.register();
        if (DevHooks.enabled()) {
            VehicleBenchmark.register();
        }
        VehicleService.register();
    }
}