package dev.flymetothemcoo.adapter262.client.render.bbmodel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.flymetothemcoo.core.FlyMeToTheMcoo;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Static BlockBench model graph ported from ImmersiveAircraft 26.2 (GPL-3.0).
 * Animations are intentionally omitted from this slice; cubes, meshes, bones and textures are kept.
 *
 * <p>Blockbench 5.0 stores bone metadata in a top-level {@code groups[]} array and leaves only
 * {@code uuid}/{@code isOpen}/{@code children} in {@code outliner[]}. The parser indexes
 * {@code groups} by UUID and merges each definition into its outliner node before constructing the
 * graph, so legacy 4.x embedded exports and 5.0 split exports produce identical trees.</p>
 */
public final class BBModel {
    private static final Logger LOGGER = LoggerFactory.getLogger(FlyMeToTheMcoo.MOD_ID + "/bbmodel");

    public final BBMeta meta;
    public final List<BBTexture> textures = new LinkedList<>();
    public final List<BBAnimation> animations = new LinkedList<>();
    public final LinkedList<BBObject> root = new LinkedList<>();
    public final HashMap<String, BBObject> objects = new HashMap<>();
    public final HashMap<String, BBObject> objectsByName = new HashMap<>();
    public final float textureWidth;
    public final float textureHeight;
    public final Identifier id;

    public final float minX;
    public final float minY;
    public final float minZ;
    public final float maxX;
    public final float maxY;
    public final float maxZ;
    public final float scale;
    /** Geometry centre in model (block) units; previews rotate around this point. */
    private final float centerX;
    private final float centerY;
    private final float centerZ;
    /** Max distance from the centre to any rendered vertex, clamped to a safe minimum. */
    private final float boundingRadius;
    private final PreviewExtents previewExtents = new PreviewExtents();

    public PreviewExtents previewExtents() {
        return previewExtents;
    }
    /** True when the outliner contains a real {@code lod1} bone; drives graceful LOD fallback. */
    public final boolean hasLod1Bone;

    /** 5.0 {@code groups[]} definitions indexed by UUID. Empty for legacy 4.x models. */
    private final Map<String, JsonObject> groupDefinitions = new HashMap<>();
    /** Fully merged bone nodes indexed by UUID; used for outliner UUID-reference resolution. */
    private final Map<String, JsonObject> mergedBoneNodes = new HashMap<>();
    private final Map<String, BBBone> boneCache = new HashMap<>();
    private final Set<String> mergingBones = new HashSet<>();
    private final Set<String> buildingBones = new HashSet<>();
    private final Set<String> missingAnimationWarnings = ConcurrentHashMap.newKeySet();

    public final java.util.List<ExhaustPort> exhausts;

