package dev.flymetothemcoo.core.pack;

import dev.flymetothemcoo.core.VehicleType;
import dev.flymetothemcoo.core.ia.ModelConfig;
import dev.flymetothemcoo.core.physics.AirHitbox;
import dev.flymetothemcoo.core.physics.VehicleCollisionBox;
import java.util.ArrayList;
import java.util.BitSet;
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
 * compact fuselage core. Every authored triangle is projected analytically into dense X and Y
 * cross-sections: a section is retained only while its vertical thickness and continuous Z
 * coverage stay close to the central fuselage section. This rejects horizontal wings, wing roots,
 * tailplanes, engine nacelles, rotor/propeller discs, landing-gear struts and the isolated tip of
 * a tall vertical fin even when all of them are authored inside one large mesh. Compact hulls
 * (droplets, airships) keep their full rounded body because their section thickness never
 * collapses.</p>
 */
public final class BBModelCollisionExtractor {
    private static final int MAX_JSON_DEPTH = 64;
    private static final int MAX_ELEMENTS = 1024;
    private static final int MAX_GEOMETRY_POINTS = 600_000;
    private static final int MAX_TRIANGLES = 200_000;
    private static final double MODEL_UNITS_PER_BLOCK = 16.0;
    private static final int MAX_X_SECTIONS = 160;
    private static final int MAX_Y_SECTIONS = 160;
    private static final int MAX_Z_SECTIONS = 256;
    private static final int Y_HISTOGRAM_BINS = 64;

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
            ParsedModel parsed = parse(bbmodelJson, type == VehicleType.AIR);
            if (parsed.geometry.isEmpty()) {
                return fallback;
            }
            Bounds envelope = type == VehicleType.AIR
                    ? airCore(parsed.geometry, parsed.whole)
                    : type == VehicleType.GROUND
                    ? groundBody(parsed.whole) : parsed.whole;
            VehicleCollisionBox body = toVehicleBox(envelope, modelConfig);
            if (type != VehicleType.AIR) {
                return body;
            }
            // Retain the static roof for inverted ground contact without enlarging the
            // compact vehicle-pair collider or parsing the model again during flight.
            return new VehicleCollisionBox(body.centerX(), body.centerY(), body.centerZ(),
                    body.halfWidth(), body.halfHeight(), body.halfLength(),
                    roof(parsed, modelConfig));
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
            ParsedModel parsed = parse(bbmodelJson, false);
            if (parsed.geometry.isEmpty()) {
                return null;
            }
            return toVehicleBox(parsed.whole, modelConfig);
        } catch (StackOverflowError | RuntimeException failure) {
            return null;
        }
    }

    private static AirHitbox.Roof roof(ParsedModel model, ModelConfig config) {
        double scale = config == null ? 1 : config.scale();
        double yaw = config == null ? 0 : Math.toRadians(config.yawOffset());
        var origin = config == null ? null : config.originOffset();
        double top = model.whole.maxY * scale + (origin == null ? 0 : origin.y());
        if (!(top > 0 && top <= VehicleCollisionBox.MAX_CENTER_OFFSET)) return null;
        double cos = scale * Math.cos(yaw), sin = scale * Math.sin(yaw);
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (Geometry part : model.geometry) {
            if (part.bounds.maxY < model.whole.maxY - 1e-6) continue;
            for (int i = 0; i < part.count; i++) {
                if (part.ys[i] < model.whole.maxY - 1e-6) continue;
                double x = part.xs[i] * cos + part.zs[i] * sin + (origin == null ? 0 : origin.x());
                double z = part.zs[i] * cos - part.xs[i] * sin + (origin == null ? 0 : origin.z());
                if (!(Math.abs(x) <= VehicleCollisionBox.MAX_HALF_EXTENT
                        && Math.abs(z) <= VehicleCollisionBox.MAX_HALF_EXTENT)) continue;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
            }
        }
        return minX <= maxX ? new AirHitbox.Roof(minX, maxX, top, minZ, maxZ) : null;
    }

    private static Bounds groundBody(Bounds whole) {
        // A ground car's tyres are authored slightly below the feet (suspension trim); the
        // collision envelope starts at the entity feet so it never dips into the supporting block.
        return new Bounds(whole.minX, Math.max(0.0, whole.minY), whole.minZ,
                whole.maxX, whole.maxY, whole.maxZ);
    }

    /**
     * AIR strategy: continuous cross-section core extraction.
     *
     * <ol>
     *   <li>Rotor blades and propeller blur discs are discarded from their element envelopes.</li>
     *   <li>Triangles are clipped into dense X sections. Each section measures the 10%-90% vertical
     *       thickness and the longest continuous Z run. Starting at the fuselage axis, sections
     *       are expanded while both metrics stay above a fraction of the central section.</li>
     *   <li>Within that X band the same analysis runs along Y, so a tall vertical fin (short Z
     *       run at the tail) or a thin rotor mast is cut while the long fuselage remains.</li>
     *   <li>The final Z extent is taken only from geometry inside the surviving X/Y core.</li>
     * </ol>
     */
    private static Bounds airCore(List<Geometry> geometry, Bounds whole) {
        double width = whole.width();
        double height = whole.height();
        double length = whole.length();
        if (!(width > 0.0) || !(height > 0.0) || !(length > 0.0)) {
            return whole;
        }
        List<Geometry> core = new ArrayList<>(geometry.size());
        for (Geometry element : geometry) {
            if (element.triangleCount <= 0) {
                continue;
            }
            if (isRotorLike(element.bounds, whole) || isPropellerDisc(element.bounds, whole)) {
                continue;
            }
            core.add(element);
        }
        if (core.isEmpty()) {
            return whole;
        }

        double zSectionWidth = clampStep(length / 96.0, 0.10, 0.20);
        int zSections = sectionCount(length, zSectionWidth, 8, MAX_Z_SECTIONS);
        zSectionWidth = length / zSections;
        double xSectionWidth = clampStep(width / 96.0, 0.08, 0.25);
        int xSections = sectionCount(width, xSectionWidth, 8, MAX_X_SECTIONS);
        xSectionWidth = width / xSections;

        double[] xThickness = new double[xSections];
        double[] xCoverage = new double[xSections];
        int[] xSamples = new int[xSections];
        BitSet[] xZ = new BitSet[xSections];
        int[] yHistogram = new int[xSections * Y_HISTOGRAM_BINS];
        double yBucketHeight = height / Y_HISTOGRAM_BINS;
        double[] polygon = new double[30];
        double[] clipped = new double[30];
        double[] temp = new double[30];

        for (Geometry element : core) {
            for (int triangle = 0; triangle < element.triangleCount; triangle++) {
                int offset = triangle * 3;
                loadTriangle(element.triangleX, element.triangleY, element.triangleZ, offset, polygon);
                double minTriangleX = Math.min(polygon[0], Math.min(polygon[3], polygon[6]));
                double maxTriangleX = Math.max(polygon[0], Math.max(polygon[3], polygon[6]));
                int firstSection = sectionIndex(minTriangleX, whole.minX, xSectionWidth, xSections);
                int lastSection = sectionIndex(maxTriangleX, whole.minX, xSectionWidth, xSections);
                for (int section = firstSection; section <= lastSection; section++) {
                    double sectionMinX = whole.minX + section * xSectionWidth;
                    double sectionMaxX = sectionMinX + xSectionWidth;
                    int count = clipToRange(polygon, 3, 0, sectionMinX, sectionMaxX,
                            clipped, temp);
                    if (count < 3) {
                        continue;
                    }
                    xSamples[section] += count;
                    double zMin = Double.POSITIVE_INFINITY;
                    double zMax = Double.NEGATIVE_INFINITY;
                    for (int vertex = 0; vertex < count; vertex++) {
                        int base = vertex * 3;
                        double y = clipped[base + 1];
                        int yBucket = Math.max(0, Math.min(Y_HISTOGRAM_BINS - 1,
                                (int) ((y - whole.minY) / yBucketHeight)));
                        yHistogram[section * Y_HISTOGRAM_BINS + yBucket]++;
                        double z = clipped[base + 2];
                        zMin = Math.min(zMin, z);
                        zMax = Math.max(zMax, z);
                    }
                    if (xZ[section] == null) {
                        xZ[section] = new BitSet(zSections);
                    }
                    markZRange(xZ[section], zMin, zMax, whole.minZ, zSectionWidth, zSections);
                }
            }
        }

        for (int section = 0; section < xSections; section++) {
            if (xSamples[section] <= 0) {
                continue;
            }
            double low = histogramPercentile(yHistogram, section * Y_HISTOGRAM_BINS,
                    Y_HISTOGRAM_BINS, whole.minY, yBucketHeight, 0.10);
            double high = histogramPercentile(yHistogram, section * Y_HISTOGRAM_BINS,
                    Y_HISTOGRAM_BINS, whole.minY, yBucketHeight, 0.90);
            xThickness[section] = Math.max(0.0, high - low);
            xCoverage[section] = xZ[section] == null ? 0.0
                    : longestRun(xZ[section], zSections) * zSectionWidth;
        }

        int seed = centralSeed(xSamples, xCoverage, whole.minX, xSectionWidth, xSections,
                whole.centerX(), 0.12 * width);
        if (seed < 0) {
            return whole;
        }
        double seedThickness = Math.max(0.05, xThickness[seed]);
        double seedCoverage = Math.max(0.05, xCoverage[seed]);
        double minThickness = 0.10 * seedThickness;
        double minCoverage = 0.40 * seedCoverage;
        int low = seed;
        int misses = 0;
        for (int section = seed - 1; section >= 0; section--) {
            boolean valid = xSamples[section] > 0 && xThickness[section] >= minThickness
                    && xCoverage[section] >= minCoverage;
            if (valid) {
                low = section;
                misses = 0;
            } else if (++misses >= 2) {
                break;
            }
        }
        int high = seed;
        misses = 0;
        for (int section = seed + 1; section < xSections; section++) {
            boolean valid = xSamples[section] > 0 && xThickness[section] >= minThickness
                    && xCoverage[section] >= minCoverage;
            if (valid) {
                high = section;
                misses = 0;
            } else if (++misses >= 2) {
                break;
            }
        }
        double coreMinX = whole.minX + low * xSectionWidth;
        double coreMaxX = whole.minX + (high + 1) * xSectionWidth;
        if (coreMaxX - coreMinX >= 0.85 * width) {
            // A platelike authoring (e.g. a biplane frame) has an almost uniform thin section
            // across the full span, so thickness cannot separate wings from cabane. Keep a
            // central band twice as thick as the thickest central slice.
            double maxCentralThickness = 0.0;
            for (int section = 0; section < xSections; section++) {
                if (xSamples[section] <= 0) {
                    continue;
                }
                double center = whole.minX + (section + 0.5) * xSectionWidth;
                if (Math.abs(center - whole.centerX()) <= 0.12 * width) {
                    maxCentralThickness = Math.max(maxCentralThickness, xThickness[section]);
                }
            }
            double halfBand = Math.min(width * 0.44, Math.max(0.5, maxCentralThickness));
            coreMinX = Math.max(whole.minX, whole.centerX() - halfBand);
            coreMaxX = Math.min(whole.maxX, whole.centerX() + halfBand);
        }

        double ySectionWidth = clampStep(height / 64.0, 0.08, 0.20);
        int ySections = sectionCount(height, ySectionWidth, 8, MAX_Y_SECTIONS);
        ySectionWidth = height / ySections;
        BitSet[] yZ = new BitSet[ySections];
        int[] ySamples = new int[ySections];

        for (Geometry element : core) {
            for (int triangle = 0; triangle < element.triangleCount; triangle++) {
                int offset = triangle * 3;
                loadTriangle(element.triangleX, element.triangleY, element.triangleZ, offset, polygon);
                int count = clipToRange(polygon, 3, 0, coreMinX, coreMaxX, clipped, temp);
                if (count < 3) {
                    continue;
                }
                double minY = Double.POSITIVE_INFINITY;
                double maxY = Double.NEGATIVE_INFINITY;
                for (int vertex = 0; vertex < count; vertex++) {
                    double y = clipped[vertex * 3 + 1];
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
                int firstSection = sectionIndex(minY, whole.minY, ySectionWidth, ySections);
                int lastSection = sectionIndex(maxY, whole.minY, ySectionWidth, ySections);
                for (int section = firstSection; section <= lastSection; section++) {
                    double sectionMinY = whole.minY + section * ySectionWidth;
                    double sectionMaxY = sectionMinY + ySectionWidth;
                    int pieceCount = clipToRange(clipped, count, 1, sectionMinY, sectionMaxY,
                            polygon, temp);
                    if (pieceCount < 3) {
                        continue;
                    }
                    ySamples[section] += pieceCount;
                    double zMin = Double.POSITIVE_INFINITY;
                    double zMax = Double.NEGATIVE_INFINITY;
                    for (int vertex = 0; vertex < pieceCount; vertex++) {
                        double z = polygon[vertex * 3 + 2];
                        zMin = Math.min(zMin, z);
                        zMax = Math.max(zMax, z);
                    }
                    if (yZ[section] == null) {
                        yZ[section] = new BitSet(zSections);
                    }
                    markZRange(yZ[section], zMin, zMax, whole.minZ, zSectionWidth, zSections);
                }
            }
        }

        double[] yCoverage = new double[ySections];
        for (int section = 0; section < ySections; section++) {
            yCoverage[section] = yZ[section] == null ? 0.0
                    : longestRun(yZ[section], zSections) * zSectionWidth;
        }
        int ySeed = centralSeed(ySamples, yCoverage, whole.minY, ySectionWidth, ySections,
                whole.centerY(), 0.25 * height);
        if (ySeed < 0) {
            return whole;
        }
        double seedYCoverage = Math.max(0.05, yCoverage[ySeed]);
        // Exceptionally slender airliner fuselages keep a slightly wider vertical core because
        // the fixed passenger cabin occupies a larger fraction of the authored fin height.
        double minYCoverage = (length > 4.5 * height ? 0.18 : 0.20) * seedYCoverage;
        int yLow = ySeed;
        for (int section = ySeed - 1; section >= 0; section--) {
            if (ySamples[section] > 0 && yCoverage[section] >= minYCoverage) {
                yLow = section;
            } else {
                break;
            }
        }
        int yHigh = ySeed;
        for (int section = ySeed + 1; section < ySections; section++) {
            if (ySamples[section] > 0 && yCoverage[section] >= minYCoverage) {
                yHigh = section;
            } else {
                break;
            }
        }
        double coreMinY = whole.minY + yLow * ySectionWidth;
        double coreMaxY = whole.minY + (yHigh + 1) * ySectionWidth;

        double coreMinZ = Double.POSITIVE_INFINITY;
        double coreMaxZ = Double.NEGATIVE_INFINITY;
        for (Geometry element : core) {
            for (int triangle = 0; triangle < element.triangleCount; triangle++) {
                int offset = triangle * 3;
                loadTriangle(element.triangleX, element.triangleY, element.triangleZ, offset, polygon);
                int count = clipToRange(polygon, 3, 0, coreMinX, coreMaxX, clipped, temp);
                if (count < 3) {
                    continue;
                }
                count = clipAxis(clipped, count, 1, coreMinY, true, temp);
                if (count < 3) {
                    continue;
                }
                count = clipAxis(temp, count, 1, coreMaxY, false, polygon);
                for (int vertex = 0; vertex < count; vertex++) {
                    double z = polygon[vertex * 3 + 2];
                    coreMinZ = Math.min(coreMinZ, z);
                    coreMaxZ = Math.max(coreMaxZ, z);
                }
            }
        }
        if (!(coreMaxZ > coreMinZ)) {
            coreMinZ = whole.minZ;
            coreMaxZ = whole.maxZ;
        }
        if (coreMaxZ - coreMinZ < 0.60 * length) {
            // A short central cabane (e.g. a twin-boom bamboo hopper) must still cover its full
            // tail booms: when the strict core X/Y band only sees a stub, keep the authored Z
            // extent so the OBB never becomes a small box floating inside the visible airframe.
            coreMinZ = whole.minZ;
            coreMaxZ = whole.maxZ;
        }
        return new Bounds(coreMinX, coreMinY, coreMinZ, coreMaxX, coreMaxY, coreMaxZ);
    }

    private static void loadTriangle(double[] xs, double[] ys, double[] zs, int offset,
                                     double[] polygon) {
        polygon[0] = xs[offset];
        polygon[1] = ys[offset];
        polygon[2] = zs[offset];
        polygon[3] = xs[offset + 1];
        polygon[4] = ys[offset + 1];
        polygon[5] = zs[offset + 1];
        polygon[6] = xs[offset + 2];
        polygon[7] = ys[offset + 2];
        polygon[8] = zs[offset + 2];
        // triangleX/Y/Z are parallel per-vertex arrays (three entries per triangle).
    }

    private static int clipToRange(double[] source, int count, int axis,
                                   double min, double max, double[] destination, double[] temp) {
        int clipped = clipAxis(source, count, axis, min, true, temp);
        if (clipped < 3) {
            return 0;
        }
        return clipAxis(temp, clipped, axis, max, false, destination);
    }

    /**
     * Sutherland-Hodgman clipping of one flat XYZ polygon against an axis-aligned half-space.
     *
     * @return the number of vertices written to {@code out}
     */
    private static int clipAxis(double[] in, int inCount, int axis, double bound,
                                boolean keepGreater, double[] out) {
        if (inCount <= 0) {
            return 0;
        }
        int outCount = 0;
        int previousIndex = (inCount - 1) * 3;
        double previousValue = in[previousIndex + axis];
        boolean previousInside = keepGreater ? previousValue >= bound : previousValue <= bound;
        for (int vertex = 0; vertex < inCount; vertex++) {
            int currentIndex = vertex * 3;
            double currentValue = in[currentIndex + axis];
            boolean currentInside = keepGreater ? currentValue >= bound : currentValue <= bound;
            if (currentInside != previousInside) {
                double denominator = currentValue - previousValue;
                double t = Math.abs(denominator) < 1.0E-12
                        ? 0.0 : (bound - previousValue) / denominator;
                out[outCount++] = in[previousIndex] + (in[currentIndex] - in[previousIndex]) * t;
                out[outCount++] = in[previousIndex + 1]
                        + (in[currentIndex + 1] - in[previousIndex + 1]) * t;
                out[outCount++] = in[previousIndex + 2]
                        + (in[currentIndex + 2] - in[previousIndex + 2]) * t;
            }
            if (currentInside) {
                out[outCount++] = in[currentIndex];
                out[outCount++] = in[currentIndex + 1];
                out[outCount++] = in[currentIndex + 2];
            }
            previousIndex = currentIndex;
            previousValue = currentValue;
            previousInside = currentInside;
        }
        return outCount / 3;
    }

    private static void markZRange(BitSet coverage, double zMin, double zMax,
                                   double origin, double step, int sections) {
        int from = sectionIndex(zMin, origin, step, sections);
        int to = sectionIndex(zMax, origin, step, sections);
        if (from > to) {
            int swap = from;
            from = to;
            to = swap;
        }
        coverage.set(from, to + 1);
    }

    private static int longestRun(BitSet coverage, int sections) {
        int best = 0;
        int current = 0;
        for (int section = 0; section < sections; section++) {
            if (coverage.get(section)) {
                current++;
                best = Math.max(best, current);
            } else {
                current = 0;
            }
        }
        return best;
    }

    private static double histogramPercentile(int[] histogram, int offset, int bins,
                                              double origin, double bucketHeight, double fraction) {
        int total = 0;
        for (int index = 0; index < bins; index++) {
            total += histogram[offset + index];
        }
        if (total <= 0) {
            return origin;
        }
        int target = (int) Math.floor(fraction * (total - 1));
        int seen = 0;
        for (int index = 0; index < bins; index++) {
            seen += histogram[offset + index];
            if (seen > target) {
                return origin + (index + 0.5) * bucketHeight;
            }
        }
        return origin + bins * bucketHeight;
    }

    private static int centralSeed(int[] samples, double[] coverage, double origin,
                                   double step, int sections, double center, double tolerance) {
        int seed = -1;
        double bestCoverage = -1.0;
        double bestDistance = Double.MAX_VALUE;
        for (int section = 0; section < sections; section++) {
            if (samples[section] <= 0) {
                continue;
            }
            double sectionCenter = origin + (section + 0.5) * step;
            double distance = Math.abs(sectionCenter - center);
            if (distance <= tolerance
                    && (coverage[section] > bestCoverage
                    || (coverage[section] == bestCoverage && distance < bestDistance))) {
                seed = section;
                bestCoverage = coverage[section];
                bestDistance = distance;
            }
        }
        if (seed >= 0) {
            return seed;
        }
        for (int section = 0; section < sections; section++) {
            if (samples[section] > 0 && coverage[section] > bestCoverage) {
                seed = section;
                bestCoverage = coverage[section];
            }
        }
        return seed;
    }

    private static double clampStep(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int sectionCount(double length, double step, int min, int max) {
        int count = (int) Math.ceil(length / step);
        return Math.max(min, Math.min(max, count));
    }

    private static int sectionIndex(double value, double origin, double step, int sections) {
        int index = (int) ((value - origin) / step);
        return Math.max(0, Math.min(sections - 1, index));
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

    private static ParsedModel parse(String json, boolean detailed) {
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
            walkNode(node, identity, elements, groups, accumulator, visited, 0, detailed);
        }
        // Match BBModel.computeWorldBounds: an element absent from the outliner is still
        // conservative geometry (legacy exports relied on the previous inclusive fit).
        for (Element element : elements.values()) {
            if (!visited.contains(element.uuid)) {
                appendElement(element, identity, accumulator, detailed);
            }
        }
        return new ParsedModel(accumulator.geometry(), accumulator.whole());
    }

    private static void walkNode(Object node, Transform parent, Map<String, Element> elements,
                                 Map<String, Map<?, ?>> groups, PointAccumulator accumulator,
                                 Set<String> visited, int depth, boolean detailed) {
        if (depth > 128) {
            throw new IllegalArgumentException("BBMODEL_BONE_DEPTH_EXCEEDED");
        }
        if (node instanceof String uuid) {
            Element element = elements.get(uuid);
            if (element != null) {
                appendElement(element, parent, accumulator, detailed);
                visited.add(uuid);
                return;
            }
            Map<?, ?> group = groups.get(uuid);
            if (group != null) {
                walkBone(group, parent, elements, groups, accumulator, visited, depth + 1, detailed);
            }
            return;
        }
        if (!(node instanceof Map<?, ?> map)) {
            return;
        }
        String uuid = string(map.get("uuid"));
        Element element = uuid == null ? null : elements.get(uuid);
        if (element != null) {
            appendElement(element, parent, accumulator, detailed);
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
        walkBone(merged, parent, elements, groups, accumulator, visited, depth + 1, detailed);
    }

    private static void walkBone(Map<?, ?> bone, Transform parent,
                                 Map<String, Element> elements, Map<String, Map<?, ?>> groups,
                                 PointAccumulator accumulator, Set<String> visited,
                                 int depth, boolean detailed) {
        if (isFalse(bone.get("visibility"))) {
            return;
        }
        Vec3 origin = Vec3.from(bone.get("origin")).scale(1.0 / MODEL_UNITS_PER_BLOCK);
        Mat3 rotation = Mat3.fromBlockbenchDegrees(bone.get("rotation"));
        // Bone pivot: parent * translate(origin) * rotate * translate(-origin).
        Transform childTransform = parent.multiply(Transform.pivot(origin, rotation));
        for (Object child : optionalArray(bone.get("children"))) {
            walkNode(child, childTransform, elements, groups, accumulator, visited, depth + 1,
                    detailed);
        }
    }

    private static void appendElement(Element element, Transform parent,
                                      PointAccumulator accumulator, boolean detailed) {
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
                appendCube(json, local, origin, accumulator, detailed);
                return;
            }
            appendMesh(json, local, accumulator, detailed);
        } finally {
            accumulator.end();
        }
    }

    private static void appendCube(Map<?, ?> json, Transform local, Vec3 origin,
                                   PointAccumulator accumulator, boolean detailed) {
        Vec3 from = Vec3.from(json.get("from"));
        Vec3 to = Vec3.from(json.get("to"));
        double inflate = number(json.get("inflate"), 0.0);
        double minX = (Math.min(from.x, to.x) - inflate) / MODEL_UNITS_PER_BLOCK;
        double minY = (Math.min(from.y, to.y) - inflate) / MODEL_UNITS_PER_BLOCK;
        double minZ = (Math.min(from.z, to.z) - inflate) / MODEL_UNITS_PER_BLOCK;
        double maxX = (Math.max(from.x, to.x) + inflate) / MODEL_UNITS_PER_BLOCK;
        double maxY = (Math.max(from.y, to.y) + inflate) / MODEL_UNITS_PER_BLOCK;
        double maxZ = (Math.max(from.z, to.z) + inflate) / MODEL_UNITS_PER_BLOCK;
        Vec3[] corners = new Vec3[8];
        for (int corner = 0; corner < 8; corner++) {
            Vec3 point = new Vec3(
                    ((corner & 1) == 0 ? minX : maxX) - origin.x,
                    ((corner & 2) == 0 ? minY : maxY) - origin.y,
                    ((corner & 4) == 0 ? minZ : maxZ) - origin.z);
            corners[corner] = local.apply(point);
            accumulator.add(corners[corner]);
        }
        if (!detailed) {
            return;
        }
        // Twelve triangles covering all cube faces (corner bits: x=1, y=2, z=4).
        addTriangle(accumulator, corners, 0, 2, 6);
        addTriangle(accumulator, corners, 0, 6, 4);
        addTriangle(accumulator, corners, 1, 5, 7);
        addTriangle(accumulator, corners, 1, 7, 3);
        addTriangle(accumulator, corners, 0, 4, 5);
        addTriangle(accumulator, corners, 0, 5, 1);
        addTriangle(accumulator, corners, 2, 3, 7);
        addTriangle(accumulator, corners, 2, 7, 6);
        addTriangle(accumulator, corners, 0, 1, 3);
        addTriangle(accumulator, corners, 0, 3, 2);
        addTriangle(accumulator, corners, 4, 6, 7);
        addTriangle(accumulator, corners, 4, 7, 5);
    }

    private static void addTriangle(PointAccumulator accumulator, Vec3[] corners,
                                    int first, int second, int third) {
        accumulator.addTriangle(corners[first], corners[second], corners[third]);
    }

    private static void appendMesh(Map<?, ?> json, Transform local,
                                   PointAccumulator accumulator, boolean detailed) {
        Object verticesNode = json.get("vertices");
        if (!(verticesNode instanceof Map<?, ?> vertices)) {
            return;
        }
        Map<String, Vec3> points = new HashMap<>(vertices.size());
        for (Map.Entry<?, ?> entry : vertices.entrySet()) {
            if (!(entry.getKey() instanceof String identifier)
                    || !(entry.getValue() instanceof List<?> coordinates)
                    || coordinates.size() < 3) {
                continue;
            }
            Vec3 point = new Vec3(number(coordinates.get(0), 0.0) / MODEL_UNITS_PER_BLOCK,
                    number(coordinates.get(1), 0.0) / MODEL_UNITS_PER_BLOCK,
                    number(coordinates.get(2), 0.0) / MODEL_UNITS_PER_BLOCK);
            Vec3 transformed = local.apply(point);
            points.put(identifier, transformed);
            accumulator.add(transformed);
        }
        if (!detailed) {
            return;
        }
        Object facesNode = json.get("faces");
        if (!(facesNode instanceof Map<?, ?> faces)) {
            return;
        }
        for (Object faceNode : faces.values()) {
            if (!(faceNode instanceof Map<?, ?> face)
                    || !(face.get("vertices") instanceof List<?> identifiers)
                    || identifiers.size() < 3) {
                continue;
            }
            Vec3 first = null;
            Vec3 previous = null;
            for (Object rawIdentifier : identifiers) {
                if (!(rawIdentifier instanceof String identifier)) {
                    continue;
                }
                Vec3 current = points.get(identifier);
                if (current == null) {
                    continue;
                }
                if (first == null) {
                    first = current;
                    continue;
                }
                if (previous == null) {
                    previous = current;
                    continue;
                }
                accumulator.addTriangle(first, previous, current);
                previous = current;
            }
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

    /** Immutable element geometry in model block units, including AIR triangle data. */
    private static final class Geometry {
        private final String name;
        private final String type;
        private final double[] xs;
        private final double[] ys;
        private final double[] zs;
        private final int count;
        private final Bounds bounds;
        private final double[] triangleX;
        private final double[] triangleY;
        private final double[] triangleZ;
        private final int triangleCount;

        private Geometry(String name, String type, double[] xs, double[] ys, double[] zs,
                         int count, double[] triangleX, double[] triangleY,
                         double[] triangleZ, int triangleCount) {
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
            this.triangleX = triangleX;
            this.triangleY = triangleY;
            this.triangleZ = triangleZ;
            this.triangleCount = triangleCount;
        }
    }

    /** Accumulates element clouds and the global envelope without per-primitive boxing. */
    private static final class PointAccumulator {
        private final List<Double> xs = new ArrayList<>();
        private final List<Double> ys = new ArrayList<>();
        private final List<Double> zs = new ArrayList<>();
        private final List<Double> triangleXs = new ArrayList<>();
        private final List<Double> triangleYs = new ArrayList<>();
        private final List<Double> triangleZs = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        private final List<String> types = new ArrayList<>();
        private final List<int[]> ranges = new ArrayList<>();
        private final List<int[]> triangleRanges = new ArrayList<>();
        private int start;
        private int triangleStart;
        private int triangles;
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

        private void addTriangle(Vec3 first, Vec3 second, Vec3 third) {
            if (++triangles > MAX_TRIANGLES) {
                throw new IllegalArgumentException("BBMODEL_TRIANGLES_TOO_MANY");
            }
            triangleXs.add(first.x);
            triangleYs.add(first.y);
            triangleZs.add(first.z);
            triangleXs.add(second.x);
            triangleYs.add(second.y);
            triangleZs.add(second.z);
            triangleXs.add(third.x);
            triangleYs.add(third.y);
            triangleZs.add(third.z);
        }

        private void begin(String name, String type) {
            start = xs.size();
            triangleStart = triangleXs.size();
            names.add(name);
            types.add(type);
        }

        private void end() {
            if (names.size() > ranges.size()) {
                ranges.add(new int[] {start, xs.size()});
                triangleRanges.add(new int[] {triangleStart, triangleXs.size()});
            }
        }

        private List<Geometry> geometry() {
            List<Geometry> result = new ArrayList<>(names.size());
            for (int index = 0; index < names.size(); index++) {
                int[] range = ranges.get(index);
                int[] triangleRange = triangleRanges.get(index);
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
                int triangleValues = triangleRange[1] - triangleRange[0];
                int triangleCount = triangleValues / 3;
                double[] tx = new double[triangleValues];
                double[] ty = new double[triangleValues];
                double[] tz = new double[triangleValues];
                for (int offset = 0; offset < triangleValues; offset++) {
                    tx[offset] = triangleXs.get(triangleRange[0] + offset);
                    ty[offset] = triangleYs.get(triangleRange[0] + offset);
                    tz[offset] = triangleZs.get(triangleRange[0] + offset);
                }
                result.add(new Geometry(names.get(index), types.get(index), gx, gy, gz, count,
                        tx, ty, tz, triangleCount));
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
