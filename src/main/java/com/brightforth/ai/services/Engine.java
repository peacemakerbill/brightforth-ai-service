package com.brightforth.ai.services;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Talks to the AI provider, reading the answer as it is written and running the tools it asks for, until it has
 * finished.
 */
@Service
public class Engine {
    private static final int ROUNDS = 8;

    /** What the caller wants to hear while an answer is being made. */
    public interface Listener {
        default void text(String more) {
        }

        default void working(String on) {
        }

        default void source(String title, String url) {
        }

        default boolean stopped() {
            return false;
        }
    }

    /** A failure with a message that can be shown to the person. */
    public static final class Failed extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public Failed(String message) {
            super(message);
        }
    }

    private final String provider;
    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final boolean webSearch;
    private final Toolbox toolbox;
    private final JsonMapper json = new JsonMapper();
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10)).build();

    public Engine(@Value("${ai.provider}") String provider, @Value("${ai.api-key}") String apiKey,
                  @Value("${ai.model}") String model, @Value("${ai.base-url}") String baseUrl,
                  @Value("${ai.web-search:false}") boolean webSearch, Toolbox toolbox) {
        this.provider = provider;
        this.apiKey = apiKey;
        this.model = model;
        this.baseUrl = baseUrl;
        this.webSearch = webSearch;
        this.toolbox = toolbox;
    }

    public boolean ready() {
        return !apiKey.isBlank();
    }

    public boolean claude() {
        return "anthropic".equals(provider);
    }

    public boolean searches() {
        return webSearch && claude();
    }

    /** Answers the turns. With no run there are no tools. */
    public void answer(String system, List<Map<String, Object>> turns, Toolbox.Run run, boolean search, Listener listener) {
        if (!ready()) {
            throw new Failed("The assistant is not set up yet. Set AI_API_KEY in the AI service's .env.");
        }
        try {
            if (claude()) {
                anthropic(system, turns, run, search && searches(), listener);
            } else {
                openai(system, turns, run, listener);
            }
        } catch (IOException e) {
            System.err.println("The AI provider could not be reached: " + e.getClass().getName() + " " + e.getMessage());
            throw new Failed("The AI provider did not answer");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Failed("The answer was interrupted");
        }
    }

    private Stream<String> open(HttpRequest.Builder request, Map<String, Object> body) throws IOException, InterruptedException {
        HttpResponse<Stream<String>> response = http.send(request.timeout(Duration.ofSeconds(90))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),
                HttpResponse.BodyHandlers.ofLines());
        if (response.statusCode() / 100 != 2) {
            try (Stream<String> lines = response.body()) {
                String why = lines.limit(20).collect(Collectors.joining(" "));
                // The provider's own words about what was wrong. They do not contain the key.
                System.err.println("The AI provider refused the request: " + response.statusCode() + " "
                        + why.substring(0, Math.min(400, why.length())));
            }
            throw new Failed(switch (response.statusCode()) {
                case 401, 403 -> "The AI provider refused the key. Check AI_API_KEY in the AI service's .env.";
                case 429 -> "The AI provider is limiting requests or the account is out of credit. Try again shortly.";
                case 413 -> "That was too much to send. Try fewer or smaller files.";
                default -> "The AI provider did not accept the request (" + response.statusCode() + "). The AI log says why.";
            });
        }
        return response.body();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> read(String text) {
        try {
            return json.readValue(text, Map.class);
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    private void anthropic(String system, List<Map<String, Object>> turns, Toolbox.Run run, boolean search, Listener listener)
            throws IOException, InterruptedException {
        String base = baseUrl.isBlank() ? "https://api.anthropic.com/v1" : baseUrl;
        List<Object> messages = new ArrayList<>(turns);
        boolean said = false;
        for (int round = 0; round < ROUNDS; round++) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("max_tokens", 8000);
            body.put("system", system);
            body.put("messages", messages);
            body.put("stream", true);
            if (run != null) {
                List<Object> tools = new ArrayList<>();
                toolbox.tools(run).forEach(t -> tools.add(Map.of("name", t.name(), "description", t.description(), "input_schema", t.schema())));
                if (search) {
                    tools.add(Map.of("type", "web_search_20250305", "name", "web_search", "max_uses", 3));
                }
                body.put("tools", tools);
            }
            List<Map<String, Object>> blocks = new ArrayList<>();
            StringBuilder input = new StringBuilder();
            String reason = "";
            boolean first = true;
            try (Stream<String> lines = open(HttpRequest.newBuilder(URI.create(base + "/messages"))
                    .header("x-api-key", apiKey).header("anthropic-version", "2023-06-01"), body)) {
                for (var it = lines.iterator(); it.hasNext(); ) {
                    String line = it.next();
                    if (listener.stopped()) {
                        return;
                    }
                    if (!line.startsWith("data:")) {
                        continue;
                    }
                    Map<String, Object> event = read(line.substring(5).strip());
                    String type = String.valueOf(event.get("type"));
                    if ("content_block_start".equals(type) && event.get("content_block") instanceof Map<?, ?> start) {
                        Map<String, Object> block = new LinkedHashMap<>();
                        start.forEach((k, v) -> block.put(String.valueOf(k), v));
                        blocks.add(block);
                        input.setLength(0);
                        if ("server_tool_use".equals(block.get("type"))) {
                            listener.working("Searching the web");
                        }
                        if ("web_search_tool_result".equals(block.get("type")) && block.get("content") instanceof List<?> found) {
                            found.stream().limit(5).forEach(o -> {
                                if (o instanceof Map<?, ?> m && m.get("url") != null) {
                                    listener.source(String.valueOf(m.get("title")), String.valueOf(m.get("url")));
                                }
                            });
                        }
                    } else if ("content_block_delta".equals(type) && event.get("delta") instanceof Map<?, ?> delta && !blocks.isEmpty()) {
                        Map<String, Object> block = blocks.get(blocks.size() - 1);
                        String kind = String.valueOf(delta.get("type"));
                        if ("text_delta".equals(kind)) {
                            block.merge("text", String.valueOf(delta.get("text")), (a, b) -> a.toString() + b);
                            if (first && said) {
                                listener.text("\n\n");
                            }
                            first = false;
                            said = true;
                            listener.text(String.valueOf(delta.get("text")));
                        } else if ("input_json_delta".equals(kind)) {
                            input.append(delta.get("partial_json"));
                        } else if ("citations_delta".equals(kind)) {
                            List<Object> all = new ArrayList<>();
                            if (block.get("citations") instanceof List<?> earlier) {
                                all.addAll(earlier);
                            }
                            all.add(delta.get("citation"));
                            block.put("citations", all);
                        } else if ("thinking_delta".equals(kind)) {
                            block.merge("thinking", String.valueOf(delta.get("thinking")), (a, b) -> a.toString() + b);
                        } else if ("signature_delta".equals(kind)) {
                            block.merge("signature", String.valueOf(delta.get("signature")), (a, b) -> a.toString() + b);
                        }
                    } else if ("content_block_stop".equals(type) && !blocks.isEmpty()) {
                        Map<String, Object> block = blocks.get(blocks.size() - 1);
                        if (String.valueOf(block.get("type")).endsWith("tool_use")) {
                            block.put("input", input.isEmpty() ? Map.of() : read(input.toString()));
                        }
                    } else if ("message_delta".equals(type) && event.get("delta") instanceof Map<?, ?> delta) {
                        reason = String.valueOf(delta.get("stop_reason"));
                    } else if ("error".equals(type)) {
                        System.err.println("The AI provider stopped with an error: " + event.get("error"));
                        throw new Failed("The AI provider stopped part way. Try again.");
                    }
                }
            }
            // The provider refuses an empty piece of text when the turn is sent back.
            blocks.removeIf(b -> "text".equals(b.get("type")) && String.valueOf(b.getOrDefault("text", "")).isEmpty());
            List<Object> results = new ArrayList<>();
            for (Map<String, Object> block : blocks) {
                if (run != null && "tool_use".equals(block.get("type"))) {
                    String name = String.valueOf(block.get("name"));
                    listener.working(label(name));
                    String result = toolbox.run(run, name, map(block.get("input")));
                    results.add(Map.of("type", "tool_result", "tool_use_id", String.valueOf(block.get("id")), "content", result));
                }
            }
            if (!results.isEmpty()) {
                messages.add(Map.of("role", "assistant", "content", blocks));
                messages.add(Map.of("role", "user", "content", results));
            } else if ("pause_turn".equals(reason)) {
                messages.add(Map.of("role", "assistant", "content", blocks));
            } else {
                return;
            }
        }
    }

    private void openai(String system, List<Map<String, Object>> turns, Toolbox.Run run, Listener listener)
            throws IOException, InterruptedException {
        String base = baseUrl.isBlank() ? "https://api.openai.com/v1" : baseUrl;
        List<Object> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", system));
        messages.addAll(turns);
        boolean spoken = false;
        for (int round = 0; round < ROUNDS; round++) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("messages", messages);
            body.put("stream", true);
            if (run != null) {
                body.put("tools", toolbox.tools(run).stream().map(t -> Map.of("type", "function", "function",
                        Map.of("name", t.name(), "description", t.description(), "parameters", t.schema()))).toList());
            }
            StringBuilder said = new StringBuilder();
            Map<Integer, String[]> calls = new LinkedHashMap<>();
            try (Stream<String> lines = open(HttpRequest.newBuilder(URI.create(base + "/chat/completions"))
                    .header("Authorization", "Bearer " + apiKey), body)) {
                for (var it = lines.iterator(); it.hasNext(); ) {
                    String line = it.next();
                    if (listener.stopped()) {
                        return;
                    }
                    if (!line.startsWith("data:") || line.contains("[DONE]")) {
                        continue;
                    }
                    if (!(read(line.substring(5).strip()).get("choices") instanceof List<?> choices) || choices.isEmpty()
                            || !(choices.get(0) instanceof Map<?, ?> choice) || !(choice.get("delta") instanceof Map<?, ?> delta)) {
                        continue;
                    }
                    if (delta.get("content") instanceof String more && !more.isEmpty()) {
                        if (said.isEmpty() && spoken) {
                            listener.text("\n\n");
                        }
                        spoken = true;
                        said.append(more);
                        listener.text(more);
                    }
                    if (delta.get("tool_calls") instanceof List<?> wanted) {
                        for (Object o : wanted) {
                            if (!(o instanceof Map<?, ?> call)) {
                                continue;
                            }
                            int index = call.get("index") instanceof Number n ? n.intValue() : 0;
                            String[] held = calls.computeIfAbsent(index, k -> new String[] {"", "", ""});
                            if (call.get("id") != null) {
                                held[0] = String.valueOf(call.get("id"));
                            }
                            if (call.get("function") instanceof Map<?, ?> function) {
                                if (function.get("name") != null) {
                                    held[1] = String.valueOf(function.get("name"));
                                }
                                if (function.get("arguments") != null) {
                                    held[2] = held[2] + function.get("arguments");
                                }
                            }
                        }
                    }
                }
            }
            if (run == null || calls.isEmpty()) {
                return;
            }
            Map<String, Object> asked = new LinkedHashMap<>();
            asked.put("role", "assistant");
            asked.put("content", said.toString());
            asked.put("tool_calls", calls.values().stream().map(c -> Map.of("id", c[0], "type", "function",
                    "function", Map.of("name", c[1], "arguments", c[2]))).toList());
            messages.add(asked);
            for (String[] call : calls.values()) {
                listener.working(label(call[1]));
                messages.add(Map.of("role", "tool", "tool_call_id", call[0], "content", toolbox.run(run, call[1], read(call[2]))));
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static String label(String tool) {
        return switch (tool) {
            case "read_my_data" -> "Reading your records";
            case "create_document" -> "Making your document";
            case "show_chart" -> "Drawing the chart";
            case "draft_email" -> "Writing the email";
            case "list_my_files" -> "Looking at your files";
            case "remember" -> "Remembering that";
            default -> "Working on it";
        };
    }
}
