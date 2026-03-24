package dev.davide.llmvillager.events;

import dev.davide.llmvillager.VillagerAttachments;
import dev.davide.llmvillager.brain.VillagerBrain;
import dev.davide.llmvillager.config.LLMVillagerConfig;
import dev.davide.llmvillager.memory.VillagerIdentity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingHurtEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class VillagerEventHandlers {
    private static final Logger LOGGER = LogManager.getLogger("LLMVillager/Events");
    private static final Map<UUID, Long> lastTickTime = new ConcurrentHashMap<>();
    private static long tickCounter = 0;
    private static boolean lastWasNight = false;

    public static void register() {
        NeoForge.EVENT_BUS.register(VillagerEventHandlers.class);
    }

    @SubscribeEvent
    public static void onPlayerInteractEntity(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide()) return;
        if (!(event.getTarget() instanceof Villager villager)) return;
        if (!event.getEntity().isCrouching()) return;
        if (event.getEntity().getMainHandItem().getItem() != Items.EMERALD) return;

        event.setCanceled(true);
        ServerPlayer player = (ServerPlayer) event.getEntity();

        boolean awakened = !villager.getData(VillagerAttachments.AI_AWAKENED);
        villager.setData(VillagerAttachments.AI_AWAKENED, awakened);

        if (awakened) {
            VillagerIdentity identity = VillagerAttachments.getOrCreateIdentity(villager);
            player.sendSystemMessage(Component.literal(
                "\u00a7a\u2746 " + identity.getName() + " the " + identity.getRole() + " has been awakened! They will now think and act autonomously."));
            villager.playSound(SoundEvents.VILLAGER_YES, 1.0f, 1.2f);
            identity.addMemory("awakening", "Was given consciousness by player " + player.getName().getString());
            VillagerAttachments.saveIdentity(villager, identity);
        } else {
            player.sendSystemMessage(Component.literal("\u00a77The villager's AI has been put to sleep."));
            villager.playSound(SoundEvents.VILLAGER_NO, 1.0f, 0.8f);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        tickCounter++;
        int tickRate = LLMVillagerConfig.TICK_RATE.get();
        if (tickCounter % tickRate != 0) return;

        MinecraftServer server = event.getServer();
        long currentTime = server.getLevel(net.minecraft.world.level.Level.OVERWORLD) != null ?
            server.getLevel(net.minecraft.world.level.Level.OVERWORLD).getDayTime() : 0;

        // Nightfall detection
        boolean isNight = (currentTime % 24000) > 13000;
        if (isNight && !lastWasNight) {
            lastWasNight = true;
            injectNightfallMemory(server);
        } else if (!isNight && lastWasNight) {
            lastWasNight = false;
        }

        // Tick all awakened villagers
        for (var level : server.getAllLevels()) {
            level.getEntities(net.minecraft.world.entity.EntityType.VILLAGER,
                new AABB(Integer.MIN_VALUE / 2, -64, Integer.MIN_VALUE / 2,
                         Integer.MAX_VALUE / 2, 320, Integer.MAX_VALUE / 2),
                villager -> villager.getData(VillagerAttachments.AI_AWAKENED))
            .forEach(villager -> {
                long lastTick = lastTickTime.getOrDefault(villager.getUUID(), 0L);
                if (tickCounter - lastTick >= tickRate) {
                    lastTickTime.put(villager.getUUID(), tickCounter);
                    if (!VillagerBrain.isPending(villager.getUUID())) {
                        VillagerBrain.autonomousTick(villager);
                    }
                }
            });
        }
    }

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String message = event.getMessage().getString();
        int radius = LLMVillagerConfig.SENSOR_RADIUS.get();

        AABB searchBox = new AABB(
            player.getX() - radius, player.getY() - 8, player.getZ() - radius,
            player.getX() + radius, player.getY() + 8, player.getZ() + radius
        );

        if (!(player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel)) return;

        List<Villager> nearbyVillagers = serverLevel.getEntitiesOfClass(Villager.class, searchBox,
            v -> v.getData(VillagerAttachments.AI_AWAKENED));

        // React with the closest villager (or all within range)
        nearbyVillagers.stream()
            .min(Comparator.comparingDouble(v -> v.distanceTo(player)))
            .ifPresent(villager -> VillagerBrain.reactToChat(villager, player.getName().getString(), message));
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Villager villager)) return;
        if (!villager.getData(VillagerAttachments.AI_AWAKENED)) return;

        Entity attacker = event.getSource().getEntity();
        String threatDesc = attacker != null ?
            attacker.getType().toShortString() : event.getSource().getMsgId();

        LOGGER.debug("Villager {} is under attack from {}", villager.getUUID(), threatDesc);
        VillagerBrain.reactToThreat(villager, threatDesc);
    }

    private static void injectNightfallMemory(MinecraftServer server) {
        for (var level : server.getAllLevels()) {
            level.getEntities(net.minecraft.world.entity.EntityType.VILLAGER,
                new AABB(Integer.MIN_VALUE / 2, -64, Integer.MIN_VALUE / 2,
                         Integer.MAX_VALUE / 2, 320, Integer.MAX_VALUE / 2),
                v -> v.getData(VillagerAttachments.AI_AWAKENED))
            .forEach(villager -> {
                VillagerIdentity identity = VillagerAttachments.getOrCreateIdentity(villager);
                identity.addMemory("time", "Night has fallen. Monsters will spawn. Be careful.");
                VillagerAttachments.saveIdentity(villager, identity);
            });
        }
    }
}
