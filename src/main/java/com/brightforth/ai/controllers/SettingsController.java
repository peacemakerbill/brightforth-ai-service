package com.brightforth.ai.controllers;

import com.brightforth.ai.clients.Services;
import com.brightforth.ai.services.Engine;
import com.brightforth.ai.services.Preferences;
import com.brightforth.ai.services.Schedules;
import com.brightforth.ai.services.Speech;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.security.Principal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** The person's choices, their scheduled reports, and voice. */
@RestController
@RequestMapping("/api/v1/ai")
public class SettingsController {
    public record Schedule(@Size(max = 10) String period, @Size(max = 8) String format, @Size(max = 30) String theme) {}
    public record Say(@NotBlank @Size(max = 12000) String text) {}

    private static final int LARGEST_AUDIO = 10 * 1024 * 1024;
    private static final int VOICE_PER_MINUTE = 20;

    private final Preferences preferences;
    private final Schedules schedules;
    private final Speech speech;
    private final Services services;
    private final Map<String, Deque<Instant>> voice = new ConcurrentHashMap<>();

    public SettingsController(Preferences preferences, Schedules schedules, Speech speech, Services services) {
        this.preferences = preferences;
        this.schedules = schedules;
        this.speech = speech;
        this.services = services;
    }

    @GetMapping("/settings")
    public Map<String, Object> settings(Principal me) {
        return preferences.view(preferences.of(me.getName()));
    }

    @PutMapping("/settings")
    public Map<String, Object> change(Principal me, @RequestBody Map<String, Object> wanted) {
        return preferences.change(me.getName(), wanted);
    }

    @PostMapping("/logo")
    public void logo(Principal me, HttpServletRequest request) throws IOException {
        byte[] picture = request.getInputStream().readNBytes(2 * 1024 * 1024 + 1);
        if (picture.length > 2 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A logo can be up to 2 MB");
        }
        try {
            preferences.logo(me.getName(), picture);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @DeleteMapping("/logo")
    public void removeLogo(Principal me) {
        preferences.removeLogo(me.getName());
    }

    @GetMapping("/schedules")
    public List<Map<String, Object>> schedules(Principal me) {
        return schedules.list(me.getName());
    }

    /** Reports go only to the person's own address, so the address is taken from their account and not from the request. */
    @PostMapping("/schedules")
    public void schedule(Principal me, @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
                         @Valid @RequestBody Schedule body) {
        try {
            Object account = services.read(authorization.substring(7), "me", null, null);
            Object email = account instanceof Map<?, ?> m ? m.get("email") : null;
            if (email == null) {
                throw new IllegalArgumentException("Your account has no email address");
            }
            schedules.add(me.getName(), email.toString(), body.period(), body.format(), body.theme());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @DeleteMapping("/schedules/{id}")
    public void unschedule(Principal me, @PathVariable String id) {
        schedules.delete(me.getName(), id);
    }

    @PostMapping("/speech/words")
    public Map<String, String> words(Principal me, HttpServletRequest request) throws IOException {
        allow(me.getName());
        byte[] audio = request.getInputStream().readNBytes(LARGEST_AUDIO + 1);
        if (audio.length == 0 || audio.length > LARGEST_AUDIO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Record something shorter");
        }
        try {
            return Map.of("text", speech.words(audio));
        } catch (Engine.Failed e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    @PostMapping("/speech/aloud")
    public ResponseEntity<byte[]> aloud(Principal me, @Valid @RequestBody Say body) {
        allow(me.getName());
        try {
            return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, "audio/mpeg").body(speech.aloud(body.text()));
        } catch (Engine.Failed e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    private void allow(String owner) {
        Deque<Instant> q = voice.computeIfAbsent(owner, k -> new ArrayDeque<>());
        synchronized (q) {
            Instant cutoff = Instant.now().minusSeconds(60);
            while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) {
                q.pollFirst();
            }
            if (q.size() >= VOICE_PER_MINUTE) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Slow down a little and try again");
            }
            q.addLast(Instant.now());
        }
    }
}
