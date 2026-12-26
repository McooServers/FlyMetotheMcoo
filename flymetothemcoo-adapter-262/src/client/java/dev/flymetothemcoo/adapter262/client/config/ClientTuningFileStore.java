package dev.flymetothemcoo.adapter262.client.config;

import dev.flymetothemcoo.core.physics.TuningCodec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Local tuning preset file manager (Phase 7B Slice 2 / FR-16).
 *
 * <p>Presets live under {@code <gameDir>/config/flymetothemcoo/tunings/<sanitized-vehicle-id>/}.
 * Every path component is validated and every read enforces a hard 16 KiB / strict-UTF-8 cap.
 * Symlinks are rejected on the vehicle directory and on the target file so a malicious pack or
 * third-party tool can never escape the tuning root.</p>
 *
 * <p>The class is deliberately free of GUI state so the pure path/format rules can be unit-tested
 * without a running client.</p>
 */
public final class ClientTuningFileStore {
    /** Hard cap for one local preset file, mirrored from the core codec. */
    public static final int MAX_FILE_BYTES = TuningCodec.MAX_TEXT_BYTES;

    /** Maximum number of files returned by {@link #listFiles}. */
    public static final int MAX_FILES = 64;

    /** Maximum accepted generated file-name length, including the extension. */
    public static final int MAX_FILE_NAME_CHARS = 96;

    private static final List<String> EXTENSIONS = List.of(".txt", ".json", ".jsonc");

    private ClientTuningFileStore() {
    }

    /** {@return the default tuning root under the Fabric config directory} */
    public static Path defaultBaseDir() {
        return FabricLoader.getInstance().getConfigDir()
                .resolve("flymetothemcoo").resolve("tunings");
    }