    public BBModel(JsonObject model, Identifier identifier) {
        this.exhausts = ExhaustPort.read(model);
        this.meta = new BBMeta(model.get("meta"));
        this.id = identifier;

        JsonObject resolution = model.get("resolution").getAsJsonObject();
        this.textureWidth = resolution.get("width").getAsFloat();
        this.textureHeight = resolution.get("height").getAsFloat();

        model.get("textures").getAsJsonArray().forEach(element -> {
            textures.add(new BBTexture(element.getAsJsonObject(), identifier));
        });

        if (model.has("animations")) {
            model.get("animations").getAsJsonArray().forEach(element ->
                    animations.add(new BBAnimation(element.getAsJsonObject())));
        }

        indexGroups(model.get("groups"));

        model.get("elements").getAsJsonArray().forEach(element -> {
            JsonObject object = element.getAsJsonObject();
            String type = object.get("type").getAsString();
            if ("cube".equals(type)) {
                BBCube cube = new BBCube(object, this);
                objects.put(cube.uuid, cube);
                objectsByName.put(cube.name, cube);
            } else if ("mesh".equals(type)) {
                BBMesh mesh = new BBMesh(object, this);
                objects.put(mesh.uuid, mesh);
                objectsByName.put(mesh.name, mesh);
            } else {
                LOGGER.warn("Unknown BlockBench object type {} in {}", type, identifier);
            }
        });

        JsonArray outliner = model.get("outliner").getAsJsonArray();
        for (JsonElement element : outliner) {
            if (element.isJsonPrimitive()) {
                BBObject object = resolveChildReference(element.getAsString());
                if (object != null) {
                    root.add(object);
                } else {
                    LOGGER.warn("BlockBench object {} not found in {}", element.getAsString(), identifier);
                }
            } else {
                BBObject bone = resolveBone(element.getAsJsonObject());
                if (bone != null) {
                    root.add(bone);
                }
            }
        }

        WorldBounds bounds = computeWorldBounds();
        if (bounds.isEmpty()) {
            this.minX = 0.0f;
            this.minY = 0.0f;
            this.minZ = 0.0f;
            this.maxX = 0.0f;
            this.maxY = 0.0f;
            this.maxZ = 0.0f;
            this.scale = 1.0f;
            this.centerX = 0.0f;
            this.centerY = 0.0f;
            this.centerZ = 0.0f;
            this.boundingRadius = 0.5f;
        } else {
            this.minX = bounds.minX;
            this.minY = bounds.minY;
            this.minZ = bounds.minZ;
            this.maxX = bounds.maxX;
            this.maxY = bounds.maxY;
            this.maxZ = bounds.maxZ;
            float width = Math.max(0.001f, bounds.maxX - bounds.minX);
            float depth = Math.max(0.001f, bounds.maxZ - bounds.minZ);
            this.scale = 2.5f / Math.max(width, depth);
            this.centerX = (bounds.minX + bounds.maxX) * 0.5f;
            this.centerY = (bounds.minY + bounds.maxY) * 0.5f;
            this.centerZ = (bounds.minZ + bounds.maxZ) * 0.5f;
            this.boundingRadius = Math.max(0.5f,
                    computeBoundingRadius(centerX, centerY, centerZ));
        }
        this.hasLod1Bone = hasBoneNamed(root, "lod1");
    }

    private void indexGroups(JsonElement groupsElement) {
        if (groupsElement == null || !groupsElement.isJsonArray()) {
            return;
        }
        for (JsonElement element : groupsElement.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject group = element.getAsJsonObject();
            if (!group.has("uuid") || !group.get("uuid").isJsonPrimitive()) {
                continue;
            }
            String uuid = group.get("uuid").getAsString();
            JsonObject previous = groupDefinitions.putIfAbsent(uuid, group);
            if (previous != null) {
                LOGGER.warn("Duplicate BlockBench group uuid {} in {}", uuid, id);
            }
        }
    }

    /**
     * Merges a 5.0 group definition into an outliner node. The outliner node owns the live tree
     * topology ({@code children}); every other metadata field comes from {@code groups[uuid]} and
     * is overridden by inline node values when present (mixed exports).
     */
    private JsonObject mergeBoneNode(JsonObject node) {
        String uuid = node.has("uuid") && node.get("uuid").isJsonPrimitive()
                ? node.get("uuid").getAsString() : null;
        if (uuid != null && mergedBoneNodes.containsKey(uuid)) {
            return mergedBoneNodes.get(uuid);
        }
        if (uuid != null && !mergingBones.add(uuid)) {
            LOGGER.warn("BlockBench group cycle detected at {} in {}", uuid, id);
            return node;
        }
        try {
            JsonObject definition = uuid == null ? null : groupDefinitions.get(uuid);
            JsonObject merged = new JsonObject();
            if (definition != null) {
                for (Map.Entry<String, JsonElement> entry : definition.entrySet()) {
                    if (!"children".equals(entry.getKey())) {
                        merged.add(entry.getKey(), entry.getValue());
                    }
                }
            }
            for (Map.Entry<String, JsonElement> entry : node.entrySet()) {
                if (!"children".equals(entry.getKey())) {
                    merged.add(entry.getKey(), entry.getValue());
                }
            }

            JsonArray children = node.has("children") && node.get("children").isJsonArray()
                    ? node.getAsJsonArray("children")
                    : (definition != null && definition.has("children")
                    && definition.get("children").isJsonArray()
                    ? definition.getAsJsonArray("children") : null);
            if (children != null) {
                JsonArray mergedChildren = new JsonArray();
                for (JsonElement child : children) {
                    if (child.isJsonObject()) {
                        mergedChildren.add(mergeBoneNode(child.getAsJsonObject()));
                    } else {
                        mergedChildren.add(child);
                    }
                }
                merged.add("children", mergedChildren);
            }
            if (uuid != null) {
                mergedBoneNodes.put(uuid, merged);
            }
            return merged;
        } finally {
            if (uuid != null) {
                mergingBones.remove(uuid);
            }
        }
    }

