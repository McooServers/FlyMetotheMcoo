package dev.flymetothemcoo.adapter262;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Upgrade guard for MC 26.x mixins and internal API access.
 *
 * <p>The test never initializes Minecraft classes: every {@code Class.forName} call uses
 * {@code initialize = false}. Only class metadata (methods/fields) is inspected, so headless unit
 * tests cannot trigger OpenGL or render-system static initializers.</p>
 */
class MixinUpgradeContractTest {
    private static final ClassLoader LOADER = MixinUpgradeContractTest.class.getClassLoader();
    private static final Path MAIN_MIXIN_DIR =
            Path.of("src/main/java/dev/flymetothemcoo/adapter262/mixin");
    private static final Path CLIENT_MIXIN_DIR =
            Path.of("src/client/java/dev/flymetothemcoo/adapter262/client/mixin");
    private static final Pattern INJECTION = Pattern.compile(
            "(?m)^\\s*@(Inject|Redirect|ModifyVariable|ModifyArgs|ModifyArg|Accessor)\\b");

    @Test
    void mixinJsonRegistersEverySourceClass() throws IOException {
        assertMixinRegistration("/flymetothemcoo.mixins.json", "mixins",
                "dev.flymetothemcoo.adapter262.mixin", MAIN_MIXIN_DIR);
        assertMixinRegistration("/flymetothemcoo.client.mixins.json", "client",
                "dev.flymetothemcoo.adapter262.client.mixin", CLIENT_MIXIN_DIR);
    }

    private static void assertMixinRegistration(String resource, String arrayKey,
                                                String packageName, Path sourceDir)
            throws IOException {
        JsonObject json = readJson(resource);
        assertEquals(packageName, json.get("package").getAsString());
        JsonArray array = json.getAsJsonArray(arrayKey);
        assertNotNull(array, resource + " missing array " + arrayKey);
        Set<String> registered = new LinkedHashSet<>();
        for (var element : array) {
            registered.add(element.getAsString());
        }
        Set<String> sources = sourceClasses(sourceDir);
        assertEquals(sources, registered,
                resource + " must register exactly the classes in " + sourceDir);
        for (String name : registered) {
            try {
                Class.forName(packageName + "." + name, false, LOADER);
            } catch (ClassNotFoundException exception) {
                fail(resource + " registers missing class " + name, exception);
            }
        }
    }

    private static JsonObject readJson(String resource) throws IOException {
        try (InputStream stream = MixinUpgradeContractTest.class.getResourceAsStream(resource)) {
            assertNotNull(stream, "missing resource " + resource);
            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    private static Set<String> sourceClasses(Path dir) throws IOException {
        assertTrue(Files.isDirectory(dir), "missing mixin source directory " + dir);
        Set<String> names = new LinkedHashSet<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(".java"))
                    .sorted()
                    .forEach(name -> names.add(name.substring(0, name.length() - 5)));
        }
        return names;
    }

    @Test
    void mixinInventoryMatchesDocumentedCounts() throws IOException {
        Set<String> allClasses = new LinkedHashSet<>(sourceClasses(MAIN_MIXIN_DIR));
        allClasses.addAll(sourceClasses(CLIENT_MIXIN_DIR));
        assertEquals(23, allClasses.size(), "expected 23 mixin classes");

        int injectionCount = 0;
        for (Path dir : List.of(MAIN_MIXIN_DIR, CLIENT_MIXIN_DIR)) {
            try (Stream<Path> files = Files.list(dir)) {
                for (Path file : files.filter(path -> path.getFileName().toString()
                        .endsWith(".java")).toList()) {
                    injectionCount += countInjections(
                            Files.readString(file, StandardCharsets.UTF_8));
                }
            }
        }
        assertEquals(36, injectionCount, "expected 36 mixin injection/accessor points");
    }

