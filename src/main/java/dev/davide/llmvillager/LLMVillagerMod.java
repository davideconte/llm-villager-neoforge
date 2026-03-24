package dev.davide.llmvillager;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(LLMVillagerMod.MOD_ID)
public class LLMVillagerMod {
    public static final String MOD_ID = "llmvillager";

    public LLMVillagerMod(IEventBus modEventBus) {
        VillagerAttachments.register(modEventBus);
        EventHandlers.register();
    }
}