    /**
     * Resolves an outliner object node to a bone, merging 5.0 group metadata and caching by UUID so
     * a shared reference cannot create duplicate bone instances.
     */
    BBObject resolveBone(JsonObject node) {
        JsonObject merged = mergeBoneNode(node);
        String uuid = merged.has("uuid") && merged.get("uuid").isJsonPrimitive()
                ? merged.get("uuid").getAsString() : null;
        if (uuid != null) {
            BBBone cached = boneCache.get(uuid);
            if (cached != null) {
                return cached;
            }
            if (!buildingBones.add(uuid)) {
                LOGGER.warn("BlockBench bone cycle detected at {} in {}", uuid, id);
                return null;
            }
        }
        try {
            BBBone bone = new BBBone(merged, this);
            if (uuid != null) {
                boneCache.put(uuid, bone);
                objects.putIfAbsent(uuid, bone);
                objectsByName.putIfAbsent(bone.name, bone);
            }
            return bone;
        } finally {
            if (uuid != null) {
                buildingBones.remove(uuid);
            }
        }
    }

    /** Resolves an outliner UUID string to an element or a 5.0 group definition. */
    BBObject resolveChildReference(String uuid) {
        BBObject object = objects.get(uuid);
        if (object != null) {
            return object;
        }
        JsonObject definition = groupDefinitions.get(uuid);
        if (definition == null) {
            return null;
        }
        return resolveBone(definition);
    }

    /**
     * Computes the authored world-space AABB, applying each cube/mesh {@code origin} and
     * {@code rotation} plus every parent bone's static pivot transform. This mirrors the renderer's
     * {@code translate(origin) -> rotate -> (bone) translate(-origin)} chain exactly, which is what
     * keeps asymmetric and rotated models centred in the HiOre preview.
     */
    private WorldBounds computeWorldBounds() {
        WorldBounds bounds = new WorldBounds();
        Set<String> visited = new HashSet<>();
        Matrix4f identity = new Matrix4f();
        for (BBObject object : root) {
            accumulateBounds(object, identity, bounds, visited);
        }
        // Defensive: an element omitted from the outliner is not rendered by the graph, but old
        // previews included it. Keep it in the bounds at its own local transform so no pack that
        // relied on the previous conservative fit suddenly clips.
        for (BBObject object : objects.values()) {
            if (object instanceof BBFaceContainer && !visited.contains(object.uuid)) {
                accumulateBounds(object, identity, bounds, visited);
            }
        }
        return bounds;
    }

    private void accumulateBounds(BBObject object, Matrix4f parent, WorldBounds bounds,
                                  Set<String> visited) {
        Matrix4f local = new Matrix4f(parent)
                .translate(object.origin)
                .rotate(BbUtil.fromXYZ(object.rotation));
        if (object instanceof BBBone bone) {
            Matrix4f childTransform = new Matrix4f(local)
                    .translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
            for (BBObject child : bone.children) {
                accumulateBounds(child, childTransform, bounds, visited);
            }
        } else if (object instanceof BBFaceContainer container) {
            visited.add(object.uuid);
            for (BBFace face : container.getFaces()) {
                for (BBFace.BBVertex vertex : face.vertices) {
                    Vector3f world = local.transformPosition(new Vector3f(vertex.x, vertex.y, vertex.z));
                    bounds.include(world.x, world.y, world.z);
                }
            }
        }
    }

