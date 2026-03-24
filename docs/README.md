# LLM Villager - NeoForge 1.21.1

A Minecraft NeoForge mod that gives villagers a full cognitive architecture powered by a local LLM via Ollama.

## Features

- **Cognitive architecture**: Villagers perceive the world, form memories, and take autonomous actions
- **Tool calling**: Uses Ollama's tool calling API for structured action selection
- **Persistent identity**: Each villager gets a unique name, role, personality, and memory that persists across sessions
- **Conversation**: Villagers respond to nearby player chat messages in character
- **Threat response**: Villagers react to attacks with flee or retaliate behavior
- **World sensing**: Villagers perceive nearby entities, blocks, weather, time of day, and biome

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1.86+
- [Ollama](https://ollama.ai) running locally with a model that supports tool calling (e.g. `llama3`, `mistral`)

## Getting Started

1. Install and start Ollama: `ollama serve`
2. Pull a model with tool calling support: `ollama pull llama3`
3. Install the mod in your NeoForge instance
4. In-game: crouch and right-click a villager while holding an **Emerald** to awaken their AI

## Configuration

Edit `config/llmvillager-common.toml`:

```toml
[ollama]
  # Ollama API base URL
  url = "http://localhost:11434"
  # Model to use (must support tool calling)
  model = "llama3"
  # Stream responses from Ollama
  streaming = true
  # Connection timeout in seconds
  connectTimeout = 5
  # Read timeout in seconds
  readTimeout = 60

[behavior]
  # Block radius for world sensing
  sensorRadius = 24
  # Ticks between autonomous LLM calls (20 = 1 second)
  tickRate = 40
  # Maximum memory entries per villager
  maxMemories = 20
  # Maximum conversation history entries
  maxConversationHistory = 10
```

## Architecture

```
src/main/java/dev/davide/llmvillager/
├── LLMVillagerMod.java              - Mod entry point, config registration
├── VillagerAttachments.java         - NBT attachment types (AI state + identity)
├── config/
│   └── LLMVillagerConfig.java       - NeoForge config spec
├── memory/
│   ├── VillagerIdentity.java        - Persistent villager state (name, role, memories)
│   ├── MemoryEntry.java             - Single memory record
│   └── ConversationEntry.java       - Single conversation record
├── sensors/
│   └── WorldSensor.java             - Builds a JSON world snapshot for the LLM
├── brain/
│   ├── OllamaClient.java            - HTTP client for Ollama /api/chat with tool calling
│   ├── ToolCall.java                - Parsed tool call from Ollama response
│   └── VillagerBrain.java           - Orchestrates perception -> LLM -> action loop
├── actions/
│   ├── VillagerAction.java          - Action data record with action type constants
│   └── ActionExecutor.java          - Executes actions in the Minecraft world
└── events/
    └── VillagerEventHandlers.java   - NeoForge event handlers (tick, chat, interact, hurt)
```

## Available Actions

The LLM can call these tools:

| Tool | Description |
|------|-------------|
| `move_to` | Navigate to a described location |
| `mine_block` | Break a described block |
| `pick_up` | Pick up a nearby item |
| `attack` | Attack a target entity |
| `flee` | Flee from a threat |
| `speak` | Say something to nearby players |
| `craft` | Attempt to craft an item |
| `wait` | Do nothing this tick |
| `remember` | Store an event in long-term memory |

## Awakening a Villager

1. Hold an Emerald in your main hand
2. Crouch (shift)
3. Right-click the villager

A gold message will confirm awakening. The villager will begin thinking and acting autonomously every `tickRate` ticks.

To put a villager back to sleep, repeat the same action.

## Tips

- Use a faster model (e.g. `phi3`, `gemma2:2b`) for lower latency
- Increase `tickRate` to reduce LLM call frequency and server load
- The villager's role is auto-detected from their profession
- Memories and conversation history persist across server restarts via NBT attachments
