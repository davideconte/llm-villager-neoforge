package dev.davide.llmvillager;

import dev.davide.llmvillager.memory.VillagerIdentity;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public class VillagerAttachments {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, LLMVillagerMod.MOD_ID);

    public static final Supplier<AttachmentType<Boolean>> AI_AWAKENED = ATTACHMENT_TYPES.register(
        "ai_awakened",
        () -> AttachmentType.builder(() -> false).serialize(net.minecraft.network.codec.ByteBufCodecs.BOOL.codec()).build()
    );

    public static final Supplier<AttachmentType<CompoundTag>> VILLAGER_IDENTITY = ATTACHMENT_TYPES.register(
        "villager_identity",
        () -> AttachmentType.builder(CompoundTag::new)
            .serialize(CompoundTag.CODEC)
            .build()
    );

    public static void register(IEventBus modEventBus) {
        ATTACHMENT_TYPES.register(modEventBus);
    }

    public static VillagerIdentity getOrCreateIdentity(net.minecraft.world.entity.npc.Villager villager) {
        CompoundTag tag = villager.getData(VILLAGER_IDENTITY);
        if (!tag.contains("name")) {
            String name = generateName(villager);
            String role = detectRole(villager);
            VillagerIdentity identity = new VillagerIdentity(name, role);
            villager.setData(VILLAGER_IDENTITY, identity.toNBT());
            return identity;
        }
        return VillagerIdentity.fromNBT(tag);
    }

    public static void saveIdentity(net.minecraft.world.entity.npc.Villager villager, VillagerIdentity identity) {
        villager.setData(VILLAGER_IDENTITY, identity.toNBT());
    }

    private static String generateName(net.minecraft.world.entity.npc.Villager villager) {
        String[] names = {"Alaric", "Bryndis", "Cedric", "Dorfa", "Elmira", "Ferris",
            "Greta", "Harald", "Isolde", "Jasper", "Kira", "Lorcan", "Mira",
            "Nolan", "Orla", "Penda", "Quinby", "Runa", "Sigrid", "Torin"};
        int idx = (int)(Math.abs(villager.getUUID().getLeastSignificantBits()) % names.length);
        return names[idx];
    }

    private static String detectRole(net.minecraft.world.entity.npc.Villager villager) {
        return switch (villager.getVillagerData().getProfession().toString()) {
            case "minecraft:farmer" -> "farmer";
            case "minecraft:librarian" -> "scholar";
            case "minecraft:blacksmith", "minecraft:weaponsmith", "minecraft:toolsmith", "minecraft:armorer" -> "blacksmith";
            case "minecraft:cleric" -> "cleric";
            case "minecraft:butcher" -> "butcher";
            case "minecraft:fisherman" -> "fisherman";
            case "minecraft:shepherd" -> "shepherd";
            case "minecraft:cartographer" -> "cartographer";
            case "minecraft:leatherworker" -> "leatherworker";
            case "minecraft:fletcher" -> "fletcher";
            case "minecraft:mason" -> "mason";
            default -> "villager";
        };
    }
}
