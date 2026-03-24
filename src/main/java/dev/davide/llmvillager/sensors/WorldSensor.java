package dev.davide.llmvillager.sensors;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.davide.llmvillager.config.LLMVillagerConfig;
import dev.davide.llmvillager.memory.VillagerIdentity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;

public class WorldSensor {
    private static final Gson GSON = new Gson();

    public static JsonObject buildSnapshot(Villager villager, VillagerIdentity identity) {
        ServerLevel level = (ServerLevel) villager.level();
        BlockPos pos = villager.blockPosition();
        int radius = LLMVillagerConfig.SENSOR_RADIUS.get();

        JsonObject snapshot = new JsonObject();

        // Time and weather
        long dayTime = level.getDayTime() % 24000;
        snapshot.addProperty("time_of_day", dayTime < 6000 ? "morning" : dayTime < 12000 ? "afternoon" : dayTime < 13000 ? "dusk" : "night");
        snapshot.addProperty("is_raining", level.isRaining());
        snapshot.addProperty("is_thundering", level.isThundering());

        // Biome
        var biome = level.getBiome(pos);
        snapshot.addProperty("biome", biome.unwrapKey().map(k -> k.location().getPath()).orElse("unknown"));

        // Self
        JsonObject self = new JsonObject();
        self.addProperty("health", villager.getHealth());
        self.addProperty("max_health", villager.getMaxHealth());
        self.addProperty("x", pos.getX());
        self.addProperty("y", pos.getY());
        self.addProperty("z", pos.getZ());
        self.addProperty("current_goal", identity.getCurrentGoal());
        self.addProperty("last_action_result", identity.getLastActionResult());
        snapshot.add("self", self);

        // Nearby entities
        AABB searchBox = AABB.ofSize(villager.position(), radius * 2, radius, radius * 2);
        List<Entity> nearbyEntities = level.getEntities(villager, searchBox);
        JsonArray entitiesArray = new JsonArray();
        for (Entity entity : nearbyEntities) {
            if (entitiesArray.size() >= 10) break;
            JsonObject ent = new JsonObject();
            ent.addProperty("type", entity.getType().toShortString());
            double dist = entity.distanceTo(villager);
            ent.addProperty("distance", Math.round(dist));
            ent.addProperty("direction", getDirection(villager, entity));
            ent.addProperty("hostile", entity instanceof Monster);
            if (entity instanceof ServerPlayer player) {
                ent.addProperty("name", player.getName().getString());
            }
            entitiesArray.add(ent);
        }
        snapshot.add("nearby_entities", entitiesArray);

        // Nearby players specifically (for conversation context)
        JsonArray playersArray = new JsonArray();
        for (ServerPlayer player : level.getPlayers(p -> p.distanceTo(villager) <= radius)) {
            JsonObject pl = new JsonObject();
            pl.addProperty("name", player.getName().getString());
            pl.addProperty("distance", Math.round(player.distanceTo(villager)));
            pl.addProperty("direction", getDirection(villager, player));
            playersArray.add(pl);
        }
        snapshot.add("nearby_players", playersArray);

        // Nearby blocks (compressed)
        JsonObject blocks = new JsonObject();
        blocks.addProperty("north", describeBlock(level, pos.north()));
        blocks.addProperty("south", describeBlock(level, pos.south()));
        blocks.addProperty("east", describeBlock(level, pos.east()));
        blocks.addProperty("west", describeBlock(level, pos.west()));
        blocks.addProperty("above", describeBlock(level, pos.above()));
        blocks.addProperty("below", describeBlock(level, pos.below()));
        blocks.addProperty("north_east", describeBlock(level, pos.north().east()));
        blocks.addProperty("north_west", describeBlock(level, pos.north().west()));
        blocks.addProperty("south_east", describeBlock(level, pos.south().east()));
        blocks.addProperty("south_west", describeBlock(level, pos.south().west()));

        // Scan for notable blocks within radius
        boolean hasWater = false, hasWood = false, hasStone = false, hasCrops = false, hasBed = false;
        for (int dx = -8; dx <= 8; dx += 2) {
            for (int dz = -8; dz <= 8; dz += 2) {
                for (int dy = -3; dy <= 3; dy++) {
                    BlockPos scanPos = pos.offset(dx, dy, dz);
                    String desc = describeBlock(level, scanPos);
                    if (desc.contains("water")) hasWater = true;
                    if (desc.contains("wood") || desc.contains("log")) hasWood = true;
                    if (desc.contains("stone") || desc.contains("ore")) hasStone = true;
                    if (desc.contains("crop") || desc.contains("wheat") || desc.contains("carrot") || desc.contains("potato")) hasCrops = true;
                    if (desc.contains("bed")) hasBed = true;
                }
            }
        }
        blocks.addProperty("nearby_water", hasWater);
        blocks.addProperty("nearby_wood", hasWood);
        blocks.addProperty("nearby_stone", hasStone);
        blocks.addProperty("nearby_crops", hasCrops);
        blocks.addProperty("nearby_bed", hasBed);
        snapshot.add("nearby_blocks", blocks);

        // Recent memories (last 5)
        JsonArray memoriesArray = new JsonArray();
        var memories = identity.getMemories();
        int start = Math.max(0, memories.size() - 5);
        for (int i = start; i < memories.size(); i++) {
            memoriesArray.add(memories.get(i).content());
        }
        snapshot.add("recent_memories", memoriesArray);

        return snapshot;
    }

    private static String describeBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        String id = state.getBlock().builtInRegistryHolder().key().location().getPath();
        if (state.isAir()) return "air";
        // Compress to categories
        if (id.contains("water") || id.contains("lake")) return "water";
        if (id.contains("lava")) return "lava";
        if (id.contains("log") || id.contains("wood") || id.contains("planks")) return "wood";
        if (id.contains("stone") || id.contains("cobblestone") || id.contains("granite") || id.contains("diorite") || id.contains("andesite")) return "stone";
        if (id.contains("dirt") || id.contains("grass") || id.contains("podzol") || id.contains("mycelium")) return "ground";
        if (id.contains("sand") || id.contains("gravel")) return "sand/gravel";
        if (id.contains("ore")) return "ore:" + id.replace("_ore", "");
        if (id.contains("wheat") || id.contains("carrot") || id.contains("potato") || id.contains("beetroot")) return "crop";
        if (id.contains("bed")) return "bed";
        if (id.contains("chest") || id.contains("barrel")) return "storage";
        if (id.contains("crafting") || id.contains("furnace") || id.contains("anvil") || id.contains("enchanting")) return "workstation";
        if (id.contains("torch") || id.contains("lantern")) return "light";
        if (id.contains("door") || id.contains("gate")) return "door";
        return id.length() > 20 ? id.substring(0, 20) : id;
    }

    private static String getDirection(Entity from, Entity to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double angle = Math.toDegrees(Math.atan2(dz, dx));
        if (angle < -157.5 || angle >= 157.5) return "W";
        if (angle < -112.5) return "SW";
        if (angle < -67.5) return "S";
        if (angle < -22.5) return "SE";
        if (angle < 22.5) return "E";
        if (angle < 67.5) return "NE";
        if (angle < 112.5) return "N";
        return "NW";
    }
}
