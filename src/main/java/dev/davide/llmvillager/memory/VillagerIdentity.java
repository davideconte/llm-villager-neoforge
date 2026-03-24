package dev.davide.llmvillager.memory;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.davide.llmvillager.config.LLMVillagerConfig;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;

public class VillagerIdentity {
    private static final Gson GSON = new GsonBuilder().create();

    private String name;
    private String role;
    private List<String> personalityTraits;
    private List<MemoryEntry> memories;
    private List<ConversationEntry> conversationHistory;
    private String currentGoal;
    private String lastActionResult;

    public VillagerIdentity(String name, String role) {
        this.name = name;
        this.role = role;
        this.personalityTraits = new ArrayList<>(List.of("curious", "friendly", "hardworking"));
        this.memories = new ArrayList<>();
        this.conversationHistory = new ArrayList<>();
        this.currentGoal = "Go about daily life";
        this.lastActionResult = "none";
    }

    public void addMemory(String type, String content) {
        memories.add(MemoryEntry.of(type, content));
        int max = LLMVillagerConfig.MAX_MEMORIES.get();
        while (memories.size() > max) memories.remove(0);
    }

    public void addConversation(String playerName, String playerMessage, String villagerResponse) {
        conversationHistory.add(new ConversationEntry(System.currentTimeMillis(), playerName, playerMessage, villagerResponse));
        int max = LLMVillagerConfig.MAX_CONVERSATION_HISTORY.get();
        while (conversationHistory.size() > max) conversationHistory.remove(0);
    }

    public CompoundTag toNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", name);
        tag.putString("role", role);
        tag.putString("personalityTraits", GSON.toJson(personalityTraits));
        tag.putString("memories", GSON.toJson(memories));
        tag.putString("conversationHistory", GSON.toJson(conversationHistory));
        tag.putString("currentGoal", currentGoal);
        tag.putString("lastActionResult", lastActionResult);
        return tag;
    }

    public static VillagerIdentity fromNBT(CompoundTag tag) {
        VillagerIdentity id = new VillagerIdentity(
            tag.getString("name"),
            tag.getString("role")
        );
        if (tag.contains("personalityTraits")) {
            id.personalityTraits = GSON.fromJson(tag.getString("personalityTraits"),
                new TypeToken<List<String>>(){}.getType());
        }
        if (tag.contains("memories")) {
            id.memories = GSON.fromJson(tag.getString("memories"),
                new TypeToken<List<MemoryEntry>>(){}.getType());
        }
        if (tag.contains("conversationHistory")) {
            id.conversationHistory = GSON.fromJson(tag.getString("conversationHistory"),
                new TypeToken<List<ConversationEntry>>(){}.getType());
        }
        if (tag.contains("currentGoal")) id.currentGoal = tag.getString("currentGoal");
        if (tag.contains("lastActionResult")) id.lastActionResult = tag.getString("lastActionResult");
        return id;
    }

    // Getters and setters
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public List<String> getPersonalityTraits() { return personalityTraits; }
    public void setPersonalityTraits(List<String> traits) { this.personalityTraits = traits; }
    public List<MemoryEntry> getMemories() { return memories; }
    public List<ConversationEntry> getConversationHistory() { return conversationHistory; }
    public String getCurrentGoal() { return currentGoal; }
    public void setCurrentGoal(String goal) { this.currentGoal = goal; }
    public String getLastActionResult() { return lastActionResult; }
    public void setLastActionResult(String result) { this.lastActionResult = result; }
}
