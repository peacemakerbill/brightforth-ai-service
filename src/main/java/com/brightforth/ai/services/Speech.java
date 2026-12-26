package com.brightforth.ai.services;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Voice typing and reading aloud, through an OpenAI compatible speech service. Off until a key is set. */
@Service
public class Speech {
    private final String key;
    private final String base;
    private final String listening;
    private final String speaking;
    private final String voice;
    private final JsonMapper json = new JsonMapper();
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10)).build();

    public Speech(@Value("${speech.api-key:}") String key, @Value("${speech.base-url:https://api.openai.com/v1}") String base,
                  @Value("${speech.model:whisper-1}") String listening, @Value("${speech.tts-model:tts-1}") String speaking,
                  @Value("${speech.voice:alloy}") String voice) {
        this.key = key;
        this.base = base.replaceAll("/+$", "");
        this.listening = listening;
        this.speaking = speaking;
        this.voice = voice;
    }

    public boolean ready() {
        return !key.isBlank();
    }

    /** The words in a recording (WAV). */
    public String words(byte[] audio) {
        String edge = "bf" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + edge + "\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n" + listening + "\r\n--" + edge
                + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        body.writeBytes(audio);
        body.writeBytes(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
        byte[] answer = call("/audio/transcriptions", "multipart/form-data; boundary=" + edge, body.toByteArray());
        Object text = json.readValue(new String(answer, StandardCharsets.UTF_8), Map.class).get("text");
        return text == null ? "" : text.toString().strip();
    }

    /** The text read aloud, as MP3. */
    public byte[] aloud(String text) {
        String body = json.writeValueAsString(Map.of("model", speaking, "voice", voice,
                "input", text.length() > 4000 ? text.substring(0, 4000) : text));
        return call("/audio/speech", "application/json", body.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] call(String path, String type, byte[] body) {
        if (!ready()) {
            throw new Engine.Failed("Voice is not set up. Set SPEECH_API_KEY in the AI service's .env.");
        }
        try {
            HttpResponse<byte[]> response = http.send(HttpRequest.newBuilder(URI.create(base + path))
                    .timeout(Duration.ofSeconds(60)).header("Authorization", "Bearer " + key).header("Content-Type", type)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() / 100 != 2) {
                System.err.println("The speech service refused the request: " + response.statusCode());
                throw new Engine.Failed("The speech service did not accept that (" + response.statusCode() + ")");
            }
            return response.body();
        } catch (IOException e) {
            throw new Engine.Failed("The speech service could not be reached");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Engine.Failed("Interrupted");
        }
    }
}
