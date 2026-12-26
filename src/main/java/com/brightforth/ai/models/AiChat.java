package com.brightforth.ai.models;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** A saved conversation with the assistant. */
@Document("ai_chats")
public class AiChat {
    public static class Message {
        public String role;
        public String content;
        public Instant at = Instant.now();
        public List<Map<String, Object>> attachments = new ArrayList<>();
        public List<Map<String, Object>> files = new ArrayList<>();
        public List<Map<String, Object>> emails = new ArrayList<>();
        public List<Map<String, Object>> charts = new ArrayList<>();
        public List<Map<String, Object>> actions = new ArrayList<>();
        public List<Map<String, Object>> sources = new ArrayList<>();
        public List<String> next = new ArrayList<>();
        public int rating;
    }

    @Id
    public String id;
    @Indexed
    public String ownerId;
    public String title;
    public boolean pinned;
    public Instant updatedAt = Instant.now();
    public List<Message> messages = new ArrayList<>();
}