    /**
     * Exact maximum vertex distance from the AABB centre. Computed in a second pass because the
     * centre is only known after the first pass; both passes run once per parsed model, never
     * per frame.
     */
    private float computeBoundingRadius(float centerX, float centerY, float centerZ) {
        float[] max = {0.0f};
        Set<String> visited = new HashSet<>();
        Matrix4f identity = new Matrix4f();
        for (BBObject object : root) {
            accumulateRadius(object, identity, centerX, centerY, centerZ, max, visited);
        }
        for (BBObject object : objects.values()) {
            if (object instanceof BBFaceContainer && !visited.contains(object.uuid)) {
                accumulateRadius(object, identity, centerX, centerY, centerZ, max, visited);
            }
        }
        return (float) Math.sqrt(max[0]);
    }

    private void accumulateRadius(BBObject object, Matrix4f parent, float centerX, float centerY,
                                  float centerZ, float[] max, Set<String> visited) {
        Matrix4f local = new Matrix4f(parent)
                .translate(object.origin)
                .rotate(BbUtil.fromXYZ(object.rotation));
        if (object instanceof BBBone bone) {
            Matrix4f childTransform = new Matrix4f(local)
                    .translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
            for (BBObject child : bone.children) {
                accumulateRadius(child, childTransform, centerX, centerY, centerZ, max, visited);
            }
        } else if (object instanceof BBFaceContainer container) {
            visited.add(object.uuid);
            for (BBFace face : container.getFaces()) {
                for (BBFace.BBVertex vertex : face.vertices) {
                    Vector3f world = local.transformPosition(new Vector3f(vertex.x, vertex.y, vertex.z));
                    float dx = world.x - centerX;
                    float dy = world.y - centerY;
                    float dz = world.z - centerZ;
                    previewExtents.include(dx, dy, dz);
                    max[0] = Math.max(max[0], dx * dx + dy * dy + dz * dz);
                }
            }
        }
    }

    /**
     * Selects the animation named by {@code animation.name}; blank means the first animation.
     * Case-insensitive matching falls back to the first animation with one structured warning.
     */
    public BBAnimation findAnimation(String name) {
        if (animations.isEmpty()) {
            return null;
        }
        String requested = name == null ? "" : name.trim();
        if (requested.isEmpty()) {
            return animations.get(0);
        }
        for (BBAnimation animation : animations) {
            if (animation.name != null && animation.name.equalsIgnoreCase(requested)) {
                return animation;
            }
        }
        if (missingAnimationWarnings.add(requested.toLowerCase(Locale.ROOT))) {
            LOGGER.warn("event=model.animation_missing model={} requested={} action=fallback_first",
                    id, requested);
        }
        return animations.get(0);
    }

    public float centerX() {
        return centerX;
    }

    public float centerY() {
        return centerY;
    }

    public float centerZ() {
        return centerZ;
    }

    public float boundingRadius() {
        return boundingRadius;
    }

    private static boolean hasBoneNamed(List<BBObject> objects, String name) {
        for (BBObject object : objects) {
            if (object instanceof BBBone bone) {
                if (name.equalsIgnoreCase(bone.name) || hasBoneNamed(bone.children, name)) {
                    return true;
                }
            }
        }
        return false;
    }

    public float getTextureWidth(BBTexture texture) {
        return meta.modelFormat.equals("free") ? texture.uvWidth : textureWidth;
    }

    public float getTextureHeight(BBTexture texture) {
        return meta.modelFormat.equals("free") ? texture.uvHeight : textureHeight;
    }

    public BBTexture getTexture(int textureId) {
        return textureId >= 0 && textureId < textures.size() ? textures.get(textureId) : BBTexture.MISSING;
    }

    /** Mutable AABB accumulator; all coordinates are in model block units. */
    private static final class WorldBounds {
        private float minX = Float.POSITIVE_INFINITY;
        private float minY = Float.POSITIVE_INFINITY;
        private float minZ = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY;
        private float maxY = Float.NEGATIVE_INFINITY;
        private float maxZ = Float.NEGATIVE_INFINITY;

        private boolean isEmpty() {
            return minX == Float.POSITIVE_INFINITY;
        }

        private void include(float x, float y, float z) {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
                return;
            }
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
        }
    }
}
