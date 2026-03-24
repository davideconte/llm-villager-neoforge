package dev.davide.llmvillager.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public class LLMVillagerConfig {
    public static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.ConfigValue<String> OLLAMA_URL;
    public static final ModConfigSpec.ConfigValue<String> MODEL_NAME;
    public static final ModConfigSpec.IntValue SENSOR_RADIUS;
    public static final ModConfigSpec.IntValue TICK_RATE;
    public static final ModConfigSpec.BooleanValue ENABLE_STREAMING;
    public static final ModConfigSpec.IntValue MAX_MEMORIES;
    public static final ModConfigSpec.IntValue MAX_CONVERSATION_HISTORY;
    public static final ModConfigSpec.IntValue CONNECT_TIMEOUT_SECONDS;
    public static final ModConfigSpec.IntValue READ_TIMEOUT_SECONDS;

    static {
        BUILDER.comment("LLM Villager Configuration");
        BUILDER.push("ollama");
        OLLAMA_URL = BUILDER.comment("Ollama API base URL").define("url", "http://localhost:11434");
        MODEL_NAME = BUILDER.comment("Ollama model to use (must support tool calling)").define("model", "llama3");
        ENABLE_STREAMING = BUILDER.comment("Stream responses from Ollama").define("streaming", true);
        CONNECT_TIMEOUT_SECONDS = BUILDER.defineInRange("connectTimeout", 5, 1, 30);
        READ_TIMEOUT_SECONDS = BUILDER.defineInRange("readTimeout", 60, 10, 120);
        BUILDER.pop();

        BUILDER.push("behavior");
        SENSOR_RADIUS = BUILDER.comment("Block radius for world sensing").defineInRange("sensorRadius", 24, 8, 64);
        TICK_RATE = BUILDER.comment("Ticks between autonomous LLM calls (20 = 1 second)").defineInRange("tickRate", 40, 20, 200);
        MAX_MEMORIES = BUILDER.comment("Maximum memory entries per villager").defineInRange("maxMemories", 20, 5, 50);
        MAX_CONVERSATION_HISTORY = BUILDER.comment("Maximum conversation history entries").defineInRange("maxConversationHistory", 10, 3, 20);
        BUILDER.pop();

        SPEC = BUILDER.build();
    }
}
