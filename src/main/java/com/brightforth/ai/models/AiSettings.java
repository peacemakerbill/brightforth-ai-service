package com.brightforth.ai.models;

import java.util.ArrayList;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** One person's choices for the assistant. The id is the person's id. */
@Document("ai_settings")
public class AiSettings {
    @Id
    public String ownerId;

    public boolean readAccount = true;
    public boolean readWallet = true;
    public boolean readFunding = true;
    public boolean readSocial = true;
    /** Off until the person turns it on, because chats hold what other people wrote. */
    public boolean readChats = false;

    public String callMe = "";
    public String instructions = "";
    public String tone = "balanced";
    public String length = "normal";
    public String language = "";
    public boolean suggestions = true;
    public boolean webSearch = true;

    public String theme = "brightforth";
    public String format = "pdf";
    public boolean landscape = false;
    public String letterhead = "";
    public byte[] logo;
    public int logoWidth;
    public int logoHeight;

    public String emailTo = "";
    public String signature = "";

    public boolean memoryOn = true;
    public List<String> memory = new ArrayList<>();
}