    private static int countInjections(String source) {
        Matcher matcher = INJECTION.matcher(source);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    @Test
    void highRiskMinecraftTargetsStillExist() {
        // Server/common mixins.
        assertMethod("net.minecraft.server.level.ChunkMap", "addEntity",
                "net.minecraft.world.entity.Entity");
        assertMethod("net.minecraft.world.entity.Entity", "getDimensions",
                "net.minecraft.world.entity.Pose");
        assertMethod("net.minecraft.world.entity.Entity", "makeBoundingBox",
                "net.minecraft.world.phys.Vec3");
        assertMethod("net.minecraft.world.entity.Entity", "positionRider",
                "net.minecraft.world.entity.Entity",
                "net.minecraft.world.entity.Entity$MoveFunction");
        assertMethod("net.minecraft.world.entity.Entity", "shouldRenderAtSqrDistance", "double");
        assertMethod("net.minecraft.world.entity.Entity", "moveOrInterpolateTo",
                "java.util.Optional", "java.util.Optional", "java.util.Optional");
        assertMethod("net.minecraft.world.entity.Entity", "move",
                "net.minecraft.world.entity.MoverType", "net.minecraft.world.phys.Vec3");
        assertMethod("net.minecraft.world.entity.Entity", "setOldPosAndRot");
        assertMethod("net.minecraft.world.entity.Entity", "setRot", "float", "float");
        assertField("net.minecraft.world.entity.Entity", "onGround", "boolean");
        assertMethod("net.minecraft.world.entity.LivingEntity", "getDimensions",
                "net.minecraft.world.entity.Pose");
        assertMethod("net.minecraft.world.entity.LivingEntity", "dismountVehicle",
                "net.minecraft.world.entity.Entity");
        assertMethod("net.minecraft.world.entity.LivingEntity", "stabAttack",
                "net.minecraft.world.entity.EquipmentSlot", "net.minecraft.world.entity.Entity",
                "float", "boolean", "boolean", "boolean");
        assertMethod("net.minecraft.world.entity.LivingEntity", "hurtServer",
                "net.minecraft.server.level.ServerLevel",
                "net.minecraft.world.damagesource.DamageSource", "float");
        assertMethod("net.minecraft.world.entity.vehicle.VehicleEntity", "hurtServer",
                "net.minecraft.server.level.ServerLevel",
                "net.minecraft.world.damagesource.DamageSource", "float");
        assertMethod("net.minecraft.world.entity.animal.happyghast.HappyGhast",
                "addPassenger", "net.minecraft.world.entity.Entity");
        assertMethod("net.minecraft.world.entity.animal.happyghast.HappyGhast",
                "removePassenger", "net.minecraft.world.entity.Entity");
        assertMethod("net.minecraft.world.entity.player.Player", "wantsToStopRiding");
        assertMethod("net.minecraft.world.entity.player.Player", "updatePlayerPose");

        // Client mixins.
        assertMethod("net.minecraft.client.Camera", "alignWithEntity", "float");
        assertMethod("net.minecraft.client.Camera", "getMaxZoom", "float");
        assertMethod("net.minecraft.client.Camera", "move", "float", "float", "float");
        assertMethod("net.minecraft.client.Camera", "update",
                "net.minecraft.client.DeltaTracker");
        assertMethod("net.minecraft.client.Camera", "getViewRotationMatrix",
                "org.joml.Matrix4f");
        assertMethod("net.minecraft.client.Camera", "createProjectionMatrixForCulling");
        assertMethod("net.minecraft.client.Camera", "calculateFov", "float");
        assertMethod("net.minecraft.client.Camera", "setRotation", "float", "float");
        assertMethod("net.minecraft.client.Camera", "setPosition", "double", "double", "double");
        assertMethod("net.minecraft.client.Camera", "isDetached");
        assertMethod("net.minecraft.client.Camera", "xRot");
        assertMethod("net.minecraft.client.Camera", "yRot");
        assertMethod("net.minecraft.client.Camera", "getCameraEntityPartialTicks",
                "net.minecraft.client.DeltaTracker");
        assertField("net.minecraft.client.Camera", "rotation", "org.joml.Quaternionf");
        assertField("net.minecraft.client.Camera", "forwards", "org.joml.Vector3f");
        assertField("net.minecraft.client.Camera", "up", "org.joml.Vector3f");
        assertField("net.minecraft.client.Camera", "left", "org.joml.Vector3f");
        assertField("net.minecraft.client.Camera", "matrixPropertiesDirty", "int");
        assertField("net.minecraft.client.Camera", "entity", "net.minecraft.world.entity.Entity");
        assertField("net.minecraft.client.Camera", "level", "net.minecraft.world.level.Level");
        assertField("net.minecraft.client.Camera", "position", "net.minecraft.world.phys.Vec3");
        assertField("net.minecraft.client.Camera", "cullFrustum",
                "net.minecraft.client.renderer.culling.Frustum");

        assertMethod("net.minecraft.client.renderer.GameRenderer", "renderLevel",
                "net.minecraft.client.DeltaTracker");
        assertMethod("net.minecraft.client.renderer.GameRenderer", "bobHurt",
                "net.minecraft.client.renderer.state.level.CameraRenderState",
                "com.mojang.blaze3d.vertex.PoseStack");

        assertMethod("net.minecraft.client.gui.Hud", "extractCrosshair",
                "net.minecraft.client.gui.GuiGraphicsExtractor",
                "net.minecraft.client.DeltaTracker");
        assertMethod("net.minecraft.client.gui.Hud", "setOverlayMessage",
                "net.minecraft.network.chat.Component", "boolean");

        assertMethod("net.minecraft.client.KeyMapping", "click",
                "com.mojang.blaze3d.platform.InputConstants$Key");
        assertMethod("net.minecraft.client.KeyMapping", "set",
                "com.mojang.blaze3d.platform.InputConstants$Key", "boolean");
        assertMethod("net.minecraft.client.KeyMapping", "forAllKeyMappings",
                "com.mojang.blaze3d.platform.InputConstants$Key", "java.util.function.Consumer");
        assertField("net.minecraft.client.KeyMapping", "clickCount", "int");

        assertMethod("net.minecraft.client.player.LocalPlayer", "getViewYRot", "float");
        assertMethod("net.minecraft.client.player.LocalPlayer", "isCrouching");
        assertMethod("net.minecraft.client.MouseHandler", "turnPlayer", "double");
        assertField("net.minecraft.client.MouseHandler", "accumulatedDX", "double");
        assertField("net.minecraft.client.MouseHandler", "accumulatedDY", "double");

        assertMethod("net.minecraft.client.renderer.entity.LivingEntityRenderer",
                "extractRenderState", "net.minecraft.world.entity.LivingEntity",
                "net.minecraft.client.renderer.entity.state.LivingEntityRenderState", "float");
        assertMethod("net.minecraft.client.renderer.entity.LivingEntityRenderer",
                "setupRotations",
                "net.minecraft.client.renderer.entity.state.LivingEntityRenderState",
                "com.mojang.blaze3d.vertex.PoseStack", "float", "float");
    }

    @Test
    void guiRenderStateReflectionPointsExist() throws ReflectiveOperationException {
        Class<?> extractor = load("net.minecraft.client.gui.GuiGraphicsExtractor");
        Field renderState = extractor.getDeclaredField("guiRenderState");
        assertEquals("net.minecraft.client.renderer.state.gui.GuiRenderState",
                renderState.getType().getName());
        Field scissorStack = extractor.getDeclaredField("scissorStack");
        Method peek = scissorStack.getType().getMethod("peek");
        assertEquals("net.minecraft.client.gui.navigation.ScreenRectangle",
                peek.getReturnType().getName());
    }

    @Test
    void accessWidenerMembersExist() throws IOException {
        String accessWidener = Files.readString(
                Path.of("src/main/resources/flymetothemcoo.accesswidener"),
                StandardCharsets.UTF_8);
        long accessibleMembers = accessWidener.lines()
                .filter(line -> line.startsWith("accessible\t"))
                .count();
        assertEquals(3, accessibleMembers, "expected 3 access widener members");

        assertMethod("net.minecraft.client.renderer.rendertype.RenderType", "create",
                "java.lang.String", "net.minecraft.client.renderer.rendertype.RenderSetup");
        assertField("net.minecraft.client.renderer.RenderPipelines", "MATRICES_FOG_SNIPPET",
                "com.mojang.blaze3d.pipeline.RenderPipeline$Snippet");
        assertMethod("net.minecraft.client.renderer.RenderPipelines", "register",
                "com.mojang.blaze3d.pipeline.RenderPipeline");
    }

    private static void assertMethod(String owner, String name, String... parameterTypes) {
        Class<?> ownerClass = load(owner);
        Class<?>[] parameters = new Class<?>[parameterTypes.length];
        for (int i = 0; i < parameterTypes.length; i++) {
            parameters[i] = resolve(parameterTypes[i]);
        }
        try {
            ownerClass.getDeclaredMethod(name, parameters);
        } catch (NoSuchMethodException exception) {
            fail("Missing MC mixin target method " + owner + "#" + name
                    + "(" + String.join(",", parameterTypes) + ")", exception);
        }
    }

    private static void assertField(String owner, String name, String typeName) {
        Class<?> ownerClass = load(owner);
        try {
            Field field = ownerClass.getDeclaredField(name);
            assertEquals(typeName, field.getType().getName(),
                    "MC mixin target field type changed: " + owner + "#" + name);
        } catch (NoSuchFieldException exception) {
            fail("Missing MC mixin target field " + owner + "#" + name, exception);
        }
    }

    private static Class<?> resolve(String name) {
        return switch (name) {
            case "boolean" -> boolean.class;
            case "byte" -> byte.class;
            case "short" -> short.class;
            case "int" -> int.class;
            case "long" -> long.class;
            case "float" -> float.class;
            case "double" -> double.class;
            case "char" -> char.class;
            default -> load(name);
        };
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name, false, LOADER);
        } catch (ClassNotFoundException exception) {
            throw new AssertionError("Missing MC class: " + name, exception);
        }
    }
}
