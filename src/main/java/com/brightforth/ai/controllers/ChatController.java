package com.brightforth.ai.controllers;

import com.brightforth.ai.models.AiChat;
import com.brightforth.ai.services.Conversations;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Saved chats and the answers in them. */
@RestController
@RequestMapping("/api/v1/ai")
public class ChatController {
    public record Send(@Size(max = 40) String chatId, @NotBlank @Size(max = 12000) String text,
                       @Size(max = 5) List<String> attachments, @Size(max = 30) String theme, Integer from) {}
    public record Change(@Size(max = 80) String title, Boolean pinned) {}
    public record Rating(int index, int rating) {}

    private final Conversations conversations;

    public ChatController(Conversations conversations) {
        this.conversations = conversations;
    }

    @GetMapping("/chats")
    public List<Map<String, Object>> list(Principal me, @RequestParam(required = false) String q) {
        return conversations.list(me.getName(), q);
    }

    @GetMapping("/chats/{id}")
    public Map<String, Object> one(Principal me, @PathVariable String id) {
        try {
            AiChat chat = conversations.find(me.getName(), id);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", chat.id);
            out.put("title", chat.title);
            out.put("pinned", chat.pinned);
            out.put("messages", chat.messages);
            return out;
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }

    @PutMapping("/chats/{id}")
    public void change(Principal me, @PathVariable String id, @Valid @RequestBody Change body) {
        refuse(() -> conversations.change(me.getName(), id, body.title(), body.pinned()));
    }

    @DeleteMapping("/chats/{id}")
    public void delete(Principal me, @PathVariable String id) {
        refuse(() -> conversations.delete(me.getName(), id));
    }

    @DeleteMapping("/chats")
    public void deleteAll(Principal me) {
        conversations.deleteAll(me.getName());
    }

    @PostMapping("/chats/{id}/rating")
    public void rate(Principal me, @PathVariable String id, @RequestBody Rating body) {
        refuse(() -> conversations.rate(me.getName(), id, body.index(), body.rating()));
    }

    @PostMapping("/chats/send")
    public Map<String, String> send(Principal me, @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
                                    @Valid @RequestBody Send body) {
        try {
            return conversations.send(me.getName(), authorization.substring(7), body.chatId(), body.text(),
                    body.attachments(), body.theme(), body.from());
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @GetMapping("/runs/{id}")
    public Map<String, Object> progress(Principal me, @PathVariable String id) {
        try {
            return conversations.progress(me.getName(), id);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }

    @PostMapping("/runs/{id}/stop")
    public void stop(Principal me, @PathVariable String id) {
        refuse(() -> conversations.stop(me.getName(), id));
    }

    private static void refuse(Runnable work) {
        try {
            work.run();
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }
}
