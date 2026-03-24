package dev.davide.llmvillager.memory;

public record ConversationEntry(long timestamp, String playerName, String playerMessage, String villagerResponse) {}
