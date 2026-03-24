package dev.davide.llmvillager;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.List;

@EventBusSubscriber(modid = LLMVillagerMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public class EventHandlers {

    private static final double DETECTION_RADIUS = 16.0;

    public static void register() {
        // Registration is handled by the @EventBusSubscriber annotation
    }

    @SubscribeEvent
    public static void onPlayerRightClickEntity(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Villager villager)) return;
        if (!event.getEntity().isCrouching()) return;
        if (event.getEntity().level().isClientSide()) return;
        if (!event.getEntity().getItemInHand(event.getHand()).is(Items.EMERALD)) return;

        boolean currentState = villager.getData(VillagerAttachments.AI_AWAKENED.get());
        villager.setData(VillagerAttachments.AI_AWAKENED.get(), !currentState);

        ServerPlayer player = (ServerPlayer) event.getEntity();
        if (!currentState) {
            player.sendSystemMessage(Component.literal(
                    ChatFormatting.GREEN + "This villager has been AI Awakened! They will now respond to your chat messages."
            ));
            villager.level().playSound(null, villager.blockPosition(),
                    SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0f, 1.0f);
        } else {
            player.sendSystemMessage(Component.literal(
                    ChatFormatting.YELLOW + "The villager's AI awareness has been removed."
            ));
            villager.level().playSound(null, villager.blockPosition(),
                    SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0f, 1.0f);
        }

        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player.level().isClientSide()) return;

        ServerLevel level = player.serverLevel();
        AABB searchBox = player.getBoundingBox().inflate(DETECTION_RADIUS);

        List<Villager> nearbyVillagers = level.getEntitiesOfClass(
                Villager.class,
                searchBox,
                v -> v.getData(VillagerAttachments.AI_AWAKENED.get())
        );

        if (nearbyVillagers.isEmpty()) return;

        Villager villager = nearbyVillagers.get(0);
        String villagerName = villager.hasCustomName() && villager.getCustomName() != null
                ? villager.getCustomName().getString()
                : "Villager";
        String playerMessage = event.getMessage().getString();

        OllamaClient.chat(villagerName, playerMessage).thenAcceptAsync(response -> {
            Component message = Component.literal("")
                    .append(Component.literal("[" + villagerName + "] ")
                            .withStyle(ChatFormatting.GOLD))
                    .append(Component.literal(response)
                            .withStyle(ChatFormatting.WHITE));

            level.players().forEach(p -> p.sendSystemMessage(message));

            villager.level().playSound(null, villager.blockPosition(),
                    SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL,
                    1.0f, 0.8f + level.random.nextFloat() * 0.4f);
        }, runnable -> level.getServer().execute(runnable));
    }
}
