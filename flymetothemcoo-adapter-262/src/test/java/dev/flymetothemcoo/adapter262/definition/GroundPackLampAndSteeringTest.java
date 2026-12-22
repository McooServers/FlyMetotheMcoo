package dev.flymetothemcoo.adapter262.definition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBAnimator;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBAnimation;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBAnimationVariables;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBBone;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBFace;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBFaceContainer;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBModel;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BBObject;
import dev.flymetothemcoo.adapter262.client.render.bbmodel.BbUtil;
import dev.flymetothemcoo.core.pack.PackAssetRef;
import dev.flymetothemcoo.core.pack.PackReloadPlanner.EntryResult;
import dev.flymetothemcoo.core.render.LightDefinition;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * P6-5 batch 11 issue 2/3: every lamp anchor must land on the authored lens geometry, and a
 * tilted steering wheel must spin in its own disc plane through a two-layer bone rig.
 *
 * <p>The light renderer invokes {@code onBone} with the pose origin at the bone origin, so a
 * component position is bone-local. This test reconstructs the exact static bone matrix from the
 * packed model and compares {@code bone * pos} with the lamp lens centres measured from the cube
 * geometry (x/y/z in unscaled model blocks). The steering test evaluates the shipped
 * {@code ground_drive} animator at five steering values and asserts the disc normal is invariant.
 * </p>
 */
class GroundPackLampAndSteeringTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("GroundPackLampAndSteeringTest");
    /**
     * Logical pack names. Each one is resolved to the newest {@code <name>_v<version>.zip} so a
     * future version bump cannot silently skip the lamp/steering regressions.
     */
    private static final Map<String, String> ARCHIVES = new LinkedHashMap<>();

    static {
        ARCHIVES.put("福特野马65", "ford_mustang_65:mustang_65");
        ARCHIVES.put("福特野马65赛道版", "ford_mustang_65_race:mustang_65_race");
        ARCHIVES.put("侏罗纪公园吉普", "jurassic_park_jeep:jurassic_park_jeep");
    }

    @Test
    void lampAnchorsMatchTheAuthoredLampGeometry() {
        Map<String, LoadedPack> packs = loadPacks();
        for (String archive : ARCHIVES.keySet()) {
            LoadedPack pack = packs.get(archive);
            BBModel model = parseModel(pack);
            LightDefinition.Result lights = LightDefinition.parse(new String(
                    asset(pack, PackAssetRef.KIND_LIGHTS), StandardCharsets.UTF_8));
            for (LightDefinition light : lights.lights()) {
                String variable = light.brightnessAnimations().isEmpty()
                        ? "" : light.brightnessAnimations().get(0).variable();
                Matrix4f bone = findBoneMatrix(model, light.objectName());
                assertNotNull(bone, () -> archive + " light bone not found: " + light.objectName());
                List<Vector3f> worlds = new ArrayList<>();
                for (LightDefinition.BlendableComponent component
                        : light.blendableComponents()) {
                    Vector3f world = new Vector3f(component.pos());
                    bone.transformPosition(world);
                    worlds.add(world);
                }
                // The local z of a tail lamp is positive because its bone origin is behind the
                // body; classify front/rear from the reconstructed world coordinate instead.
                boolean front = worlds.get(0).z() > 0.0f;
                List<float[]> expected = expectedLamps(archive, variable, front);
                assertEquals(expected.size(), worlds.size(),
                        () -> archive + " " + variable + " component count");
                for (Vector3f world : worlds) {
                    float best = Float.MAX_VALUE;
                    for (float[] target : expected) {
                        float dx = world.x - target[0];
                        float dy = world.y - target[1];
                        float dz = world.z - target[2];
                        best = Math.min(best, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
                    }
                    final float missing = best;
                    assertTrue(missing < 0.05f, () -> archive + " " + variable
                            + " lamp at " + world + " misses the authored lens by " + missing);
                }
            }
        }
    }

    @Test
    void steeringWheelSpinsInItsDiscPlaneAndFollowsTheLeftPositiveConvention() {
        Map<String, LoadedPack> packs = loadPacks();
        for (String archive : ARCHIVES.keySet()) {
            LoadedPack pack = packs.get(archive);
            BBModel model = parseModel(pack);
            BBAnimation animation = model.findAnimation("ground_drive");
            assertNotNull(animation);
            List<BBBone> columns = new ArrayList<>();
            for (BBObject object : model.objectsByName.values()) {
                if (object instanceof BBBone bone && bone.name.endsWith("_column")) {
                    columns.add(bone);
                }
            }
            assertFalse(columns.isEmpty(), () -> archive + " has no steering column");
            for (BBBone column : columns) {
                BBBone pivot = column.children.stream()
                        .filter(BBBone.class::isInstance)
                        .map(BBBone.class::cast)
                        .findFirst().orElse(null);
                assertNotNull(pivot, () -> archive + " column has no pivot child");
                assertTrue(column.rotation.lengthSquared() > 1.0E-6f,
                        () -> archive + " " + column.name + " must keep the authored tilt");
                // The pivot may keep a sub-2-degree inverse alignment, but the animated axis must
                // still be the fitted disc normal (the rest pose is unchanged by the column).
                assertTrue(pivot.rotation.lengthSquared() < 0.01f,
                        () -> archive + " " + pivot.name + " static alignment is too large");
                BBAnimator animator = animation.findAnimator(pivot.uuid, pivot.name, true);
                assertNotNull(animator, () -> archive + " missing steering animator");

                List<Vector3f> rest = collectSteeringVertices(model, pivot,
                        animator, animation, 0f);
                assertFalse(rest.isEmpty(), () -> archive + " steering wheel has no vertices");
                Vector3f restNormal = planeNormal(rest);
                int[] triangle = pickTriangle(rest);
                Vector3f restTriangle = triangleNormal(rest, triangle);
                if (restNormal.dot(restTriangle) < 0f) {
                    restNormal.negate();
                }
                int topIndex = highestIndex(rest);

                for (float steer : new float[] {-1f, -0.5f, 0f, 0.5f, 1f}) {
                    List<Vector3f> vertices = collectSteeringVertices(model, pivot,
                            animator, animation, steer);
                    Vector3f normal = planeNormal(vertices);
                    Vector3f triangleNormal = triangleNormal(vertices, triangle);
                    if (normal.dot(triangleNormal) < 0f) {
                        normal.negate();
                    }
                    final float angle = steer;
                    assertTrue(normal.dot(restNormal) > 0.999f,
                            () -> archive + " disc normal moved at steer=" + angle
                                    + " dot=" + normal.dot(restNormal));
                    assertTrue(Math.abs(normal.z()) > Math.abs(normal.x()) + 0.05f,
                            () -> archive + " disc turned sideways at steer=" + angle
                                    + " normal=" + normal);
                    Vector3f center = centroid(vertices);
                    Vector3f top = new Vector3f(vertices.get(topIndex)).sub(center);
                    if (steer > 0.99f) {
                        assertTrue(top.x() > 0.02f,
                                () -> archive + " +1 must turn the top left (+X), top=" + top);
                    }
                    if (steer < -0.99f) {
                        assertTrue(top.x() < -0.02f,
                                () -> archive + " -1 must turn the top right (-X), top=" + top);
                    }
                }
                BBAnimationVariables.set("steering_wheel", 0f);
            }
        }
    }

    private static List<Vector3f> collectSteeringVertices(BBModel model, BBBone pivot,
                                                           BBAnimator animator,
                                                           BBAnimation animation, float steer) {
        List<Vector3f> vertices = new ArrayList<>();
        BBAnimationVariables.set("steering_wheel", steer);
        for (BBObject root : model.root) {
            collectObject(root, new Matrix4f(), false, pivot, animator, animation, vertices);
        }
        return vertices;
    }

    private static void collectObject(BBObject object, Matrix4f parent, boolean inside,
                                      BBBone pivot, BBAnimator animator, BBAnimation animation,
                                      List<Vector3f> out) {
        Matrix4f local = new Matrix4f(parent).translate(object.origin);
        if (object == pivot && animator != null) {
            Vector3f rotation = animator.sample(animation, BBAnimator.Channel.ROTATION, 0f);
            rotation.mul((float) (Math.PI / 180.0));
            local.rotate(BbUtil.fromXYZ(rotation));
        }
        local.rotate(BbUtil.fromXYZ(object.rotation));
        boolean nowInside = inside || object == pivot;
        if (object instanceof BBBone bone) {
            Matrix4f childParent = new Matrix4f(local)
                    .translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
            for (BBObject child : bone.children) {
                collectObject(child, childParent, nowInside, pivot, animator, animation, out);
            }
        } else if (object instanceof BBFaceContainer container && nowInside) {
            for (BBFace face : container.getFaces()) {
                for (BBFace.BBVertex vertex : face.vertices) {
                    out.add(local.transformPosition(new Vector3f(vertex.x, vertex.y, vertex.z)));
                }
            }
        }
    }

    private static Vector3f centroid(List<Vector3f> points) {
        Vector3f center = new Vector3f();
        for (Vector3f point : points) {
            center.add(point);
        }
        return center.mul(1f / Math.max(1, points.size()));
    }

    private static int highestIndex(List<Vector3f> points) {
        int best = 0;
        for (int index = 1; index < points.size(); index++) {
            if (points.get(index).y() > points.get(best).y()) {
                best = index;
            }
        }
        return best;
    }

    private static int[] pickTriangle(List<Vector3f> points) {
        for (int first = 0; first < points.size(); first++) {
            for (int second = first + 1; second < points.size(); second++) {
                for (int third = second + 1; third < points.size(); third++) {
                    if (triangleNormal(points, new int[] {first, second, third})
                            .lengthSquared() > 1.0E-8f) {
                        return new int[] {first, second, third};
                    }
                }
            }
        }
        throw new AssertionError("steering wheel has no non-degenerate triangle");
    }

    private static Vector3f triangleNormal(List<Vector3f> points, int[] triangle) {
        Vector3f first = points.get(triangle[0]);
        Vector3f second = points.get(triangle[1]);
        Vector3f third = points.get(triangle[2]);
        return new Vector3f(second).sub(first).cross(new Vector3f(third).sub(first)).normalize();
    }

    /**
     * Smallest-eigenvalue covariance normal (PCA). AABB extents are not enough: the Mustang's
     * ten 90-degree Y-rotated spokes and the Jeep's tilted tube both have an in-plane axis that
     * is thinner than the true disc normal in an unrotated AABB.
     */
    private static Vector3f planeNormal(List<Vector3f> points) {
        Vector3f mean = centroid(points);
        double[][] matrix = new double[3][3];
        for (Vector3f point : points) {
            double x = point.x() - mean.x();
            double y = point.y() - mean.y();
            double z = point.z() - mean.z();
            matrix[0][0] += x * x;
            matrix[0][1] += x * y;
            matrix[0][2] += x * z;
            matrix[1][1] += y * y;
            matrix[1][2] += y * z;
            matrix[2][2] += z * z;
        }
        matrix[1][0] = matrix[0][1];
        matrix[2][0] = matrix[0][2];
        matrix[2][1] = matrix[1][2];
        double[][] vectors = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
        for (int iteration = 0; iteration < 32; iteration++) {
            int row = 0;
            int column = 1;
            double largest = Math.abs(matrix[0][1]);
            if (Math.abs(matrix[0][2]) > largest) {
                row = 0;
                column = 2;
                largest = Math.abs(matrix[0][2]);
            }
            if (Math.abs(matrix[1][2]) > largest) {
                row = 1;
                column = 2;
                largest = Math.abs(matrix[1][2]);
            }
            if (largest < 1.0E-12) {
                break;
            }
            double angle = 0.5 * Math.atan2(2.0 * matrix[row][column],
                    matrix[column][column] - matrix[row][row]);
            double cosine = Math.cos(angle);
            double sine = Math.sin(angle);
            for (int index = 0; index < 3; index++) {
                double left = matrix[index][row];
                double right = matrix[index][column];
                matrix[index][row] = cosine * left - sine * right;
                matrix[index][column] = sine * left + cosine * right;
            }
            for (int index = 0; index < 3; index++) {
                double left = matrix[row][index];
                double right = matrix[column][index];
                matrix[row][index] = cosine * left - sine * right;
                matrix[column][index] = sine * left + cosine * right;
            }
            for (int index = 0; index < 3; index++) {
                double left = vectors[index][row];
                double right = vectors[index][column];
                vectors[index][row] = cosine * left - sine * right;
                vectors[index][column] = sine * left + cosine * right;
            }
        }
        int smallest = 0;
        for (int index = 1; index < 3; index++) {
            if (matrix[index][index] < matrix[smallest][smallest]) {
                smallest = index;
            }
        }
        return new Vector3f((float) vectors[0][smallest], (float) vectors[1][smallest],
                (float) vectors[2][smallest]).normalize();
    }

    @Test
    void packedGroundModelsTouchTheGroundWithAGripTrim() {
        Map<String, LoadedPack> packs = loadPacks();
        for (String archive : ARCHIVES.keySet()) {
            LoadedPack pack = packs.get(archive);
            float trim = pack.definition().model().originOffset().y();
            assertEquals(-0.02f, trim, 1.0E-6f,
                    () -> archive + " must keep the authored ground-contact trim");
            BBModel model = parseModel(pack);
            assertEquals(0.0f, model.minY, 0.002f,
                    () -> archive + " wheel/visual contact plane must sit on model y=0");
            float renderedBottom = model.minY + trim;
            assertTrue(renderedBottom >= -0.03f && renderedBottom <= 0.0f,
                    () -> archive + " rendered bottom " + renderedBottom
                            + " must stay within a 0.02 grip sink");
        }
    }

    /**
     * Lens centres measured from the prepared models. Batch 14 moves the Jeep reverse lamps to
     * the lower outer corners of the beige rear bumper and reuses the old upper amber lens as
     * the rear indicator; both Mustangs gain amber indicators on the outer tail bar and below
     * the front headlights. Left is +X, right is -X (the vehicle front faces +Z).
     */
    private static List<float[]> expectedLamps(String archive, String variable, boolean front) {
        List<float[]> lamps = new ArrayList<>();
        if ("headlight".equals(variable) && front) {
            if (archive.contains("吉普")) {
                lamps.add(new float[] {-0.438f, 0.347f, 1.17f});
                lamps.add(new float[] {0.438f, 0.347f, 1.17f});
            } else if (archive.contains("赛道")) {
                lamps.add(new float[] {-0.844f, 0.656f, 2.44f});
                lamps.add(new float[] {0.844f, 0.656f, 2.44f});
            } else {
                lamps.add(new float[] {-0.844f, 0.719f, 2.46f});
                lamps.add(new float[] {0.844f, 0.719f, 2.46f});
            }
        } else if ("turn_left_light".equals(variable)) {
            if (front) {
                lamps.add(archive.contains("吉普")
                        ? new float[] {0.47f, 0.30f, 1.225f}
                        : archive.contains("赛道")
                                ? new float[] {0.84f, 0.50f, 2.46f}
                                : new float[] {0.84f, 0.50f, 2.47f});
            } else {
                lamps.add(archive.contains("吉普")
                        ? new float[] {0.389f, 0.692f, -1.142f}
                        : archive.contains("赛道")
                                ? new float[] {0.875f, 0.812f, -2.44f}
                                : new float[] {0.875f, 0.875f, -2.42f});
            }
        } else if ("turn_right_light".equals(variable)) {
            if (front) {
                lamps.add(archive.contains("吉普")
                        ? new float[] {-0.47f, 0.30f, 1.225f}
                        : archive.contains("赛道")
                                ? new float[] {-0.84f, 0.50f, 2.46f}
                                : new float[] {-0.84f, 0.50f, 2.47f});
            } else {
                lamps.add(archive.contains("吉普")
                        ? new float[] {-0.389f, 0.692f, -1.142f}
                        : archive.contains("赛道")
                                ? new float[] {-0.875f, 0.812f, -2.44f}
                                : new float[] {-0.875f, 0.875f, -2.42f});
            }
        } else if (archive.contains("吉普")) {
            if ("reverse_light".equals(variable)) {
                lamps.add(new float[] {-0.44f, 0.30f, -1.14f});
                lamps.add(new float[] {0.44f, 0.30f, -1.14f});
            } else {
                lamps.add(new float[] {-0.389f, 0.570f, -1.142f});
                lamps.add(new float[] {0.389f, 0.570f, -1.142f});
            }
        } else if (archive.contains("赛道")) {
            if ("reverse_light".equals(variable)) {
                lamps.add(new float[] {-0.50f, 0.812f, -2.396f});
                lamps.add(new float[] {0.50f, 0.812f, -2.396f});
            } else {
                lamps.add(new float[] {-0.75f, 0.812f, -2.365f});
                lamps.add(new float[] {0.75f, 0.812f, -2.365f});
            }
        } else {
            if ("reverse_light".equals(variable)) {
                lamps.add(new float[] {-0.50f, 0.875f, -2.375f});
                lamps.add(new float[] {0.50f, 0.875f, -2.375f});
            } else {
                lamps.add(new float[] {-0.75f, 0.875f, -2.344f});
                lamps.add(new float[] {0.75f, 0.875f, -2.344f});
            }
        }
        return lamps;
    }

    /**
     * Batch 14 swaps the Jeep tail stack again: the upper amber lens becomes the rear indicator
     * and the white reverse lamps move to the outer lower corners of the beige bumper
     * (x=+/-0.44, y=0.30, z=-1.14 on the z=-1.125 tail face).
     */
    @Test
    void jeepSignalsUseTheUpperAmberLensAndBumperCornerReverseLamps() {
        LoadedPack pack = loadPacks().get("侏罗纪公园吉普");
        BBModel model = parseModel(pack);
        LightDefinition.Result lights = LightDefinition.parse(new String(
                asset(pack, PackAssetRef.KIND_LIGHTS), StandardCharsets.UTF_8));
        List<Vector3f> brake = worldLampPositions(model, lights, "brake_light");
        List<Vector3f> reverse = worldLampPositions(model, lights, "reverse_light");
        List<Vector3f> leftRear = rearLampPositions(model, lights, "turn_left_light");
        List<Vector3f> rightRear = rearLampPositions(model, lights, "turn_right_light");
        assertEquals(2, brake.size());
        assertEquals(2, reverse.size());
        assertEquals(1, leftRear.size());
        assertEquals(1, rightRear.size());
        for (Vector3f white : reverse) {
            assertTrue(Math.abs(white.x()) >= 0.40f && Math.abs(white.x()) <= 0.48f,
                    "reverse lamp must sit at the bumper outer corner, x=" + white.x());
            assertTrue(white.y() >= 0.28f && white.y() <= 0.33f,
                    "reverse lamp must sit on the bumper bottom edge, y=" + white.y());
            assertTrue(white.z() <= -1.12f && white.z() >= -1.16f,
                    "reverse lamp must sit on the rear bumper face, z=" + white.z());
            assertTrue(brake.get(0).y() - white.y() > 0.20f,
                    "reverse lamp must be clearly below the red tail lens");
        }
        assertEquals(0.692f, leftRear.get(0).y(), 1.0E-3f,
                "the upper amber lens is now the left indicator");
        assertEquals(-1.142f, leftRear.get(0).z(), 1.0E-3f);
        assertTrue(leftRear.get(0).x() > 0.30f, "left indicator must stay on +X");
        assertTrue(rightRear.get(0).x() < -0.30f, "right indicator must stay on -X");
    }

    /** Left indicators are always +X and right ones -X, front and rear, for all three packs. */
    @Test
    void turnSignalsKeepLeftPositiveXAndRightNegativeX() {
        Map<String, LoadedPack> packs = loadPacks();
        for (String archive : ARCHIVES.keySet()) {
            LoadedPack pack = packs.get(archive);
            BBModel model = parseModel(pack);
            LightDefinition.Result lights = LightDefinition.parse(new String(
                    asset(pack, PackAssetRef.KIND_LIGHTS), StandardCharsets.UTF_8));
            List<Vector3f> left = worldLampPositions(model, lights, "turn_left_light");
            List<Vector3f> right = worldLampPositions(model, lights, "turn_right_light");
            assertEquals(2, left.size(), () -> archive + " needs front and rear left indicators");
            assertEquals(2, right.size(), () -> archive + " needs front and rear right indicators");
            for (Vector3f lamp : left) {
                assertTrue(lamp.x() > 0f, () -> archive + " left indicator must be +X: " + lamp);
            }
            for (Vector3f lamp : right) {
                assertTrue(lamp.x() < 0f, () -> archive + " right indicator must be -X: " + lamp);
            }
        }
    }

    private static List<Vector3f> rearLampPositions(BBModel model, LightDefinition.Result lights,
                                                    String variable) {
        List<Vector3f> rear = new ArrayList<>();
        for (Vector3f world : worldLampPositions(model, lights, variable)) {
            if (world.z() < 0f) {
                rear.add(world);
            }
        }
        return rear;
    }

    private static List<Vector3f> worldLampPositions(BBModel model, LightDefinition.Result lights,
                                                      String variable) {
        List<Vector3f> worlds = new ArrayList<>();
        for (LightDefinition light : lights.lights()) {
            String bound = light.brightnessAnimations().isEmpty()
                    ? "" : light.brightnessAnimations().get(0).variable();
            if (!variable.equals(bound)) {
                continue;
            }
            Matrix4f bone = findBoneMatrix(model, light.objectName());
            assertNotNull(bone, "light bone not found: " + light.objectName());
            for (LightDefinition.BlendableComponent component : light.blendableComponents()) {
                Vector3f world = new Vector3f(component.pos());
                bone.transformPosition(world);
                worlds.add(world);
            }
        }
        return worlds;
    }

    private static Matrix4f findBoneMatrix(BBModel model, String name) {
        for (BBObject object : model.root) {
            Matrix4f found = findBoneMatrix(object, new Matrix4f(), name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Matrix4f findBoneMatrix(BBObject object, Matrix4f parent, String name) {
        Matrix4f local = new Matrix4f(parent).translate(object.origin)
                .rotate(BbUtil.fromXYZ(object.rotation));
        if (object instanceof BBBone bone) {
            if (name.equalsIgnoreCase(bone.name)) {
                return local;
            }
            Matrix4f child = new Matrix4f(local)
                    .translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
            for (BBObject candidate : bone.children) {
                Matrix4f found = findBoneMatrix(candidate, child, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static Map<String, LoadedPack> loadPacks() {
        Path packsDir = findPacksDir();
        assumeTrue(Files.isDirectory(packsDir), "user-local 载具包/ directory is not present");
        Map<String, LoadedPack> packs = new LinkedHashMap<>();
        for (String logicalName : ARCHIVES.keySet()) {
            Path archive = resolveLatestPack(packsDir, logicalName);
            assertNotNull(archive,
                    () -> "no " + logicalName + "_v<version>.zip under " + packsDir);
            EntryResult<LoadedPack> result = PackZipLoader.loadZip(archive, LOGGER);
            assertTrue(result.succeeded(),
                    () -> archive.getFileName() + " failed: " + result.error());
            assertNotNull(result.value());
            packs.put(logicalName, result.value());
        }
        return packs;
    }

    /** Resolves the highest {@code <logicalName>_v<version>.zip}; null when none exists. */
    private static Path resolveLatestPack(Path packsDir, String logicalName) {
        Pattern pattern = Pattern.compile(
                "^" + Pattern.quote(logicalName) + "_v([0-9]+(?:\\.[0-9]+)*)\\.zip$");
        Path latest = null;
        String latestVersion = null;
        for (Path archive : listPackArchives(packsDir)) {
            Matcher matcher = pattern.matcher(archive.getFileName().toString());
            if (!matcher.matches()) {
                continue;
            }
            String version = matcher.group(1);
            if (latest == null || compareVersions(version, latestVersion) > 0) {
                latest = archive;
                latestVersion = version;
            }
        }
        return latest;
    }

    private static List<Path> listPackArchives(Path packsDir) {
        try (Stream<Path> stream = Files.list(packsDir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)
                            .endsWith(".zip"))
                    .sorted()
                    .toList();
        } catch (IOException exception) {
            throw new UncheckedIOException("cannot list " + packsDir, exception);
        }
    }

    private static int compareVersions(String left, String right) {
        String[] leftParts = left.split("\\.");
        String[] rightParts = right.split("\\.");
        int length = Math.max(leftParts.length, rightParts.length);
        for (int index = 0; index < length; index++) {
            int leftValue = index < leftParts.length ? Integer.parseInt(leftParts[index]) : 0;
            int rightValue = index < rightParts.length ? Integer.parseInt(rightParts[index]) : 0;
            if (leftValue != rightValue) {
                return Integer.compare(leftValue, rightValue);
            }
        }
        return 0;
    }

    private static Path findPacksDir() {
        Path cwd = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path direct = cwd.resolve("载具包");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        return cwd.resolve("..").resolve("载具包").normalize();
    }

    private static byte[] asset(LoadedPack pack, String kind) {
        return pack.assets().stream()
                .filter(asset -> kind.equals(asset.ref().kind()))
                .map(LoadedPack.PackAssetData::bytes)
                .findFirst()
                .orElseThrow(() -> new AssertionError("missing asset kind " + kind + " in "
                        + pack.sourceKey()));
    }

    private static BBModel parseModel(LoadedPack pack) {
        JsonObject root = JsonParser.parseString(new String(
                asset(pack, PackAssetRef.KIND_MODEL), StandardCharsets.UTF_8)).getAsJsonObject();
        Identifier id = Identifier.fromNamespaceAndPath("test",
                pack.definition().id().replace(':', '_').replace('/', '_'));
        return new BBModel(root, id);
    }
}