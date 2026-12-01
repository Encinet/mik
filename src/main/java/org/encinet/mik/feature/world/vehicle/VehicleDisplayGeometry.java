package org.encinet.mik.feature.world.vehicle;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.zip.GZIPInputStream;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockDataMeta;
import org.joml.Matrix4f;

/** Model elements, item poses and opaque sprite pixels baked from the target vanilla client. */
final class VehicleDisplayGeometry {
    private static final java.util.concurrent.CompletableFuture<VehicleDisplayGeometry> MODELS =
            java.util.concurrent.CompletableFuture.supplyAsync(VehicleDisplayGeometry::new);

    static java.util.concurrent.CompletionStage<VehicleDisplayGeometry> load() { return MODELS; }
    static VehicleDisplayGeometry vanilla() { return MODELS.join(); }
    private final JsonObject blocks;
    private final JsonObject items;
    private final JsonArray poses;
    private final List<List<VehicleCollision.Box>> shapes;
    private final Map<String, List<VehicleCollision.Box>> blockStates = new HashMap<>();
    private final Map<String, List<VehicleCollision.Box>> itemPoses = new HashMap<>();

    private VehicleDisplayGeometry() {
        var stream = Objects.requireNonNull(getClass().getResourceAsStream("/vehicles/geometry.json.gz"));
        try (var reader = new InputStreamReader(new GZIPInputStream(stream), StandardCharsets.UTF_8)) {
            var data = JsonParser.parseReader(reader).getAsJsonObject();
            blocks = data.getAsJsonObject("blocks");
            items = data.getAsJsonObject("items");
            poses = data.getAsJsonArray("poses");
            shapes = new ArrayList<>();
            for (var mesh : data.getAsJsonArray("shapes")) {
                var pieces = new ArrayList<VehicleCollision.Box>();
                for (var primitive : mesh.getAsJsonArray()) {
                    var values = primitive.getAsJsonArray();
                    var x = vector(values, 3);
                    var y = vector(values, 6);
                    var z = vector(values, 9);
                    pieces.add(new VehicleCollision.Box(vector(values, 0), new VehicleVector(x.length(), y.length(), z.length()),
                            List.of(x.normalized(), y.normalized(), z.normalized())));
                }
                shapes.add(List.copyOf(pieces));
            }
        } catch (IOException error) { throw new UncheckedIOException(error); }
    }

    List<VehicleCollision.Box> part(VehicleDefinition.Part part) {
        return switch (part.kind()) {
            case TEXT -> List.of();
            case ITEM -> item(ItemStack.deserializeBytes(java.util.Base64.getDecoder().decode(part.payload())),
                    ItemDisplay.ItemDisplayTransform.valueOf(part.itemTransform()));
            case BLOCK -> {
                var geometry = blockStates.computeIfAbsent(part.payload(), this::resolveState);
                yield geometry != null ? geometry : block(org.bukkit.Bukkit.createBlockData(part.payload()));
            }
        };
    }

    List<VehicleCollision.Box> block(BlockData block) {
        return blockStates.computeIfAbsent(block.getAsString(), state -> {
            var result = resolveState(state);
            return result == null ? nativeShape(block) : result;
        });
    }

    private List<VehicleCollision.Box> resolveState(String state) {
        int start = state.indexOf('[');
        String id = start < 0 ? state : state.substring(0, start);
        if (id.startsWith("minecraft:")) id = id.substring("minecraft:".length());
        var rules = blocks.getAsJsonArray(id);
        if (rules == null) return null;
        var properties = new HashMap<String, String>();
        if (start >= 0) for (String entry : state.substring(start + 1, state.length() - 1).split(",")) {
            int equals = entry.indexOf('=');
            if (equals <= 0) return null;
            properties.put(entry.substring(0, equals), entry.substring(equals + 1));
        }
        var result = new ArrayList<VehicleCollision.Box>();
        for (var entry : rules) {
            var rule = entry.getAsJsonArray();
            Boolean match = matches(rule.get(0).getAsJsonObject(), properties);
            // Incomplete states use the defaults supplied by Paper.
            if (match == null) return null;
            if (!match) continue;
            if (rule.get(1).isJsonNull()) return null;
            result.addAll(shapes.get(rule.get(1).getAsInt()));
        }
        return result.isEmpty() ? null : List.copyOf(result);
    }

