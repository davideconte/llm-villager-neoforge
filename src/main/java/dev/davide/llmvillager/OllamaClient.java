package dev.davide.llmvillager;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

public class OllamaClient {
    private static final String OLLAMA_URL = "http://localhost:11434/api/chat";
    private static final String MODEL = "llama3.2";
    private static final Gson GSON = new Gson();

    public static CompletableFuture<String> chat(String villagerName, String playerMessage) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject requestBody = new JsonObject();
                requestBody.addProperty("model", MODEL);
                requestBody.addProperty("stream", false);

                JsonArray messages = new JsonArray();

                JsonObject systemMsg = new JsonObject();
                systemMsg.addProperty("role", "system");
                systemMsg.addProperty("content",
                        "You are " + villagerName + ", a wise Minecraft villager. " +
                        "Respond in character - brief, friendly, slightly mysterious. " +
                        "Keep responses under 2 sentences. No emojis.");
                messages.add(systemMsg);

                JsonObject userMsg = new JsonObject();
                userMsg.addProperty("role", "user");
                userMsg.addProperty("content", playerMessage);
                messages.add(userMsg);

                requestBody.add("messages", messages);

                @SuppressWarnings("deprecation")
                URL url = new URL(OLLAMA_URL);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(30000);

                try (OutputStream os = conn.getOutputStream()) {
                    byte[] input = requestBody.toString().getBytes(StandardCharsets.UTF_8);
                    os.write(input, 0, input.length);
                }

                StringBuilder response = new StringBuilder();
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        response.append(line);
                    }
                }

                JsonObject responseJson = GSON.fromJson(response.toString(), JsonObject.class);
                return responseJson
                        .getAsJsonObject("message")
                        .get("content")
                        .getAsString()
                        .trim();

            } catch (Exception e) {
                return "Hmm... I seem to have lost my train of thought.";
            }
        });
    }
}
