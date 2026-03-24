package dev.davide.llmvillager.brain;

import com.google.gson.*;
import dev.davide.llmvillager.config.LLMVillagerConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public class OllamaClient {
    private static final Logger LOGGER = LogManager.getLogger("LLMVillager/OllamaClient");
    private static final Gson GSON = new GsonBuilder().create();

    // Tool definitions sent to Ollama
    private static final JsonArray TOOLS = buildTools();

    public record OllamaResponse(Optional<ToolCall> toolCall, String thought, String spokenMessage) {}

    public static CompletableFuture<OllamaResponse> chat(String systemPrompt, String userMessage) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String baseUrl = LLMVillagerConfig.OLLAMA_URL.get();
                String model = LLMVillagerConfig.MODEL_NAME.get();
                boolean streaming = LLMVillagerConfig.ENABLE_STREAMING.get();

                JsonObject requestBody = buildRequest(model, systemPrompt, userMessage, streaming);
                String jsonBody = GSON.toJson(requestBody);

                URL url = URI.create(baseUrl + "/api/chat").toURL();
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setConnectTimeout(LLMVillagerConfig.CONNECT_TIMEOUT_SECONDS.get() * 1000);
                conn.setReadTimeout(LLMVillagerConfig.READ_TIMEOUT_SECONDS.get() * 1000);
                conn.setDoOutput(true);

                conn.getOutputStream().write(jsonBody.getBytes(StandardCharsets.UTF_8));

                int responseCode = conn.getResponseCode();
                if (responseCode != 200) {
                    LOGGER.error("Ollama returned HTTP {}", responseCode);
                    return fallbackResponse();
                }

                if (streaming) {
                    return parseStreamingResponse(conn);
                } else {
                    return parseNonStreamingResponse(conn);
                }
            } catch (Exception e) {
                LOGGER.error("Error calling Ollama: {}", e.getMessage());
                return fallbackResponse();
            }
        });
    }

    private static OllamaResponse parseStreamingResponse(HttpURLConnection conn) throws Exception {
        StringBuilder contentBuffer = new StringBuilder();
        String thought = "";
        ToolCall toolCall = null;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                try {
                    JsonObject lineObj = GSON.fromJson(line, JsonObject.class);
                    if (lineObj.has("message")) {
                        JsonObject message = lineObj.getAsJsonObject("message");
                        if (message.has("content") && !message.get("content").getAsString().isBlank()) {
                            contentBuffer.append(message.get("content").getAsString());
                        }
                        if (message.has("tool_calls")) {
                            toolCall = parseToolCall(message.getAsJsonArray("tool_calls"));
                        }
                    }
                    boolean done = lineObj.has("done") && lineObj.get("done").getAsBoolean();
                    if (done) break;
                } catch (JsonParseException e) {
                    LOGGER.debug("Could not parse streaming line: {}", line);
                }
            }
        }

        // Parse thought from content if present (JSON embedded in content)
        String fullContent = contentBuffer.toString().trim();
        if (fullContent.startsWith("{")) {
            try {
                JsonObject parsed = GSON.fromJson(fullContent, JsonObject.class);
                if (parsed.has("thought")) thought = parsed.get("thought").getAsString();
                if (parsed.has("speak")) {
                    // Wrap as speak tool call if no tool_calls
                    if (toolCall == null) {
                        JsonObject args = new JsonObject();
                        args.addProperty("message", parsed.get("speak").getAsString());
                        toolCall = new ToolCall("speak", args);
                    }
                }
            } catch (JsonParseException ignored) {}
        }

        return new OllamaResponse(Optional.ofNullable(toolCall), thought, "");
    }

    private static OllamaResponse parseNonStreamingResponse(HttpURLConnection conn) throws Exception {
        String responseBody;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
            responseBody = sb.toString();
        }

        JsonObject responseObj = GSON.fromJson(responseBody, JsonObject.class);
        if (!responseObj.has("message")) return fallbackResponse();

        JsonObject message = responseObj.getAsJsonObject("message");
        String thought = "";
        ToolCall toolCall = null;

        if (message.has("tool_calls")) {
            toolCall = parseToolCall(message.getAsJsonArray("tool_calls"));
        }

        String content = message.has("content") ? message.get("content").getAsString() : "";
        if (!content.isBlank() && content.trim().startsWith("{")) {
            try {
                JsonObject parsed = GSON.fromJson(content.trim(), JsonObject.class);
                if (parsed.has("thought")) thought = parsed.get("thought").getAsString();
                if (parsed.has("speak") && toolCall == null) {
                    JsonObject args = new JsonObject();
                    args.addProperty("message", parsed.get("speak").getAsString());
                    toolCall = new ToolCall("speak", args);
                }
            } catch (JsonParseException ignored) {}
        }

        return new OllamaResponse(Optional.ofNullable(toolCall), thought, "");
    }

    private static ToolCall parseToolCall(JsonArray toolCallsArray) {
        if (toolCallsArray == null || toolCallsArray.isEmpty()) return null;
        JsonObject first = toolCallsArray.get(0).getAsJsonObject();
        if (!first.has("function")) return null;
        JsonObject function = first.getAsJsonObject("function");
        String name = function.has("name") ? function.get("name").getAsString() : "";
        JsonObject arguments = new JsonObject();
        if (function.has("arguments")) {
            JsonElement argsElem = function.get("arguments");
            if (argsElem.isJsonObject()) {
                arguments = argsElem.getAsJsonObject();
            } else if (argsElem.isJsonPrimitive()) {
                try {
                    arguments = GSON.fromJson(argsElem.getAsString(), JsonObject.class);
                } catch (JsonParseException ignored) {}
            }
        }
        return new ToolCall(name, arguments);
    }

    private static JsonObject buildRequest(String model, String systemPrompt, String userMessage, boolean stream) {
        JsonObject request = new JsonObject();
        request.addProperty("model", model);
        request.addProperty("stream", stream);

        JsonArray messages = new JsonArray();
        JsonObject systemMsg = new JsonObject();
        systemMsg.addProperty("role", "system");
        systemMsg.addProperty("content", systemPrompt);
        messages.add(systemMsg);

        JsonObject userMsg = new JsonObject();
        userMsg.addProperty("role", "user");
        userMsg.addProperty("content", userMessage);
        messages.add(userMsg);

        request.add("messages", messages);
        request.add("tools", TOOLS);
        return request;
    }

    private static JsonArray buildTools() {
        JsonArray tools = new JsonArray();
        tools.add(buildTool("move_to", "Move to a described location in the world",
            "description", "Natural language description of target location (e.g. 'the oak tree to the north')"));
        tools.add(buildTool("mine_block", "Mine/break a described block",
            "description", "Description of the block to mine (e.g. 'stone directly in front of me')"));
        tools.add(buildTool("pick_up", "Pick up a nearby item",
            "item", "Description of item to pick up"));
        tools.add(buildTool("attack", "Attack a target entity",
            "target", "Description of entity to attack"));
        tools.add(buildTool("flee", "Flee from a threat",
            "threat", "Description of the threat to flee from"));
        tools.add(buildTool("speak", "Say something aloud to nearby players",
            "message", "The message to speak"));
        tools.add(buildTool("craft", "Attempt to craft an item",
            "item", "Name of item to craft"));
        tools.add(buildTool("wait", "Wait and do nothing this tick",
            "reason", "Reason for waiting"));
        tools.add(buildTool("remember", "Store an important event in memory",
            "event", "Description of event to remember"));
        return tools;
    }

    private static JsonObject buildTool(String name, String description, String paramName, String paramDesc) {
        JsonObject tool = new JsonObject();
        tool.addProperty("type", "function");
        JsonObject function = new JsonObject();
        function.addProperty("name", name);
        function.addProperty("description", description);
        JsonObject parameters = new JsonObject();
        parameters.addProperty("type", "object");
        JsonObject properties = new JsonObject();
        JsonObject param = new JsonObject();
        param.addProperty("type", "string");
        param.addProperty("description", paramDesc);
        properties.add(paramName, param);
        parameters.add("properties", properties);
        JsonArray required = new JsonArray();
        required.add(paramName);
        parameters.add("required", required);
        function.add("parameters", parameters);
        tool.add("function", function);
        return tool;
    }

    private static OllamaResponse fallbackResponse() {
        JsonObject args = new JsonObject();
        args.addProperty("reason", "Lost in thought...");
        return new OllamaResponse(Optional.of(new ToolCall("wait", args)), "", "");
    }
}
