package com.brightforth.ai.services;

import com.brightforth.ai.clients.Services;
import com.brightforth.ai.documents.Theme;
import com.brightforth.ai.models.AiFile;
import com.brightforth.ai.models.AiSettings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
        final AiSettings settings;
        public final List<Map<String, Object>> files = new ArrayList<>();
        public final List<Map<String, Object>> emails = new ArrayList<>();
        public final List<Map<String, Object>> charts = new ArrayList<>();
        public final List<Map<String, Object>> actions = new ArrayList<>();

        public Run(String owner, String token, String theme, AiSettings settings) {
            this.owner = owner;
            this.token = token;
            this.theme = theme;
            this.settings = settings;
        }

        Set<String> allowed() {
            Set<String> out = new java.util.HashSet<>();
            if (settings.readAccount) out.add("account");
            if (settings.readWallet) out.add("wallet");
            if (settings.readFunding) out.add("funding");
            if (settings.readSocial) out.add("social");
            if (settings.readChats) out.add("chats");
            return out;
        }
    }

    public record Tool(String name, String description, Map<String, Object> schema) {
    }

    private final Services services;
    private final Documents documents;
    private final Mail mail;
    private final Preferences preferences;
    private final JsonMapper json = new JsonMapper();

    public Toolbox(Services services, Documents documents, Mail mail, Preferences preferences) {
        this.preferences = preferences;
        this.services = services;
        this.documents = documents;
        this.mail = mail;
    }

    public List<Tool> tools(Run run) {
        Map<String, Object> text = Map.of("type", "string");
        Map<String, Object> strings = Map.of("type", "array", "items", text);
        List<Tool> tools = new ArrayList<>();
        tools.add(new Tool("read_my_data", "Read the signed-in person's own Brightforth records. What can be read:\n" + Services.guide(run.allowed()),
                object(Map.of("what", Map.of("type", "string", "enum", Services.names()), "id", text,
                        "params", Map.of("type", "object")), "what")));
        Map<String, Object> data = object(Map.of("what", text, "id", text, "params", Map.of("type", "object"),
                "fields", Map.of("type", "array", "items", object(Map.of("key", text, "label", text), "key"))), "what", "fields");
        Map<String, Object> section = object(Map.of("heading", text, "text", text, "columns", strings,
                "rows", Map.of("type", "array", "items", strings), "data", data, "chart", chartSchema()));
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
                        "sections", Map.of("type", "array", "items", section)), "title", "sections")));
        tools.add(new Tool("list_my_files", "The documents made for this person and the files they attached in the last seven days, with their ids.",
                object(Map.of())));
        tools.add(new Tool("draft_email", "Prepare an email, optionally with documents attached. It is NOT sent: the app shows it "
                + "and the person presses Send. Leave to empty to send to their own address. Never say it was sent.",
                object(Map.of("to", text, "subject", text, "message", text, "file_ids", strings), "subject", "message")));
        tools.add(new Tool("show_chart", "Draw a bar, line or pie chart in the chat. For the person's own figures give data "
                + "(what, params, label_key, value_key, by) so the totals are exact.", chartSchema()));
        tools.add(new Tool("prepare_action", "Offer a button that opens a screen in the app, filled in where possible. It does "
                + "nothing by itself: the person completes it. send_money, add_money, withdraw, request_money, payees, top_ups, "
                + "limits, campaigns, or schedule_report (a wallet statement emailed to them weekly or monthly).",
                object(Map.of("action", Map.of("type", "string", "enum", ACTIONS), "label", text, "amount", text, "recipient", text,
                        "note", text, "period", Map.of("type", "string", "enum", List.of("WEEKLY", "MONTHLY")),
                        "format", Map.of("type", "string", "enum", Documents.FORMATS)), "action", "label")));
        if (run.settings.memoryOn) {
            tools.add(new Tool("remember", "Save one short lasting fact about the person, only when they ask you to remember it "
                    + "or state a clear lasting preference. Never passwords, codes, card or ID numbers, health or other sensitive matters.",
                    object(Map.of("fact", text), "fact")));
        }
        return tools;
    }

    private static final List<String> ACTIONS = List.of("send_money", "add_money", "withdraw", "request_money", "payees",
            "top_ups", "limits", "campaigns", "schedule_report");

    private static Map<String, Object> chartSchema() {
        Map<String, Object> text = Map.of("type", "string");
        return object(Map.of("title", text, "type", Map.of("type", "string", "enum", List.of("bar", "line", "pie")), "unit", text,
                "labels", Map.of("type", "array", "items", text),
                "series", Map.of("type", "array", "items", object(Map.of("name", text,
                        "values", Map.of("type", "array", "items", Map.of("type", "number"))), "name", "values")),
                "data", object(Map.of("what", text, "id", text, "params", Map.of("type", "object"), "label_key", text,
                        "value_key", text, "by", Map.of("type", "string", "enum", List.of("day", "month", "label"))),
                        "what", "label_key", "value_key")), "type");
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
                case "read_my_data" -> {
                    String what = String.valueOf(args.get("what"));
                    if (!run.allowed().contains(Services.category(what))) {
                        yield "The person has switched off access to " + Services.category(what)
                                + ". Tell them they can turn it on in the assistant settings.";
                    }
                    yield trimmed(json.writeValueAsString(services.read(run.token, what, args.get("id"), args.get("params"))));
                }
                case "show_chart" -> {
                    if (run.charts.size() >= 3) {
                        yield "Three charts are enough for one message.";
                    }
                    Map<String, Object> chart = documents.chart(run.token, args, run.allowed());
                    run.charts.add(chart);
                    yield trimmed("The chart is shown under your reply: " + json.writeValueAsString(chart));
                }
                case "prepare_action" -> {
                    if (run.actions.size() >= 3 || !ACTIONS.contains(String.valueOf(args.get("action")))) {
                        yield "That button was not added.";
                    }
                    Map<String, Object> action = new LinkedHashMap<>();
                    for (String key : List.of("action", "label", "amount", "recipient", "note", "period", "format")) {
                        action.put(key, args.get(key) == null ? "" : String.valueOf(args.get(key)));
                    }
                    run.actions.add(action);
                    yield "The button is shown under your reply. Nothing has happened yet; the person has to complete it.";
                }
                case "remember" -> preferences.remember(run.settings, String.valueOf(args.get("fact")))
                        ? "Saved. They can see and delete it in the assistant settings." : "Not saved.";
                case "create_document" -> {
                    if (run.files.size() >= 4) {
                        yield "Four files are enough for one message.";
                    }
                    AiFile file = documents.make(run.owner, run.token, args, run.theme, run.allowed());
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
        String to = args.get("to") == null ? "" : args.get("to").toString().strip();
        email.put("to", to.isEmpty() ? run.settings.emailTo : to);
        email.put("subject", String.valueOf(args.get("subject")));
        String message = String.valueOf(args.get("message"));
        email.put("message", run.settings.signature.isEmpty() ? message : message + "\n\n" + run.settings.signature);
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
