package dev.davide.llmvillager.brain;

import com.google.gson.JsonObject;

public record ToolCall(String name, JsonObject arguments) {}
