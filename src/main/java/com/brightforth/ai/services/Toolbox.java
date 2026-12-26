package com.brightforth.ai.services;

import com.brightforth.ai.clients.Services;
import com.brightforth.ai.documents.Theme;
import com.brightforth.ai.models.AiFile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** What the assistant can do for the signed-in person: read their records, make documents and draft emails. */
@Service
public class Toolbox {
    private static final int MOST_READ = 24000;

    /** One request from one person, collecting what was made along the way. */
    public static final class Run {
        final String owner;
        final String token;
        final String theme;
        public final List<Map<String, Object>> files = new ArrayList<>();
        public final List<Map<String, Object>> emails = new ArrayList<>();

        public Run(String owner, String token, String theme) {
            this.owner = owner;
            this.token = token;
            this.theme = theme;
        }
    }

    public record Tool(String name, String description, Map<String, Object> schema) {
    }

    private final Services services;
    private final Documents documents;
    private final Mail mail;
    private final JsonMapper json = new JsonMapper();

    public Toolbox(Services services, Documents documents, Mail mail) {
        this.services = services;
        this.documents = documents;
        this.mail = mail;
    }

    public List<Tool> tools() {
        Map<String, Object> text = Map.of("type", "string");
        Map<String, Object> strings = Map.of("type", "array", "items", text);
        List<Tool> tools = new ArrayList<>();
        tools.add(new Tool("read_my_data", "Read the signed-in person's own Brightforth records. What can be read:\n" + Services.guide(),
                object(Map.of("what", Map.of("type", "string", "enum", Services.names()), "id", text,
                        "params", Map.of("type", "object")), "what")));
        Map<String, Object> data = object(Map.of("what", text, "id", text, "params", Map.of("type", "object"),
                "fields", Map.of("type", "array", "items", object(Map.of("key", text, "label", text), "key"))), "what", "fields");
        Map<String, Object> section = object(Map.of("heading", text, "text", text, "columns", strings,
                "rows", Map.of("type", "array", "items", strings), "data", data));
        Map<String, Object> style = object(Map.of("primary", text, "accent", text, "zebra", text,
                "font", Map.of("type", "string", "enum", List.of("sans", "serif", "mono")),
                "header", Map.of("type", "string", "enum", List.of("band", "line", "plain"))));
        tools.add(new Tool("create_document", "Make a PDF, Word, Excel or CSV file the person can download or email. "
                + "To list records, give a section a data source (what, params, fields with the record's key names and column labels) "
                + "instead of typing rows, after reading it once to learn the key names. Themes: "
                + String.join(", ", Theme.ALL.stream().map(Theme::id).toList())
                + ". If the person describes a look, set style with six digit hex colours, a font and a header.",
                object(Map.of("format", Map.of("type", "string", "enum", Documents.FORMATS), "title", text, "subtitle", text,
                        "theme", text, "style", style, "landscape", Map.of("type", "boolean"),
                        "sections", Map.of("type", "array", "items", section)), "format", "title", "sections")));
        tools.add(new Tool("list_my_files", "The documents made for this person and the files they attached in the last seven days, with their ids.",
                object(Map.of())));
        tools.add(new Tool("draft_email", "Prepare an email, optionally with documents attached. It is NOT sent: the app shows it "
                + "and the person presses Send. Leave to empty to send to their own address. Never say it was sent.",
                object(Map.of("to", text, "subject", text, "message", text, "file_ids", strings), "subject", "message")));
        return tools;
    }

    private static Map<String, Object> object(Map<String, Object> properties, String... required) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("type", "object");
        out.put("properties", properties);
        out.put("required", List.of(required));
        return out;
    }

    /** Runs one tool and returns what the assistant should read. Problems are returned as text, not thrown. */
    public String run(Run run, String name, Map<String, Object> args) {
        try {
            return switch (name) {
                case "read_my_data" -> trimmed(json.writeValueAsString(
                        services.read(run.token, String.valueOf(args.get("what")), args.get("id"), args.get("params"))));
                case "create_document" -> {
                    if (run.files.size() >= 4) {
                        yield "Four files are enough for one message.";
                    }
                    AiFile file = documents.make(run.owner, run.token, args, run.theme);
                    run.files.add(Documents.describe(file));
                    yield "Made " + file.name + " with id " + file.id + ". The person can see it under your reply.";
                }
                case "list_my_files" -> json.writeValueAsString(documents.recent(run.owner));
                case "draft_email" -> draft(run, args);
                default -> "There is no tool called " + name;
            };
        } catch (IllegalArgumentException e) {
            return "Error: " + e.getMessage();
        } catch (RuntimeException e) {
            System.err.println("An assistant tool failed: " + name + " " + e.getClass().getName());
            return "Error: that did not work";
        }
    }

    private String draft(Run run, Map<String, Object> args) {
        if (!mail.configured()) {
            return "Error: email is not set up on this server (MAIL_HOST is empty in the AI service's .env).";
        }
        List<String> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        if (args.get("file_ids") instanceof List<?> given) {
            for (Object id : given) {
                AiFile file = documents.find(run.owner, String.valueOf(id));
                ids.add(file.id);
                names.add(file.name);
            }
        }
        Map<String, Object> email = new LinkedHashMap<>();
        email.put("to", args.get("to") == null ? "" : args.get("to").toString().strip());
        email.put("subject", String.valueOf(args.get("subject")));
        email.put("message", String.valueOf(args.get("message")));
        email.put("fileIds", ids);
        email.put("fileNames", names);
        run.emails.add(email);
        return "The draft is shown to the person with a Send button. It has not been sent.";
    }

    private static String trimmed(String s) {
        return s.length() <= MOST_READ ? s
                : s.substring(0, MOST_READ) + " ... cut short. Narrow it with params, or use a data section in create_document, which gets every row.";
    }
}
