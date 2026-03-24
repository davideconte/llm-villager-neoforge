package dev.davide.llmvillager.actions;

import dev.davide.llmvillager.memory.VillagerIdentity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Comparator;
import java.util.List;

public class ActionExecutor {
    private static final Logger LOGGER = LogManager.getLogger("LLMVillager/ActionExecutor");
    private static final double MOVE_SPEED = 0.6;

    public static String execute(Villager villager, VillagerIdentity identity, VillagerAction action) {
        if (!(villager.level() instanceof ServerLevel level)) return "error: not on server";

        try {
            return switch (action.tool()) {
                case VillagerAction.MOVE_TO -> executeMoveTo(villager, level, action.argument());
                case VillagerAction.MINE_BLOCK -> executeMineBlock(villager, level, action.argument());
                case VillagerAction.SPEAK -> executeSpeak(villager, level, identity, action.argument());
                case VillagerAction.FLEE -> executeFlee(villager, level, action.argument());
                case VillagerAction.ATTACK -> executeAttack(villager, level, action.argument());
                case VillagerAction.PICK_UP -> "looking for " + action.argument();
                case VillagerAction.CRAFT -> "attempted to craft " + action.argument();
                case VillagerAction.WAIT -> "waiting: " + action.argument();
                case VillagerAction.REMEMBER -> "remembered: " + action.argument();
                default -> "unknown action: " + action.tool();
            };
        } catch (Exception e) {
            LOGGER.error("Action execution failed: {}", e.getMessage());
            return "failed: " + e.getMessage();
        }
    }

