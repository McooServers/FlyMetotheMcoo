package dev.flymetothemcoo.adapter262.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-owner configuration persisted to {@code config/flymetothemcoo/server.json}.
 *
 * <p>Server presentation and optional drift policy live here; vehicle economy, ownership and durability
 * remain authoritative in the world store and are never controlled by this class. The file is
 * created with defaults on first boot, tolerates the legacy {@code broadcast_vehicle_destroyed}
 * spelling, and is reloaded together with the vehicle packs by
 * {@code /flymetothemcoo reload}.</p>
 */
public final class ServerConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(
            FlyMeToTheMcoo.MOD_ID + "/server-config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final String FILE_NAME = "server.json";
    static final String KEY_BROADCAST_VEHICLE_DESTROYED = "broadcastVehicleDestroyed";
    private static final String KEY_DRIFT_SPIN = "driftSpin";
    static final String KEY_VEHICLE_COLLISION = "vehicleCollision";
    static final String LEGACY_KEY_BROADCAST_VEHICLE_DESTROYED = "broadcast_vehicle_destroyed";

    private static volatile ServerConfig instance;

    private boolean broadcastVehicleDestroyed = true;
    // Permission for dynamic driving only. Ordinary steering never requests this mode.
    private boolean driftSpin = true;
    // Server-authoritative vehicle↔vehicle OBB collision pass (default enabled).
    private boolean vehicleCollision = true;

    public boolean driftSpin() { return driftSpin; }

    public boolean vehicleCollision() { return vehicleCollision; }

    private ServerConfig() {
    }

    /** Loads the configuration once at startup, writing the default file when it is missing. */
    public static ServerConfig load() {
        ServerConfig loaded = loadFrom(configFile());
        instance = loaded;
        return loaded;
    }

    /** Hot-reload entry used by {@code /flymetothemcoo reload}; never throws. */
    public static ServerConfig reload() {
        ServerConfig loaded = loadFrom(configFile());
        instance = loaded;
        LOGGER.info("[server-config] reloaded {} (broadcastVehicleDestroyed={}, driftSpin={}, vehicleCollision={})",
                configFile(), loaded.broadcastVehicleDestroyed, loaded.driftSpin,
                loaded.vehicleCollision);
        return loaded;
    }

    public static ServerConfig get() {
        ServerConfig current = instance;
        return current == null ? load() : current;
    }

    /**
     * Reads one file into a fresh instance. Missing files are created with defaults; corrupt
     * files are left untouched and fall back to defaults so a typo never crashes the server.
     * A readable file that predates any canonical key is backfilled in place so upgrades do not
     * silently hide the new switches while keeping every existing (including custom) entry.
     */
    static ServerConfig loadFrom(Path file) {
        ServerConfig settings = new ServerConfig();
        if (Files.isRegularFile(file)) {
            try {
                String raw = Files.readString(file, StandardCharsets.UTF_8);
                JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
                settings.read(json);
                settings.backfillMissingKeys(file, json);
            } catch (RuntimeException | IOException exception) {
                LOGGER.warn("[server-config] ignoring corrupt {} (using defaults): {}",
                        file, exception.toString());
            }
        } else {
            settings.write(file);
            LOGGER.info("[server-config] created default {}", file);
        }
        return settings;
    }

    /**
     * Adds only the canonical keys an older file is missing. Existing entries are kept verbatim
     * (custom keys, explicit {@code false} and even non-boolean values), so the file is rewritten
     * only when something really was absent. A missing canonical broadcast key mirrors the value
     * already resolved from the legacy spelling instead of the raw default.
     */
    private void backfillMissingKeys(Path file, JsonObject json) {
        boolean missing = false;
        if (!json.has(KEY_BROADCAST_VEHICLE_DESTROYED)) {
            json.addProperty(KEY_BROADCAST_VEHICLE_DESTROYED, broadcastVehicleDestroyed);
            missing = true;
        }
        if (!json.has(KEY_DRIFT_SPIN)) {
            json.addProperty(KEY_DRIFT_SPIN, driftSpin);
            missing = true;
        }
        if (!json.has(KEY_VEHICLE_COLLISION)) {
            json.addProperty(KEY_VEHICLE_COLLISION, vehicleCollision);
            missing = true;
        }
        if (!missing) {
            return;
        }
        try {
            Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
            LOGGER.info("[server-config] backfilled missing keys in {}", file);
        } catch (RuntimeException | IOException exception) {
            LOGGER.warn("[server-config] could not backfill {}: {}", file, exception.toString());
        }
    }

    /** Persists the current values with pretty printing so the file stays easy to edit. */
    public void save() {
        try {
            write(configFile());
        } catch (RuntimeException exception) {
            // Never let an unavailable config directory (for example in a bare unit-test JVM)
            // turn an in-memory setting change into a failed command.
            LOGGER.warn("[server-config] could not resolve {}: {}", FILE_NAME, exception.toString());
        }
    }

    private void write(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, toJsonPretty(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            LOGGER.warn("[server-config] could not persist {}: {}", file, exception.toString());
        }
    }

    /** Disk-free parser used by unit tests. */
    static ServerConfig fromJsonForTest(String raw) {
        ServerConfig settings = new ServerConfig();
        try {
            settings.read(JsonParser.parseString(raw).getAsJsonObject());
        } catch (RuntimeException exception) {
            LOGGER.warn("[server-config] ignoring corrupt server.json: {}", exception.toString());
        }
        return settings;
    }

    /** Disk-free serialiser used by unit tests. */
    String toJsonForTest() {
        return toJsonPretty();
    }

    private String toJsonPretty() {
        return GSON.toJson(toJson());
    }

    private JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty(KEY_BROADCAST_VEHICLE_DESTROYED, broadcastVehicleDestroyed);
        json.addProperty(KEY_DRIFT_SPIN, driftSpin);
        json.addProperty(KEY_VEHICLE_COLLISION, vehicleCollision);
        return json;
    }

    private void read(JsonObject json) {
        var spin = json.get(KEY_DRIFT_SPIN);
        if (spin != null) {
            driftSpin = spin.isJsonPrimitive() && spin.getAsJsonPrimitive().isBoolean() && spin.getAsBoolean();
        }
        var collision = json.get(KEY_VEHICLE_COLLISION);
        if (collision != null) {
            vehicleCollision = collision.isJsonPrimitive()
                    && collision.getAsJsonPrimitive().isBoolean()
                    && collision.getAsBoolean();
        }
        if (json.has(KEY_BROADCAST_VEHICLE_DESTROYED)) {
            broadcastVehicleDestroyed = optBoolean(json, KEY_BROADCAST_VEHICLE_DESTROYED, true);
        } else if (json.has(LEGACY_KEY_BROADCAST_VEHICLE_DESTROYED)) {
            broadcastVehicleDestroyed = optBoolean(json, LEGACY_KEY_BROADCAST_VEHICLE_DESTROYED, true);
        }
    }

    private static boolean optBoolean(JsonObject json, String key, boolean fallback) {
        try {
            return json.get(key).getAsBoolean();
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private static Path configFile() {
        return FabricLoader.getInstance().getConfigDir()
                .resolve(FlyMeToTheMcoo.MOD_ID).resolve(FILE_NAME);
    }

    public boolean broadcastVehicleDestroyed() {
        return broadcastVehicleDestroyed;
    }

    public void setBroadcastVehicleDestroyed(boolean value) {
        broadcastVehicleDestroyed = value;
        save();
    }
}
