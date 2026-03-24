package dev.davide.llmvillager;

import dev.davide.llmvillager.config.LLMVillagerConfig;
import dev.davide.llmvillager.events.VillagerEventHandlers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(LLMVillagerMod.MOD_ID)
public class LLMVillagerMod {
    public static final String MOD_ID = "llmvillager";
    public static final Logger LOGGER = LogManager.getLogger("LLMVillager");

    public LLMVillagerMod(IEventBus modEventBus, ModContainer modContainer) {
        LOGGER.info("LLM Villager initializing...");
        modContainer.registerConfig(ModConfig.Type.COMMON, LLMVillagerConfig.SPEC, "llmvillager-common.toml");
        VillagerAttachments.register(modEventBus);
        VillagerEventHandlers.register();
        LOGGER.info("LLM Villager initialized. Awaken a villager by crouching + right-clicking with an Emerald.");
    }
}