    private static String executeMoveTo(Villager villager, ServerLevel level, String description) {
        String desc = description.toLowerCase();
        BlockPos target = null;

        // Parse direction hints
        BlockPos pos = villager.blockPosition();
        if (desc.contains("north")) target = pos.north(8);
        else if (desc.contains("south")) target = pos.south(8);
        else if (desc.contains("east")) target = pos.east(8);
        else if (desc.contains("west")) target = pos.west(8);

        // Find specific block types
        if (target == null) {
            String blockHint = null;
            if (desc.contains("oak") || desc.contains("tree") || desc.contains("wood") || desc.contains("log")) blockHint = "log";
            else if (desc.contains("stone") || desc.contains("rock")) blockHint = "stone";
            else if (desc.contains("water") || desc.contains("river") || desc.contains("lake")) blockHint = "water";
            else if (desc.contains("crop") || desc.contains("farm") || desc.contains("wheat")) blockHint = "wheat";
            else if (desc.contains("bed") || desc.contains("home")) blockHint = "bed";
            else if (desc.contains("chest")) blockHint = "chest";

            if (blockHint != null) {
                target = findNearestBlock(level, pos, blockHint, 32);
            }
        }

        if (target == null) {
            // Random wander
            target = pos.offset(
                (int)(Math.random() * 10 - 5),
                0,
                (int)(Math.random() * 10 - 5)
            );
        }

        boolean moved = villager.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, MOVE_SPEED);
        return moved ? "moving to " + description : "cannot path to " + description;
    }

    private static String executeMineBlock(Villager villager, ServerLevel level, String description) {
        String desc = description.toLowerCase();
        BlockPos pos = villager.blockPosition();
        BlockPos target = null;

        // Look in front of villager first
        float yaw = villager.getYRot();
        double dx = -Math.sin(Math.toRadians(yaw));
        double dz = Math.cos(Math.toRadians(yaw));
        BlockPos inFront = pos.offset((int)Math.round(dx), 0, (int)Math.round(dz));

        if (!level.getBlockState(inFront).isAir()) {
            target = inFront;
        }

        if (target == null) {
            String blockHint = extractBlockHint(desc);
            if (blockHint != null) target = findNearestBlock(level, pos, blockHint, 8);
        }

        if (target == null) return "no suitable block found to mine";

        BlockState state = level.getBlockState(target);
        if (!state.isAir()) {
            level.destroyBlock(target, true, villager);
            return "mined " + state.getBlock().getName().getString();
        }
        return "block already gone";
    }

    private static String executeSpeak(Villager villager, ServerLevel level, VillagerIdentity identity, String message) {
        String prefix = identity.getName();
        Component component = Component.literal("[" + prefix + "] ")
            .withStyle(Style.EMPTY.withColor(ChatFormatting.GOLD).withItalic(true))
            .append(Component.literal(message).withStyle(Style.EMPTY.withColor(ChatFormatting.WHITE).withItalic(false)));

        for (ServerPlayer player : level.getPlayers(p -> p.distanceTo(villager) <= 32)) {
            player.sendSystemMessage(component);
        }

        villager.playAmbientSound();
        return "spoke: " + message;
    }

    private static String executeFlee(Villager villager, ServerLevel level, String threatDesc) {
        // Find nearest monster or threatening entity
        AABB searchBox = AABB.ofSize(villager.position(), 24, 8, 24);
        List<Entity> threats = level.getEntities(villager, searchBox, e ->
            e instanceof Monster || threatDesc.toLowerCase().contains(e.getType().toShortString().toLowerCase()));

        if (!threats.isEmpty()) {
            Entity threat = threats.stream()
                .min(Comparator.comparingDouble(e -> e.distanceTo(villager)))
                .orElse(null);
            if (threat != null) {
                double fleeX = villager.getX() - (threat.getX() - villager.getX()) * 2;
                double fleeZ = villager.getZ() - (threat.getZ() - villager.getZ()) * 2;
                villager.getNavigation().moveTo(fleeX, villager.getY(), fleeZ, 1.2);
                return "fleeing from " + threat.getType().toShortString();
            }
        }

        // Flee in random direction
        double fleeX = villager.getX() + (Math.random() * 20 - 10);
        double fleeZ = villager.getZ() + (Math.random() * 20 - 10);
        villager.getNavigation().moveTo(fleeX, villager.getY(), fleeZ, 1.2);
        return "fleeing from " + threatDesc;
    }

    private static String executeAttack(Villager villager, ServerLevel level, String targetDesc) {
        AABB searchBox = AABB.ofSize(villager.position(), 16, 8, 16);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, searchBox,
            e -> e != villager && !(e instanceof ServerPlayer) &&
                 targetDesc.toLowerCase().contains(e.getType().toShortString().toLowerCase()));

        if (!targets.isEmpty()) {
            LivingEntity target = targets.stream()
                .min(Comparator.comparingDouble(e -> e.distanceTo(villager)))
                .orElse(null);
            if (target != null) {
                villager.setLastHurtByMob(target);
                return "targeting " + target.getType().toShortString();
            }
        }
        return "no target found: " + targetDesc;
    }

    private static BlockPos findNearestBlock(ServerLevel level, BlockPos center, String hint, int radius) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        for (int dx = -radius; dx <= radius; dx += 2) {
            for (int dz = -radius; dz <= radius; dz += 2) {
                for (int dy = -4; dy <= 4; dy++) {
                    BlockPos check = center.offset(dx, dy, dz);
                    String blockId = level.getBlockState(check).getBlock()
                        .builtInRegistryHolder().key().location().getPath();
                    if (blockId.contains(hint)) {
                        double dist = check.distSqr(center);
                        if (dist < bestDist) {
                            bestDist = dist;
                            best = check;
                        }
                    }
                }
            }
        }
        return best;
    }

    private static String extractBlockHint(String desc) {
        if (desc.contains("log") || desc.contains("tree") || desc.contains("oak") || desc.contains("birch")) return "log";
        if (desc.contains("stone") || desc.contains("cobble")) return "stone";
        if (desc.contains("coal")) return "coal_ore";
        if (desc.contains("iron")) return "iron_ore";
        if (desc.contains("gold")) return "gold_ore";
        if (desc.contains("diamond")) return "diamond_ore";
        if (desc.contains("dirt") || desc.contains("soil")) return "dirt";
        if (desc.contains("sand")) return "sand";
        if (desc.contains("gravel")) return "gravel";
        return null;
    }
}
