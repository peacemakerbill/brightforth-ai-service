package com.brightforth.ai.models;

import java.time.Instant;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** A document the assistant made for one person. It is removed after seven days. */
@Document("ai_files")
public class AiFile {
    @Id
    public String id;
    @Indexed
    public String ownerId;
    public String name;
    public String format;
    public String theme;
    public byte[] data;
    /** What the document was made from, so it can be made again in another style or format. */
    public Map<String, Object> spec;
    @Indexed(expireAfter = "7d")
    public Instant createdAt = Instant.now();
}
