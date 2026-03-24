package dev.davide.llmvillager.brain;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.davide.llmvillager.VillagerAttachments;
import dev.davide.llmvillager.actions.ActionExecutor;
import dev.davide.llmvillager.actions.VillagerAction;
import dev.davide.llmvillager.memory.VillagerIdentity;
import dev.davide.llmvillager.sensors.WorldSensor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class VillagerBrain {
    private static final Logger LOGGER = LogManager.getLogger("LLMVillager/Brain");
    private static final Gson GSON = new Gson();

    // Track pending LLM calls to avoid duplicate calls
    private static final Map<UUID, Boolean> pendingCalls = new ConcurrentHashMap<>();

    public static void autonomousTick(Villager villager) {
        UUID id = villager.getUUID();
        if (pendingCalls.getOrDefault(id, false)) return; // Already processing
        pendingCalls.put(id, true);

        VillagerIdentity identity = VillagerAttachments.getOrCreateIdentity(villager);
        JsonObject worldSnapshot = WorldSensor.buildSnapshot(villager, identity);
        String systemPrompt = buildSystemPrompt(identity);
        String worldContext = "Current world state:\n" + GSON.toJson(worldSnapshot);

        OllamaClient.chat(systemPrompt, worldContext).thenAccept(response -> {
            pendingCalls.put(id, false);
            if (villager.isRemoved() || !(villager.level() instanceof ServerLevel serverLevel)) return;

            serverLevel.getServer().execute(() -> {
                if (villager.isRemoved()) return;
                VillagerIdentity freshIdentity = VillagerAttachments.getOrCreateIdentity(villager);

                if (!response.thought().isBlank()) {
                    LOGGER.debug("[{}] Thought: {}", freshIdentity.getName(), response.thought());
                }

                response.toolCall().ifPresent(toolCall -> {
                    VillagerAction action = mapToolCallToAction(toolCall);
                    String result = ActionExecutor.execute(villager, freshIdentity, action);
                    freshIdentity.setLastActionResult(result);

                    if (toolCall.name().equals("remember")) {
                        String event = toolCall.arguments().has("event") ?
                            toolCall.arguments().get("event").getAsString() : "";
                        freshIdentity.addMemory("explicit", event);
                    }

                    if (!toolCall.name().equals("wait")) {
                        freshIdentity.addMemory("action", toolCall.name() + ": " + getMainArg(toolCall) + " -> " + result);
                    }

                    VillagerAttachments.saveIdentity(villager, freshIdentity);
                });
            });
        }).exceptionally(e -> {
            pendingCalls.put(id, false);
            LOGGER.error("Brain tick failed for {}: {}", id, e.getMessage());
            return null;
        });
    }

    public static void reactToChat(Villager villager, String playerName, String message) {
        VillagerIdentity identity = VillagerAttachments.getOrCreateIdentity(villager);
        JsonObject worldSnapshot = WorldSensor.buildSnapshot(villager, identity);
        String systemPrompt = buildSystemPrompt(identity);
        String context = playerName + " says to you: \"" + message + "\"\n\nWorld state: " + GSON.toJson(worldSnapshot);

        pendingCalls.put(villager.getUUID(), true);
        OllamaClient.chat(systemPrompt, context).thenAccept(response -> {
            pendingCalls.put(villager.getUUID(), false);
            if (villager.isRemoved() || !(villager.level() instanceof ServerLevel serverLevel)) return;

            serverLevel.getServer().execute(() -> {
                if (villager.isRemoved()) return;
                VillagerIdentity freshIdentity = VillagerAttachments.getOrCreateIdentity(villager);

                response.toolCall().ifPresent(toolCall -> {
                    VillagerAction action = mapToolCallToAction(toolCall);
                    String result = ActionExecutor.execute(villager, freshIdentity, action);
                    freshIdentity.setLastActionResult(result);
                    freshIdentity.addConversation(playerName, message,
                        toolCall.name().equals("speak") ?
                            (toolCall.arguments().has("message") ? toolCall.arguments().get("message").getAsString() : "") :
                            "[" + toolCall.name() + "]");
                    freshIdentity.addMemory("conversation", "Talked with " + playerName + ": " + message);
                    VillagerAttachments.saveIdentity(villager, freshIdentity);
                });
            });
        }).exceptionally(e -> {
            pendingCalls.put(villager.getUUID(), false);
            LOGGER.error("React to chat failed: {}", e.getMessage());
            return null;
        });
    }

    public static void reactToThreat(Villager villager, String threatDescription) {
        UUID id = villager.getUUID();
        pendingCalls.put(id, true); // Override current task

        VillagerIdentity identity = VillagerAttachments.getOrCreateIdentity(villager);
        String systemPrompt = buildSystemPrompt(identity);
        String context = "EMERGENCY: You are being attacked by " + threatDescription + "! React immediately to survive!";

        OllamaClient.chat(systemPrompt, context).thenAccept(response -> {
            pendingCalls.put(id, false);
            if (villager.isRemoved() || !(villager.level() instanceof ServerLevel serverLevel)) return;

            serverLevel.getServer().execute(() -> {
                if (villager.isRemoved()) return;
                VillagerIdentity freshIdentity = VillagerAttachments.getOrCreateIdentity(villager);
                response.toolCall().ifPresent(toolCall -> {
                    ActionExecutor.execute(villager, freshIdentity, mapToolCallToAction(toolCall));
                    freshIdentity.addMemory("threat", "Was attacked by " + threatDescription);
                    VillagerAttachments.saveIdentity(villager, freshIdentity);
                });
            });
        }).exceptionally(e -> {
            pendingCalls.put(id, false);
            return null;
        });
    }

    private static String buildSystemPrompt(VillagerIdentity identity) {
        return """
            You are %s, a %s in a Minecraft village. Your personality: %s.
            Your current goal: %s.

            You perceive the world around you and must decide your next action by calling exactly ONE tool.
            You may include a "thought" field in your response as internal monologue (not shown to players).

            Recent memories:
            %s

            Recent conversations:
            %s

            Always stay in character. Respond naturally as %s would. Keep spoken messages brief (1-2 sentences).
            When a player speaks to you, prioritize responding with the speak tool.
            When threatened, use flee or attack.
            When idle, explore, work, or interact based on your role and personality.
            """.formatted(
            identity.getName(),
            identity.getRole(),
            String.join(", ", identity.getPersonalityTraits()),
            identity.getCurrentGoal(),
            identity.getMemories().stream().map(m -> "- " + m.content()).reduce("", (a, b) -> a + "\n" + b),
            identity.getConversationHistory().stream()
                .map(c -> c.playerName() + ": " + c.playerMessage() + " -> " + c.villagerResponse())
                .reduce("", (a, b) -> a + "\n" + b),
            identity.getName()
        );
    }

    private static VillagerAction mapToolCallToAction(ToolCall toolCall) {
        String name = toolCall.name();
        JsonObject args = toolCall.arguments();
        String arg = "";
        if (args.has("description")) arg = args.get("description").getAsString();
        else if (args.has("message")) arg = args.get("message").getAsString();
        else if (args.has("target")) arg = args.get("target").getAsString();
        else if (args.has("threat")) arg = args.get("threat").getAsString();
        else if (args.has("item")) arg = args.get("item").getAsString();
        else if (args.has("reason")) arg = args.get("reason").getAsString();
        else if (args.has("event")) arg = args.get("event").getAsString();
        return new VillagerAction(name, arg, "");
    }

    private static String getMainArg(ToolCall toolCall) {
        JsonObject args = toolCall.arguments();
        for (String key : new String[]{"message", "description", "target", "threat", "item", "reason", "event"}) {
            if (args.has(key)) return args.get(key).getAsString();
        }
        return "";
    }

    public static boolean isPending(UUID id) {
        return pendingCalls.getOrDefault(id, false);
    }
}