    /**
     * Normalizes a definition id into one safe directory name.
     *
     * <p>Namespace separators become a double underscore ({@code fmtm:mustang65} →
     * {@code fmtm__mustang65}); other unsafe characters become single underscores. Dot-only names
     * and path traversal fragments can never survive.</p>
     *
     * @param vehicleId raw definition id
     * @return a non-empty safe directory name, or {@code "_"} for blank input
     */
    public static String sanitizeVehicleId(String vehicleId) {
        if (vehicleId == null || vehicleId.isBlank()) {
            return "_";
        }
        StringBuilder builder = new StringBuilder(Math.min(vehicleId.length(), 64));
        for (int index = 0; index < vehicleId.length() && builder.length() < 64; index++) {
            char c = vehicleId.charAt(index);
            if (c == ':') {
                builder.append("__");
            } else if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.') {
                builder.append(c);
            } else {
                builder.append('_');
            }
        }
        String sanitized = builder.toString().replace("..", "__");
        if (sanitized.isBlank() || ".".equals(sanitized) || "..".equals(sanitized)) {
            return "_";
        }
        return sanitized;
    }

    /**
     * Resolves the per-vehicle tuning directory inside {@code baseDir}.
     *
     * @throws IllegalArgumentException when the sanitized name escapes the root
     */
    public static Path vehicleDir(Path baseDir, String vehicleId) {
        Path root = requireBaseDir(baseDir);
        Path dir = root.resolve(sanitizeVehicleId(vehicleId)).normalize();
        if (!dir.startsWith(root) || dir.equals(root)) {
            throw new IllegalArgumentException("TUNING_PATH_INVALID: vehicle id escapes the root");
        }
        return dir;
    }

    /**
     * Lists importable preset file names for one vehicle.
     *
     * <p>Only regular non-symlink files with a {@code .txt}/{@code .json}/{@code .jsonc}
     * extension are returned, sorted by case-insensitive name and then modification time, capped
     * at {@link #MAX_FILES}. A missing directory yields an empty list and never creates anything.</p>
     *
     * @param baseDir   tuning root
     * @param vehicleId raw definition id
     * @return immutable file-name list
     */
    public static List<String> listFiles(Path baseDir, String vehicleId) {
        Path dir = vehicleDir(baseDir, vehicleId);
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(dir)) {
            return List.of();
        }
        List<Path> candidates = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            stream.forEach(path -> {
                if (candidates.size() >= MAX_FILES * 4) {
                    return;
                }
                String name = path.getFileName().toString();
                if (!hasImportExtension(name) || !isSafeFileName(name)) {
                    return;
                }
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                        || Files.isSymbolicLink(path)) {
                    return;
                }
                candidates.add(path);
            });
        } catch (IOException exception) {
            return List.of();
        }
        candidates.sort(Comparator
                .comparing((Path path) -> path.getFileName().toString(),
                        String.CASE_INSENSITIVE_ORDER)
                .thenComparingLong(ClientTuningFileStore::lastModified));
        List<String> names = new ArrayList<>(Math.min(candidates.size(), MAX_FILES));
        for (Path candidate : candidates) {
            if (names.size() >= MAX_FILES) {
                break;
            }
            names.add(candidate.getFileName().toString());
        }
        return List.copyOf(names);
    }

    /**
     * Writes one pretty {@code .txt} preset and returns its relative file name.
     *
     * <p>The preferred name is sanitized, the {@code .txt} extension is added automatically and a
     * numeric suffix avoids overwriting an existing preset.</p>
     *
     * @param baseDir       tuning root
     * @param document      document to export
     * @param preferredName user-facing preferred name; may be blank
     * @return the generated relative file name
     * @throws IOException when the directory cannot be created or the file cannot be written
     */
    public static String exportTxt(Path baseDir, TuningCodec.TuningDocument document,
                                   String preferredName) throws IOException {
        return exportTxt(baseDir, document, preferredName, false);
    }

    /**
     * Writes one pretty {@code .txt} preset and returns its relative file name, using fixed-wing
     * grouped keys when {@code fixedWing} is {@code true}.
     */
    public static String exportTxt(Path baseDir, TuningCodec.TuningDocument document,
                                   String preferredName, boolean fixedWing) throws IOException {
        TuningCodec.TuningDocument doc = document == null
                ? new TuningCodec.TuningDocument(TuningCodec.FORMAT_VERSION, "", "",
                dev.flymetothemcoo.core.physics.VehicleTuning.STOCK) : document;
        String vehicleId = doc.vehicleId().isBlank() ? "_" : doc.vehicleId();
        Path dir = vehicleDir(baseDir, vehicleId);
        Files.createDirectories(dir);
        if (Files.isSymbolicLink(dir)) {
            throw new IOException("TUNING_PATH_INVALID: vehicle directory is a symlink");
        }
        String baseName = safeBaseName(preferredName);
        if (baseName.isBlank()) {
            baseName = safeBaseName(doc.name());
        }
        if (baseName.isBlank()) {
            baseName = "tuning";
        }
        String fileName = uniqueFileName(dir, baseName);
        Path target = dir.resolve(fileName).normalize();
        if (!target.startsWith(dir)) {
            throw new IOException("TUNING_PATH_INVALID: export target escapes the root");
        }
        String exported = fixedWing ? TuningCodec.exportAirTxt(doc) : TuningCodec.exportTxt(doc);
        byte[] bytes = exported.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_FILE_BYTES) {
            throw new IOException("TUNING_FILE_TOO_LARGE: export exceeds " + MAX_FILE_BYTES
                    + " bytes");
        }
        Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        return fileName;
    }

    /**
     * Reads and parses one local preset.
     *
     * <p>The file name must be a plain {@code .txt}/{@code .json}/{@code .jsonc} name; absolute
     * paths, separators, control characters, {@code ..} fragments and symlink escapes are rejected
     * before any bytes are read. Malformed content never throws and is returned as a structured
     * {@link TuningCodec.TuningParseResult} failure.</p>
     *
     * @param baseDir   tuning root
     * @param vehicleId raw definition id
     * @param fileName  file name shown by {@link #listFiles}
     * @return structured parse result
     */
    public static TuningCodec.TuningParseResult importFile(Path baseDir, String vehicleId,
                                                           String fileName) {
        Path dir;
        try {
            dir = vehicleDir(baseDir, vehicleId);
        } catch (IllegalArgumentException exception) {
            return TuningCodec.TuningParseResult.failure("INVALID_PATH",
                    exception.getMessage(), List.of());
        }
        if (!isSafeFileName(fileName) || !hasImportExtension(fileName)) {
            return TuningCodec.TuningParseResult.failure("INVALID_FILE_NAME",
                    "file name is not an accepted tuning preset name", List.of());
        }
        Path target = dir.resolve(fileName).normalize();
        if (!target.startsWith(dir)) {
            return TuningCodec.TuningParseResult.failure("INVALID_FILE_NAME",
                    "file name escapes the tuning directory", List.of());
        }
        try {
            if (Files.isSymbolicLink(dir) || Files.isSymbolicLink(target)) {
                return TuningCodec.TuningParseResult.failure("INVALID_FILE_NAME",
                        "symbolic links are not accepted", List.of());
            }
            if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                return TuningCodec.TuningParseResult.failure("FILE_NOT_FOUND",
                        "tuning preset does not exist", List.of());
            }
            Path realDir = dir.toRealPath();
            Path realTarget = target.toRealPath();
            if (!realTarget.startsWith(realDir)) {
                return TuningCodec.TuningParseResult.failure("INVALID_FILE_NAME",
                        "symbolic link escapes the tuning directory", List.of());
            }
            long size = Files.size(target);
            if (size > MAX_FILE_BYTES) {
                return TuningCodec.TuningParseResult.failure("TEXT_TOO_LARGE",
                        "input exceeds " + MAX_FILE_BYTES + " bytes", List.of());
            }
            byte[] bytes = Files.readAllBytes(target);
            if (bytes.length > MAX_FILE_BYTES) {
                return TuningCodec.TuningParseResult.failure("TEXT_TOO_LARGE",
                        "input exceeds " + MAX_FILE_BYTES + " bytes", List.of());
            }
            String text;
            try {
                text = StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes)).toString();
            } catch (CharacterCodingException exception) {
                return TuningCodec.TuningParseResult.failure("INVALID_ENCODING",
                        "tuning preset is not valid UTF-8", List.of());
            }
            return TuningCodec.parseAuto(text);
        } catch (IOException exception) {
            return TuningCodec.TuningParseResult.failure("IO_ERROR",
                    exception.getMessage() == null ? "read failed" : exception.getMessage(),
                    List.of());
        }
    }

    private static Path requireBaseDir(Path baseDir) {
        if (baseDir == null) {
            throw new IllegalArgumentException("TUNING_PATH_INVALID: base directory is missing");
        }
        return baseDir.toAbsolutePath().normalize();
    }

    private static boolean hasImportExtension(String fileName) {
        if (fileName == null) {
            return false;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        for (String extension : EXTENSIONS) {
            if (lower.endsWith(extension)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSafeFileName(String fileName) {
        if (fileName == null || fileName.isBlank() || fileName.length() > MAX_FILE_NAME_CHARS) {
            return false;
        }
        for (int index = 0; index < fileName.length(); index++) {
            char c = fileName.charAt(index);
            if (Character.isISOControl(c)) {
                return false;
            }
        }
        if (fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")
                || fileName.contains(":") || fileName.startsWith("\\")
                || fileName.matches("^[A-Za-z]:.*")) {
            return false;
        }
        return true;
    }

    private static String safeBaseName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.toLowerCase(Locale.ROOT).endsWith(".txt")) {
            trimmed = trimmed.substring(0, trimmed.length() - 4);
        }
        StringBuilder builder = new StringBuilder(Math.min(trimmed.length(), 80));
        for (int index = 0; index < trimmed.length() && builder.length() < 80; index++) {
            char c = trimmed.charAt(index);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == ' ') {
                builder.append(c);
            } else if (c == '.' || c == ':') {
                builder.append('_');
            }
        }
        String sanitized = builder.toString().trim().replaceAll("\\s+", " ").replace("..", "__");
        return sanitized.isBlank() || ".".equals(sanitized) || "..".equals(sanitized)
                ? "" : sanitized;
    }

    private static String uniqueFileName(Path dir, String baseName) {
        String candidate = baseName + ".txt";
        if (!Files.exists(dir.resolve(candidate), LinkOption.NOFOLLOW_LINKS)) {
            return candidate;
        }
        for (int suffix = 2; suffix < 1000; suffix++) {
            String withSuffix = baseName + "_" + suffix + ".txt";
            if (withSuffix.length() > MAX_FILE_NAME_CHARS) {
                break;
            }
            if (!Files.exists(dir.resolve(withSuffix), LinkOption.NOFOLLOW_LINKS)) {
                return withSuffix;
            }
        }
        return baseName.substring(0, Math.max(1, Math.min(baseName.length(), 64))) + "_"
                + System.nanoTime() + ".txt";
    }

    private static long lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toMillis();
        } catch (IOException exception) {
            return Long.MAX_VALUE;
        }
    }
}