    private static List<VehicleCollision.Box> nativeShape(BlockData block) {
        return VehicleBlockOutline.boxes(block).stream().map(box -> VehicleCollision.Box.axisAligned(
                new VehicleVector(box.getMinX(), box.getMinY(), box.getMinZ()),
                new VehicleVector(box.getMaxX(), box.getMaxY(), box.getMaxZ()))).toList();
    }

    private static Boolean matches(JsonObject condition, Map<String, String> properties) {
        for (var entry : condition.entrySet()) {
            var value = entry.getValue();
            if (value.isJsonArray()) {
                boolean or = entry.getKey().equals("OR"), matched = !or;
                for (var child : value.getAsJsonArray()) {
                    Boolean childMatch = matches(child.getAsJsonObject(), properties);
                    if (childMatch == null) return null;
                    if (childMatch == or) { matched = or; break; }
                }
                if (!matched) return false;
            } else {
                String actual = properties.get(entry.getKey());
                if (actual == null) return null;
                String wanted = value.getAsString();
                boolean invert = wanted.startsWith("!");
                if (invert) wanted = wanted.substring(1);
                if (List.of(wanted.split("\\|")).contains(actual) == invert) return false;
            }
        }
        return true;
    }

    List<VehicleCollision.Box> item(ItemStack item, ItemDisplay.ItemDisplayTransform context) {
        if (item.isEmpty()) return List.of();
        var meta = item.hasItemMeta() ? item.getItemMeta() : null;
        NamespacedKey key = meta != null && meta.hasItemModel() ? meta.getItemModel() : item.getType().getKey();
        var entry = key.getNamespace().equals(NamespacedKey.MINECRAFT) ? items.getAsJsonArray(key.getKey()) : null;
        if (entry != null) return itemPoses.computeIfAbsent(key + "/" + context, _ ->
                itemPose(shapes.get(entry.get(0).getAsInt()), poses.get(entry.get(1).getAsInt()).getAsJsonObject(), context));

        boolean isBlock = item.getType().isBlock();
        var shape = isBlock ? block(meta instanceof BlockDataMeta data && data.hasBlockData()
                        ? data.getBlockData(item.getType()) : item.getType().createBlockData())
                : List.of(VehicleCollision.Box.axisAligned(new VehicleVector(0, 0, 7.5 / 16), new VehicleVector(1, 1, 8.5 / 16)));
        var standard = items.getAsJsonArray(isBlock ? "stone" : "paper");
        return itemPose(shape, poses.get(standard.get(1).getAsInt()).getAsJsonObject(), context);
    }

    private static List<VehicleCollision.Box> itemPose(List<VehicleCollision.Box> shape, JsonObject transforms, ItemDisplay.ItemDisplayTransform context) {
        String view = context.name().toLowerCase(Locale.ROOT);
        boolean left = view.endsWith("lefthand");
        var pose = transforms.getAsJsonObject(view);
        if (pose == null && left) pose = transforms.getAsJsonObject(view.replace("lefthand", "righthand"));
        // The display renderer turns items half a turn before applying their inherited display context.
        var matrix = new Matrix4f().rotationY((float) Math.PI);
        if (pose != null) {
            var translation = component(pose, "translation", VehicleVector.ZERO).multiply(1.0 / 16);
            var rotation = component(pose, "rotation", VehicleVector.ZERO).multiply(Math.PI / 180);
            var scale = component(pose, "scale", new VehicleVector(1, 1, 1));
            int sign = left ? -1 : 1;
            matrix.translate((float) translation.coordinateX() * sign, (float) translation.coordinateY(), (float) translation.coordinateZ())
                    .rotateXYZ((float) rotation.coordinateX(), (float) rotation.coordinateY() * sign, (float) rotation.coordinateZ() * sign)
                    .scale((float) scale.coordinateX(), (float) scale.coordinateY(), (float) scale.coordinateZ());
        }
        matrix.translate(-.5f, -.5f, -.5f);
        if (Math.abs(matrix.determinant3x3()) < 1.0E-12) return List.of();
        return shape.stream().map(box -> box.transformed(matrix)).toList();
    }

    private static VehicleVector component(JsonObject object, String key, VehicleVector fallback) {
        return object.has(key) ? vector(object.getAsJsonArray(key), 0) : fallback;
    }
    private static VehicleVector vector(JsonArray data, int i) {
        return new VehicleVector(data.get(i).getAsDouble(), data.get(i + 1).getAsDouble(), data.get(i + 2).getAsDouble());
    }
}
