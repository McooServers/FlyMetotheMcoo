package dev.flymetothemcoo.core.pack;

import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.physics.VehicleCollisionBox;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Derives a compact {@link VehicleCollisionBox} from an authored Blockbench {@code .bbmodel}.
 *
 * <p>The extractor is pure Java (no Gson, no Minecraft classes) so the server definition loader
 * can run it while parsing a pack ZIP, before any client asset is distributed. It reproduces the
 * exact static transform chain used by {@code BBModel.computeWorldBounds} and the client
 * renderer: element {@code origin}/{@code rotation}, every parent bone pivot, the Blockbench
 * {@code 1/16} model-unit scale, then the pack's {@code model.scale}, {@code yaw_offset} and
 * {@code origin_offset}.</p>
 *
 * <p>Both the 4.x embedded {@code outliner} tree and the 5.0 split {@code groups[]} metadata are
 * supported. Cubes and meshes are accepted; elements whose {@code visibility} is {@code false}
 * are skipped so hidden authoring helpers never inflate the collision envelope.</p>
 *
 * <p>{@link VehicleType#GROUND} uses the whole visible body. {@link VehicleType#AIR} keeps the
 * compact fuselage core: horizontal wings/ailerons, rotor blades, propeller discs and detached
 * wing-tip decorations are classified from their transformed bounding boxes and excluded, then
 * the remaining central band is measured. Compact hulls (droplets, airships, single-mesh
 * aircraft) fall back to a narrow-band scan of their own vertices so they are never reduced to a
 * stick.</p>
 */
public final class BBModelCollisionExtractor {
    private static final int MAX_JSON_DEPTH = 64;
    private static final int MAX_ELEMENTS = 1024;
    private static final int MAX_GEOMETRY_POINTS = 600_000;
    private static final double MODEL_UNITS_PER_BLOCK = 16.0;
    private static final int X_BAND_BINS = 48;

    private BBModelCollisionExtractor() {
    }

    /**
     * Extracts the collision envelope for one model.
     *
     * @param bbmodelJson        raw {@code .bbmodel} text; may be {@code null} or malformed
     * @param type               vehicle type controlling the ground/air strategy
     * @param modelConfig        pack model scale/orientation overrides; may be {@code null}
     * @param fallbackWidth      proxy hitbox width used when extraction fails
     * @param fallbackHeight     proxy hitbox height used when extraction fails
     * @param fallbackLength     ground {@code body_length} used when extraction fails
     * @return a validated box; never {@code null}
     */
    public static VehicleCollisionBox extract(String bbmodelJson, VehicleType type,
                                              ModelConfig modelConfig,
                                              float fallbackWidth, float fallbackHeight,
                                              float fallbackLength) {
        VehicleCollisionBox fallback = VehicleCollisionBox.fallbackFromHitbox(
                fallbackWidth, fallbackHeight, fallbackLength);
        if (bbmodelJson == null || bbmodelJson.isBlank()) {
            return fallback;
        }
        try {
            ParsedModel parsed = parse(bbmodelJson);
            if (parsed.geometry.isEmpty()) {
                return fallback;
            }
            Bounds envelope = type == VehicleType.AIR
                    ? airCore(parsed.geometry, parsed.whole)
                    : type == VehicleType.GROUND
                    ? groundBody(parsed.whole) : parsed.whole;
            return toVehicleBox(envelope, modelConfig);
        } catch (StackOverflowError | RuntimeException failure) {
            // Iron rule 4: a broken model is isolated and the pack still loads on its hitbox.
            return fallback;
        }
    }

    /**
     * Computes the whole visible model envelope in vehicle-local coordinates. Diagnostic and test
     * helper for verifying that an air core is significantly smaller than the full wingspan.
     *
     * @return the full envelope, or {@code null} when the JSON cannot be parsed
     */
    public static VehicleCollisionBox extractWholeModel(String bbmodelJson, ModelConfig modelConfig) {
        if (bbmodelJson == null || bbmodelJson.isBlank()) {
            return null;
        }
        try {
            ParsedModel parsed = parse(bbmodelJson);
            if (parsed.geometry.isEmpty()) {
                return null;
            }
            return toVehicleBox(parsed.whole, modelConfig);
        } catch (StackOverflowError | RuntimeException failure) {
            return null;
        }
    }

    private static Bounds groundBody(Bounds whole) {
        // A ground car's tyres are authored slightly below the feet (suspension trim); the
        // collision envelope starts at the entity feet so it never dips into the supporting block.
        return new Bounds(whole.minX, Math.max(0.0, whole.minY), whole.minZ,
                whole.maxX, whole.maxY, whole.maxZ);
    }

    /**
     * AIR strategy: exclude lateral wing/aileron slabs, rotor blades and thin propeller discs,
     * then measure the remaining central fuselage band. Y/Z extents come from every non-wing
     * element so a twin-boom tail or central fin is never truncated just because its X offset is
     * outside the core width band.
     */
    private static Bounds airCore(List<Geometry> geometry, Bounds whole) {
        double totalW = whole.width();
        double totalH = whole.height();
        double totalL = whole.length();
        double centerX = whole.centerX();
        if (!(totalW > 0.0) || !(totalH > 0.0) || !(totalL > 0.0)) {
            return whole;
        }
        List<Geometry> core = new ArrayList<>(geometry.size());
        List<Geometry> widthCandidates = new ArrayList<>(geometry.size());
        for (Geometry element : geometry) {
            Bounds box = element.bounds;
            if (isWingLike(box, whole) || isRotorLike(box, whole) || isPropellerDisc(box, whole)) {
                continue;
            }
            core.add(element);
            if (!isFarThin(box, whole)) {
                widthCandidates.add(element);
            }
        }
        if (core.isEmpty()) {
            core = geometry;
            widthCandidates = geometry;
        }
        if (widthCandidates.isEmpty()) {
            widthCandidates = core;
        }
        Bounds coreEnvelope = union(core);
        Geometry dominant = dominantElement(core);
        double coreMinX;
        double coreMaxX;
        if (dominant != null
                && dominant.bounds.width() >= 0.85 * totalW
                && dominant.bounds.length() >= 0.85 * totalL) {
            double[] band = vertexCoreBand(dominant, centerX, 0.25);
            coreMinX = Math.max(whole.minX, band[0]);
            coreMaxX = Math.min(whole.maxX, band[1]);
        } else {
            coreMinX = widthCandidates.get(0).bounds.minX;
            coreMaxX = widthCandidates.get(0).bounds.maxX;
            for (int index = 1; index < widthCandidates.size(); index++) {
                Bounds box = widthCandidates.get(index).bounds;
                coreMinX = Math.min(coreMinX, box.minX);
                coreMaxX = Math.max(coreMaxX, box.maxX);
            }
        }
        if (!(coreMaxX > coreMinX)) {
            coreMinX = coreEnvelope.minX;
            coreMaxX = coreEnvelope.maxX;
        }
        return new Bounds(coreMinX, coreEnvelope.minY, coreEnvelope.minZ,
                coreMaxX, coreEnvelope.maxY, coreEnvelope.maxZ);
    }

    private static boolean isWingLike(Bounds box, Bounds whole) {
        double relW = box.width() / whole.width();
        double relH = box.height() / whole.height();
        double relL = box.length() / whole.length();
        double relCx = Math.abs(box.centerX() - whole.centerX()) / whole.width();
        return relH <= 0.25 && relW >= 0.15 && relL <= 0.65
                && (relCx >= 0.08 || relW >= 0.45);
    }

    private static boolean isRotorLike(Bounds box, Bounds whole) {
        double relH = box.height() / whole.height();
        double relW = box.width() / whole.width();
        double relL = box.length() / whole.length();
        return box.centerY() >= whole.minY + 0.62 * whole.height()
                && relH <= 0.10 && (relW >= 0.28 || relL >= 0.40);
    }

    private static boolean isPropellerDisc(Bounds box, Bounds whole) {
        double relL = box.length() / whole.length();
        double maxSpan = Math.max(box.width(), box.height());
        return relL <= 0.035 && maxSpan >= 1.5
                && Math.abs(box.width() - box.height()) <= 0.30 * maxSpan
                && box.centerZ() >= whole.minZ + 0.40 * whole.length();
    }

    private static boolean isFarThin(Bounds box, Bounds whole) {
        return Math.abs(box.centerX() - whole.centerX()) >= 0.25 * whole.width()
                && box.width() <= 0.15 * whole.width()
                && box.length() <= 0.35 * whole.length();
    }

    private static Geometry dominantElement(List<Geometry> geometry) {
        Geometry best = null;
        double bestVolume = -1.0;
        for (Geometry element : geometry) {
            double volume = element.bounds.width() * element.bounds.height()
                    * element.bounds.length();
            if (volume > bestVolume) {
                bestVolume = volume;
                best = element;
            }
        }
        return best;
    }

    /**
     * Scans one dominant whole-model mesh along X and keeps the contiguous central band whose
     * slice still spans most of the authored length. Wings shrink the slice length quickly, so the
     * band converges on the fuselage while a droplet-shaped hull keeps a wide band.
     */
    private static double[] vertexCoreBand(Geometry dominant, double centerX, double ratio) {
        Bounds bounds = dominant.bounds;
        double width = bounds.width();
        if (width < 0.8) {
            return new double[] {bounds.minX, bounds.maxX};
        }
        int bins = X_BAND_BINS;
        double binWidth = Math.max(0.05, width / bins);
        double[] zMin = new double[bins];
        double[] zMax = new double[bins];
        int[] counts = new int[bins];
        for (int index = 0; index < bins; index++) {
            zMin[index] = Double.POSITIVE_INFINITY;
            zMax[index] = Double.NEGATIVE_INFINITY;
        }
        for (int index = 0; index < dominant.count; index++) {
            double x = dominant.xs[index];
            int bin = (int) ((x - bounds.minX) / binWidth);
            if (bin < 0) {
                bin = 0;
            } else if (bin >= bins) {
                bin = bins - 1;
            }
            if (dominant.zs[index] < zMin[bin] || zMin[bin] == Double.POSITIVE_INFINITY) {
                zMin[bin] = dominant.zs[index];
            }
            if (dominant.zs[index] > zMax[bin] || zMax[bin] == Double.NEGATIVE_INFINITY) {
                zMax[bin] = dominant.zs[index];
            }
            counts[bin]++;
        }
        double threshold = ratio * bounds.length();
        int centerBin = (int) ((centerX - bounds.minX) / binWidth);
        if (centerBin < 0) {
            centerBin = 0;
        } else if (centerBin >= bins) {
            centerBin = bins - 1;
        }
        int low = centerBin;
        int misses = 0;
        while (low > 0) {
            if (sliceCoverage(zMin, zMax, counts, low - 1) >= threshold) {
                low--;
                misses = 0;
            } else if (misses < 2) {
                low--;
                misses++;
            } else {
                break;
            }
        }
        int high = centerBin;
        misses = 0;
        while (high < bins - 1) {
            if (sliceCoverage(zMin, zMax, counts, high + 1) >= threshold) {
                high++;
                misses = 0;
            } else if (misses < 2) {
                high++;
                misses++;
            } else {
                break;
            }
        }
        double bandMin = Math.max(bounds.minX, bounds.minX + low * binWidth);
        double bandMax = Math.min(bounds.maxX, bounds.minX + (high + 1) * binWidth);
        if (!(bandMax > bandMin)) {
            return new double[] {bounds.minX, bounds.maxX};
        }
        return new double[] {bandMin, bandMax};
    }

    private static double sliceCoverage(double[] zMin, double[] zMax, int[] counts, int bin) {
        if (counts[bin] <= 0 || zMin[bin] == Double.POSITIVE_INFINITY
                || zMax[bin] == Double.NEGATIVE_INFINITY) {
            return 0.0;
        }
        return zMax[bin] - zMin[bin];
    }

    private static Bounds union(List<Geometry> geometry) {
        Bounds union = null;
        for (Geometry element : geometry) {
            union = union == null ? element.bounds : union.union(element.bounds);
        }
        return union == null ? new Bounds(0, 0, 0, 0, 0, 0) : union;
    }

    private static VehicleCollisionBox toVehicleBox(Bounds bounds, ModelConfig config) {
        double scale = config == null || !Float.isFinite(config.scale()) ? 1.0 : config.scale();
        double yawDegrees = config == null || !Float.isFinite(config.yawOffset())
                ? 0.0 : config.yawOffset();
        double yaw = Math.toRadians(yawDegrees);
        double cosYaw = Math.cos(yaw);
        double sinYaw = Math.sin(yaw);
        double originX = config == null || config.originOffset() == null
                ? 0.0 : config.originOffset().x();
        double originY = config == null || config.originOffset() == null
                ? 0.0 : config.originOffset().y();
        double originZ = config == null || config.originOffset() == null
                ? 0.0 : config.originOffset().z();
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (int corner = 0; corner < 8; corner++) {
            double x = ((corner & 1) == 0 ? bounds.minX : bounds.maxX) * scale;
            double y = ((corner & 2) == 0 ? bounds.minY : bounds.maxY) * scale;
            double z = ((corner & 4) == 0 ? bounds.minZ : bounds.maxZ) * scale;
            // Render order: translate(origin_offset) * rotateY(yaw_offset) * scale.
            // Axis.YP.rotationDegrees(yaw) is Ry(+yaw): x' = cos*x + sin*z, z' = -sin*x + cos*z.
            double rx = x * cosYaw + z * sinYaw + originX;
            double rz = -x * sinYaw + z * cosYaw + originZ;
            double ry = y + originY;
            if (rx < minX) {
                minX = rx;
            }
            if (ry < minY) {
                minY = ry;
            }
            if (rz < minZ) {
                minZ = rz;
            }
            if (rx > maxX) {
                maxX = rx;
            }
            if (ry > maxY) {
                maxY = ry;
            }
            if (rz > maxZ) {
                maxZ = rz;
            }
        }
        return new VehicleCollisionBox(
                (float) ((minX + maxX) * 0.5), (float) ((minY + maxY) * 0.5),
                (float) ((minZ + maxZ) * 0.5), (float) ((maxX - minX) * 0.5),
                (float) ((maxY - minY) * 0.5), (float) ((maxZ - minZ) * 0.5));
    }

    private static ParsedModel parse(String json) {
        Map<String, Object> root = StrictJson.requireObject(
                StrictJson.parse(json, MAX_JSON_DEPTH), "bbmodel");
        List<Object> elementNodes = optionalArray(root.get("elements"));
        if (elementNodes.size() > MAX_ELEMENTS) {
            throw new IllegalArgumentException("BBMODEL_ELEMENTS_TOO_MANY");
        }
        Map<String, Element> elements = new HashMap<>();
        for (Object node : elementNodes) {
            if (!(node instanceof Map<?, ?> map)) {
                continue;
            }
            String uuid = string(map.get("uuid"));
            String type = string(map.get("type"));
            if (uuid == null || (!"cube".equals(type) && !"mesh".equals(type))) {
                continue;
            }
            elements.put(uuid, new Element(uuid, map));
        }
        Map<String, Map<?, ?>> groups = new HashMap<>();
        for (Object node : optionalArray(root.get("groups"))) {
            if (node instanceof Map<?, ?> map) {
                String uuid = string(map.get("uuid"));
                if (uuid != null) {
                    groups.putIfAbsent(uuid, map);
                }
            }
        }
        PointAccumulator accumulator = new PointAccumulator();
        Set<String> visited = new HashSet<>();
        Transform identity = Transform.IDENTITY;
        for (Object node : optionalArray(root.get("outliner"))) {
            walkNode(node, identity, elements, groups, accumulator, visited, 0);
        }
        // Match BBModel.computeWorldBounds: an element absent from the outliner is still
        // conservative geometry (legacy exports relied on the previous inclusive fit).
        for (Element element : elements.values()) {
            if (!visited.contains(element.uuid)) {
                appendElement(element, identity, accumulator);
            }
        }
        return new ParsedModel(accumulator.geometry(), accumulator.whole());
    }

    private static void walkNode(Object node, Transform parent, Map<String, Element> elements,
                                 Map<String, Map<?, ?>> groups, PointAccumulator accumulator,
                                 Set<String> visited, int depth) {
        if (depth > 128) {
            throw new IllegalArgumentException("BBMODEL_BONE_DEPTH_EXCEEDED");
        }
        if (node instanceof String uuid) {
            Element element = elements.get(uuid);
            if (element != null) {
                appendElement(element, parent, accumulator);
                visited.add(uuid);
                return;
            }
            Map<?, ?> group = groups.get(uuid);
            if (group != null) {
                walkBone(group, parent, elements, groups, accumulator, visited, depth + 1);
            }
            return;
        }
        if (!(node instanceof Map<?, ?> map)) {
            return;
        }
        String uuid = string(map.get("uuid"));
        Element element = uuid == null ? null : elements.get(uuid);
        if (element != null) {
            appendElement(element, parent, accumulator);
            visited.add(uuid);
            return;
        }
        Map<String, Object> merged = new LinkedHashMap<>();
        if (uuid != null) {
            Map<?, ?> definition = groups.get(uuid);
            if (definition != null) {
                putAll(merged, definition);
            }
        }
        putAll(merged, map);
        walkBone(merged, parent, elements, groups, accumulator, visited, depth + 1);
    }

    private static void walkBone(Map<?, ?> bone, Transform parent,
                                 Map<String, Element> elements, Map<String, Map<?, ?>> groups,
                                 PointAccumulator accumulator, Set<String> visited, int depth) {
        if (isFalse(bone.get("visibility"))) {
            return;
        }
        Vec3 origin = Vec3.from(bone.get("origin")).scale(1.0 / MODEL_UNITS_PER_BLOCK);
        Mat3 rotation = Mat3.fromBlockbenchDegrees(bone.get("rotation"));
        // Bone pivot: parent * translate(origin) * rotate * translate(-origin).
        Transform childTransform = parent.multiply(Transform.pivot(origin, rotation));
        for (Object child : optionalArray(bone.get("children"))) {
            walkNode(child, childTransform, elements, groups, accumulator, visited, depth + 1);
        }
    }

    private static void appendElement(Element element, Transform parent,
                                      PointAccumulator accumulator) {
        Map<?, ?> json = element.json;
        if (isFalse(json.get("visibility"))) {
            return;
        }
        Vec3 origin = Vec3.from(json.get("origin")).scale(1.0 / MODEL_UNITS_PER_BLOCK);
        Mat3 rotation = Mat3.fromBlockbenchDegrees(json.get("rotation"));
        Transform local = parent.multiply(Transform.affine(origin, rotation));
        accumulator.begin(element.name, element.type);
        try {
            if ("cube".equals(element.type)) {
                Vec3 from = Vec3.from(json.get("from"));
                Vec3 to = Vec3.from(json.get("to"));
                double inflate = number(json.get("inflate"), 0.0);
                double minX = (Math.min(from.x, to.x) - inflate) / MODEL_UNITS_PER_BLOCK;
                double minY = (Math.min(from.y, to.y) - inflate) / MODEL_UNITS_PER_BLOCK;
                double minZ = (Math.min(from.z, to.z) - inflate) / MODEL_UNITS_PER_BLOCK;
                double maxX = (Math.max(from.x, to.x) + inflate) / MODEL_UNITS_PER_BLOCK;
                double maxY = (Math.max(from.y, to.y) + inflate) / MODEL_UNITS_PER_BLOCK;
                double maxZ = (Math.max(from.z, to.z) + inflate) / MODEL_UNITS_PER_BLOCK;
                for (int corner = 0; corner < 8; corner++) {
                    Vec3 point = new Vec3(
                            ((corner & 1) == 0 ? minX : maxX) - origin.x,
                            ((corner & 2) == 0 ? minY : maxY) - origin.y,
                            ((corner & 4) == 0 ? minZ : maxZ) - origin.z);
                    accumulator.add(local.apply(point));
                }
                return;
            }
            // Mesh vertices are authored in absolute model space (the client mesh path also
            // divides them by 16 without subtracting the element origin).
            Object verticesNode = json.get("vertices");
            if (!(verticesNode instanceof Map<?, ?> vertices)) {
                return;
            }
            for (Object raw : vertices.values()) {
                if (!(raw instanceof List<?> coordinates) || coordinates.size() < 3) {
                    continue;
                }
                Vec3 point = new Vec3(number(coordinates.get(0), 0.0) / MODEL_UNITS_PER_BLOCK,
                        number(coordinates.get(1), 0.0) / MODEL_UNITS_PER_BLOCK,
                        number(coordinates.get(2), 0.0) / MODEL_UNITS_PER_BLOCK);
                accumulator.add(local.apply(point));
            }
        } finally {
            accumulator.end();
        }
    }

    private static void putAll(Map<String, Object> target, Map<?, ?> source) {
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            if (entry.getKey() instanceof String key) {
                target.put(key, entry.getValue());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> optionalArray(Object value) {
        return value instanceof List<?> list ? (List<Object>) list : List.of();
    }

    private static String string(Object value) {
        return value instanceof String text ? text : null;
    }

    private static boolean isFalse(Object value) {
        return Boolean.FALSE.equals(value);
    }

    private static double number(Object value, double fallback) {
        return value instanceof Number number && Double.isFinite(number.doubleValue())
                ? number.doubleValue() : fallback;
    }

    private record Element(String uuid, String name, String type, Map<?, ?> json) {
        Element(String uuid, Map<?, ?> json) {
            this(uuid, String.valueOf(json.get("name") == null ? uuid : json.get("name")),
                    string(json.get("type")), json);
        }
    }

    private record ParsedModel(List<Geometry> geometry, Bounds whole) {
    }

    /** Immutable geometry vertex cloud in model block units. */
    private static final class Geometry {
        private final String name;
        private final String type;
        private final double[] xs;
        private final double[] ys;
        private final double[] zs;
        private final int count;
        private final Bounds bounds;

        private Geometry(String name, String type, double[] xs, double[] ys, double[] zs, int count) {
            this.name = name;
            this.type = type;
            this.xs = xs;
            this.ys = ys;
            this.zs = zs;
            this.count = count;
            double minX = Double.POSITIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;
            for (int index = 0; index < count; index++) {
                minX = Math.min(minX, xs[index]);
                minY = Math.min(minY, ys[index]);
                minZ = Math.min(minZ, zs[index]);
                maxX = Math.max(maxX, xs[index]);
                maxY = Math.max(maxY, ys[index]);
                maxZ = Math.max(maxZ, zs[index]);
            }
            this.bounds = new Bounds(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }

    /** Accumulates element clouds and the global envelope without per-primitive boxing. */
    private static final class PointAccumulator {
        private final List<Double> xs = new ArrayList<>();
        private final List<Double> ys = new ArrayList<>();
        private final List<Double> zs = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        private final List<String> types = new ArrayList<>();
        private final List<int[]> ranges = new ArrayList<>();
        private int start;
        private double minX = Double.POSITIVE_INFINITY;
        private double minY = Double.POSITIVE_INFINITY;
        private double minZ = Double.POSITIVE_INFINITY;
        private double maxX = Double.NEGATIVE_INFINITY;
        private double maxY = Double.NEGATIVE_INFINITY;
        private double maxZ = Double.NEGATIVE_INFINITY;

        private void add(Vec3 point) {
            if (xs.size() >= MAX_GEOMETRY_POINTS) {
                throw new IllegalArgumentException("BBMODEL_GEOMETRY_TOO_LARGE");
            }
            xs.add(point.x);
            ys.add(point.y);
            zs.add(point.z);
            minX = Math.min(minX, point.x);
            minY = Math.min(minY, point.y);
            minZ = Math.min(minZ, point.z);
            maxX = Math.max(maxX, point.x);
            maxY = Math.max(maxY, point.y);
            maxZ = Math.max(maxZ, point.z);
        }

        private void begin(String name, String type) {
            start = xs.size();
            names.add(name);
            types.add(type);
        }

        private void end() {
            if (names.size() > ranges.size()) {
                ranges.add(new int[] {start, xs.size()});
            }
        }

        private List<Geometry> geometry() {
            List<Geometry> result = new ArrayList<>(names.size());
            for (int index = 0; index < names.size(); index++) {
                int[] range = ranges.get(index);
                int count = range[1] - range[0];
                if (count <= 0) {
                    continue;
                }
                double[] gx = new double[count];
                double[] gy = new double[count];
                double[] gz = new double[count];
                for (int offset = 0; offset < count; offset++) {
                    gx[offset] = xs.get(range[0] + offset);
                    gy[offset] = ys.get(range[0] + offset);
                    gz[offset] = zs.get(range[0] + offset);
                }
                result.add(new Geometry(names.get(index), types.get(index), gx, gy, gz, count));
            }
            return result;
        }

        private Bounds whole() {
            return new Bounds(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }

    private record Bounds(double minX, double minY, double minZ,
                          double maxX, double maxY, double maxZ) {
        private double width() {
            return maxX - minX;
        }

        private double height() {
            return maxY - minY;
        }

        private double length() {
            return maxZ - minZ;
        }

        private double centerX() {
            return (minX + maxX) * 0.5;
        }

        private double centerY() {
            return (minY + maxY) * 0.5;
        }

        private double centerZ() {
            return (minZ + maxZ) * 0.5;
        }

        private Bounds union(Bounds other) {
            return new Bounds(Math.min(minX, other.minX), Math.min(minY, other.minY),
                    Math.min(minZ, other.minZ), Math.max(maxX, other.maxX),
                    Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
        }
    }

    private record Vec3(double x, double y, double z) {
        private static Vec3 from(Object value) {
            if (!(value instanceof List<?> list) || list.size() < 3) {
                return new Vec3(0, 0, 0);
            }
            return new Vec3(number(list.get(0), 0.0), number(list.get(1), 0.0),
                    number(list.get(2), 0.0));
        }

        private Vec3 scale(double factor) {
            return new Vec3(x * factor, y * factor, z * factor);
        }
    }

    /** 3x3 rotation matrix over doubles. */
    private record Mat3(double m00, double m01, double m02,
                        double m10, double m11, double m12,
                        double m20, double m21, double m22) {
        private static final Mat3 IDENTITY = new Mat3(1, 0, 0, 0, 1, 0, 0, 0, 1);

        /** Matches {@code BbUtil.fromXYZ}: Rx(pitch) * Ry(yaw) * Rz(roll). */
        private static Mat3 fromBlockbenchDegrees(Object rotationValue) {
            Vec3 rotation = Vec3.from(rotationValue);
            double pitch = Math.toRadians(rotation.x);
            double yaw = Math.toRadians(rotation.y);
            double roll = Math.toRadians(rotation.z);
            double cx = Math.cos(pitch);
            double sx = Math.sin(pitch);
            double cy = Math.cos(yaw);
            double sy = Math.sin(yaw);
            double cz = Math.cos(roll);
            double sz = Math.sin(roll);
            return new Mat3(
                    cy * cz, -cy * sz, sy,
                    cx * sz + sx * sy * cz, cx * cz - sx * sy * sz, -sx * cy,
                    sx * sz - cx * sy * cz, sx * cz + cx * sy * sz, cx * cy);
        }

        private Vec3 apply(Vec3 value) {
            return new Vec3(
                    m00 * value.x + m01 * value.y + m02 * value.z,
                    m10 * value.x + m11 * value.y + m12 * value.z,
                    m20 * value.x + m21 * value.y + m22 * value.z);
        }

        private Mat3 multiply(Mat3 other) {
            return new Mat3(
                    m00 * other.m00 + m01 * other.m10 + m02 * other.m20,
                    m00 * other.m01 + m01 * other.m11 + m02 * other.m21,
                    m00 * other.m02 + m01 * other.m12 + m02 * other.m22,
                    m10 * other.m00 + m11 * other.m10 + m12 * other.m20,
                    m10 * other.m01 + m11 * other.m11 + m12 * other.m21,
                    m10 * other.m02 + m11 * other.m12 + m12 * other.m22,
                    m20 * other.m00 + m21 * other.m10 + m22 * other.m20,
                    m20 * other.m01 + m21 * other.m11 + m22 * other.m21,
                    m20 * other.m02 + m21 * other.m12 + m22 * other.m22);
        }
    }

    /** Affine matrix {@code M * v + t}. */
    private record Transform(Mat3 matrix, Vec3 translation) {
        private static final Transform IDENTITY = new Transform(Mat3.IDENTITY, new Vec3(0, 0, 0));

        private static Transform affine(Vec3 origin, Mat3 rotation) {
            return new Transform(rotation, origin);
        }

        /** {@code T(origin) * R * T(-origin)} for a bone pivot. */
        private static Transform pivot(Vec3 origin, Mat3 rotation) {
            Vec3 rotatedOrigin = rotation.apply(origin);
            return new Transform(rotation, new Vec3(
                    origin.x - rotatedOrigin.x, origin.y - rotatedOrigin.y,
                    origin.z - rotatedOrigin.z));
        }

        private Vec3 apply(Vec3 value) {
            Vec3 rotated = matrix.apply(value);
            return new Vec3(rotated.x + translation.x, rotated.y + translation.y,
                    rotated.z + translation.z);
        }

        private Transform multiply(Transform other) {
            Vec3 offset = apply(other.translation);
            return new Transform(matrix.multiply(other.matrix), offset);
        }
    }
}
