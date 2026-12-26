package com.brightforth.ai.models;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** A wallet report emailed to its owner every week or month. */
@Document("ai_schedules")
public class AiSchedule {
    @Id
    public String id;
    @Indexed
    public String ownerId;
    /** The owner's own address, taken from their account when the schedule was made. */
    public String email;
    public String period;
    public String format;
    public String theme;
    @Indexed
    public Instant nextRun;
    public Instant lastSent;
    public String lastError;
}
