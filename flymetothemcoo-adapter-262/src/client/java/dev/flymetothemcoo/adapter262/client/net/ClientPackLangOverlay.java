package dev.flymetothemcoo.adapter262.client.net;

import dev.flymetothemcoo.adapter262.DevHooks;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import dev.flymetothemcoo.core.pack.PackLang;
import dev.flymetothemcoo.core.pack.PackSecurity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-side translation overlay for third-party pack {@code lang/*.json} assets. Display keys
 * resolved here never touch the vanilla language registry; unrelated keys fall back to the raw
 * string so ordinary display names are shown unchanged.
 *
 * <p>Entries are content-addressed by the asset SHA-256 rather than by flat file name: two packs
 * may both ship a file named {@code zh_cn.json}, and keying by name would let the later pack
 * overwrite the earlier one wholesale. Every active entry is merged per locale in {@link #rebuild}.
 * Re-accepting an unchanged content hash is an O(1) no-op, so a hot reload never reparses every
 * pack's language JSON or rebuilds the merged locale tables on the render thread.</p>
 */
public final class ClientPackLangOverlay {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/packlang");
    private static final Map<String, Entry> BY_SHA = new ConcurrentHashMap<>();
    private static volatile Map<String, Map<String, String>> byLocale = Map.of();
    private static volatile int generation;
    private static final Set<String> LOGGED_KEYS = ConcurrentHashMap.newKeySet();

    /** One validated content-addressed language asset to merge in a batch. */
    record Asset(String sha256, String fileName, byte[] data) {
    }

    private record Entry(String locale, Map<String, String> entries) {
    }

    private ClientPackLangOverlay() {
    }

    static boolean accept(String sha256, String fileName, byte[] data) {
        return !acceptAll(List.of(new Asset(sha256, fileName, data))).isEmpty();
    }

    /**
     * Merges a batch of lang assets while rebuilding the per-locale view at most once. Content
     * hashes already present with the same locale are skipped without parsing; the content is
     * immutable by SHA-256 contract. Returns the accepted hashes.
     */
    static Set<String> acceptAll(List<Asset> assets) {
        if (assets == null || assets.isEmpty()) {
            return Set.of();
        }
        Set<String> accepted = new HashSet<>();
        boolean changed = false;
        for (Asset asset : assets) {
            if (asset == null || asset.sha256() == null
                    || !PackSecurity.isValidSha256(asset.sha256())
                    || asset.fileName() == null || asset.fileName().isBlank()
                    || asset.data() == null) {
                continue;
            }
            String safeFile;
            try {
                safeFile = PackSecurity.sanitizeFlatFileName(asset.fileName());
            } catch (IllegalArgumentException exception) {
                continue;
            }
            String locale = localeOf(safeFile);
            if (locale.isEmpty()) {
                continue;
            }
            Entry existing = BY_SHA.get(asset.sha256());
            if (existing != null && existing.locale().equals(locale)) {
                // Content-addressed immutable blob: already parsed and merged.
                accepted.add(asset.sha256());
                continue;
            }
            Map<String, String> parsed;
            if (existing != null) {
                // Same bytes under a different locale alias: reuse the parsed table.
                parsed = existing.entries();
            } else {
                try {
                    parsed = PackLang.parse(asset.data(), PackSecurity.MAX_VEHICLE_JSON_DEPTH);
                } catch (RuntimeException exception) {
                    LOGGER.warn("Rejected pack lang overlay {} ({}): {}", safeFile, asset.sha256(),
                            exception.getMessage());
                    continue;
                }
            }
            BY_SHA.put(asset.sha256(), new Entry(locale, parsed));
            accepted.add(asset.sha256());
            changed = true;
        }
        if (changed) {
            rebuild();
        }
        return accepted;
    }

    /** Drops lang blobs no longer referenced by the active manifest (D13). */
    static void retain(Set<String> activeShas) {
        Set<String> keep = activeShas == null ? Set.of() : activeShas;
        List<String> removed = new ArrayList<>();
        for (String sha : BY_SHA.keySet()) {
            if (!keep.contains(sha)) {
                removed.add(sha);
            }
        }
        if (removed.isEmpty()) {
            return;
        }
        for (String sha : removed) {
            BY_SHA.remove(sha);
        }
        rebuild();
        LOGGER.info("[packlang] pruned lang blobs={}", removed.size());
    }

    static void clear() {
        BY_SHA.clear();
        byLocale = Map.of();
        generation++;
    }

    public static int generation() {
        return generation;
    }

    static int entryCount() {
        return BY_SHA.size();
    }

    static String localeOf(String fileName) {
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (!name.endsWith(".json")) {
            return "";
        }
        String locale = name.substring(0, name.length() - ".json".length());
        if (locale.isEmpty() || locale.length() > 32) {
            return "";
        }
        for (int i = 0; i < locale.length(); i++) {
            char c = locale.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-';
            if (!ok) {
                return "";
            }
        }
        return locale;
    }

    /**
     * Resolves a translation key (for example {@code flymetothemcoo.vehicle.sky_hopper.name}) using
     * the current game locale with an {@code en_us} fallback. Plain display names pass through.
     */
    public static String resolve(String textOrKey) {
        if (textOrKey == null || textOrKey.isBlank() || !looksLikeTranslationKey(textOrKey)) {
            return textOrKey;
        }
        return resolveKey(textOrKey, selectedLocale(), textOrKey);
    }

    /**
     * Resolves {@code nameKey} and falls back to the pack's {@code display.name}; a missing locale
     * entry must never leak the raw key into the GUI.
     */
    public static String resolve(String nameKey, String fallback) {
        String safeFallback = fallback == null || fallback.isBlank() ? nameKey : fallback;
        if (nameKey == null || nameKey.isBlank() || !looksLikeTranslationKey(nameKey)) {
            return safeFallback;
        }
        return resolveKey(nameKey, selectedLocale(), safeFallback);
    }

    static String resolve(String nameKey, String locale, String fallback) {
        String safeFallback = fallback == null || fallback.isBlank() ? nameKey : fallback;
        if (nameKey == null || nameKey.isBlank() || !looksLikeTranslationKey(nameKey)) {
            return safeFallback;
        }
        return resolveKey(nameKey, locale == null ? "en_us" : locale, safeFallback);
    }

    private static String selectedLocale() {
        Minecraft client = Minecraft.getInstance();
        return client == null || client.getLanguageManager() == null
                ? "en_us" : client.getLanguageManager().getSelected();
    }

    private static String resolveKey(String key, String locale, String fallback) {
        String resolved = lookup(locale, key);
        if (resolved == null && !"en_us".equals(locale)) {
            resolved = lookup("en_us", key);
        }
        if (resolved == null) {
            resolved = platformLookup(key);
        }
        if (resolved == null) {
            resolved = fallback;
        }
        if (resolved != null && !resolved.equals(key) && DevHooks.enabled() && LOGGED_KEYS.add(key)) {
            LOGGER.info("[packlang] resolved key={} locale={} -> {}", key, locale, resolved);
        }
        return resolved;
    }

    private static String lookup(String locale, String key) {
        Map<String, String> table = byLocale.get(locale);
        return table == null ? null : table.get(key);
    }

    private static String platformLookup(String key) {
        try {
            String value = Component.translatable(key).getString();
            return value == null || value.isBlank() || value.equals(key) ? null : value;
        } catch (RuntimeException exception) {
            return null;
        }
    }

    static boolean looksLikeTranslationKey(String value) {
        if (value == null || !value.contains(".") || value.length() > PackLang.MAX_KEY_LENGTH) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '_' || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static void rebuild() {
        Map<String, Map<String, String>> merged = new TreeMap<>();
        for (Entry entry : BY_SHA.values()) {
            if (entry.locale().isEmpty()) {
                continue;
            }
            Map<String, String> target = merged.computeIfAbsent(entry.locale(),
                    key -> new LinkedHashMap<>());
            target.putAll(entry.entries());
        }
        Map<String, Map<String, String>> immutable = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, String>> entry : merged.entrySet()) {
            immutable.put(entry.getKey(), Map.copyOf(entry.getValue()));
        }
        byLocale = Map.copyOf(immutable);
        generation++;
    }
}
