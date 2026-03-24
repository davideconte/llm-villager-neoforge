package dev.davide.llmvillager.memory;

public record MemoryEntry(long timestamp, String type, String content) {
    public static MemoryEntry of(String type, String content) {
        return new MemoryEntry(System.currentTimeMillis(), type, content);
    }
}
