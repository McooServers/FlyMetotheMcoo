package dev.flymetothemcoo.adapter262;

import dev.flymetothemcoo.core.ia.TrailEmitterConfig;
import dev.flymetothemcoo.core.pack.PackSecurity;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Field normalization shared by {@link VehicleNetworking.ProxyConfigPayload} and its codec.
 *
 * <p>Pure functions only: every helper reproduces the original compact-constructor clamping
 * exactly, keeping payload behaviour independent from the wire codec.</p>
 */
final class ProxyConfigNormalizer {
    private ProxyConfigNormalizer() {
    }

    /** Normalizes the trail list exactly like the original compact constructor. */
    static List<TrailEmitterConfig> trails(List<TrailEmitterConfig> trails) {
        return trails == null || trails.isEmpty() ? List.of() : List.copyOf(trails.subList(0,
                Math.min(trails.size(), TrailEmitterConfig.MAX_TRAILS)));
    }

    /** Normalizes the AIR performance-smoke nozzle list (hard cap four). */
    static List<TrailEmitterConfig> smokeEmitters(List<TrailEmitterConfig> emitters) {
        return emitters == null || emitters.isEmpty() ? List.of() : List.copyOf(
                emitters.subList(0, Math.min(emitters.size(), 4)));
    }

    /** Trims an optional sound key, mapping null to the empty string. */
    static String sound(String value) {
        return value == null ? "" : value.trim();
    }

    static float soundVolume(float value) {
        return Float.isFinite(value) ? Math.max(0f, Math.min(2f, value)) : 0.35f;
    }

    static float soundPitch(float value) {
        return Float.isFinite(value) ? Math.max(0.25f, Math.min(2f, value)) : 1.0f;
    }

    /**
     * Validates and bounds the content-addressed sound map. Keys longer than the wire contract or
     * values that are not SHA-256 are dropped, matching the original compact constructor.
     */
    static Map<String, String> soundAssets(Map<String, String> soundAssetSha256) {
        Map<String, String> normalizedSounds = new LinkedHashMap<>();
        if (soundAssetSha256 != null) {
            for (Map.Entry<String, String> entry : soundAssetSha256.entrySet()) {
                if (normalizedSounds.size() >= PackSecurity.MAX_SOUND_ASSETS) {
                    break;
                }
                String key = entry.getKey() == null ? "" : entry.getKey().trim();
                String hash = entry.getValue();
                if (key.isEmpty() || key.length() > 64 || !PackSecurity.isValidSha256(hash)) {
                    continue;
                }
                normalizedSounds.put(key, hash);
            }
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(normalizedSounds));
    }
}
