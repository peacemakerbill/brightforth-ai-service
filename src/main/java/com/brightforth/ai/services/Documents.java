package com.brightforth.ai.services;

import com.brightforth.ai.clients.Services;
import com.brightforth.ai.documents.DocSpec;
import com.brightforth.ai.documents.Office;
import com.brightforth.ai.documents.Pdf;
import com.brightforth.ai.documents.Theme;
import com.brightforth.ai.models.AiFile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/** Makes documents, keeps them for their owner and fills their tables from the person's own records. */
@Service
public class Documents {
    public static final List<String> FORMATS = List.of("pdf", "docx", "xlsx", "csv");

    private final MongoTemplate mongo;
    private final Services services;

    public Documents(MongoTemplate mongo, Services services) {
        this.mongo = mongo;
        this.services = services;
    }

    public AiFile make(String owner, String token, Map<String, Object> args, String preferredTheme) {
        Map<String, Object> spec = filled(token, args);
        Object theme = args.get("theme") == null ? preferredTheme : args.get("theme");
        return save(owner, spec, String.valueOf(args.get("format")), String.valueOf(theme));
    }

    /** The same content in another format or theme. */
    public AiFile remake(String owner, String id, String format, String theme) {
        AiFile old = find(owner, id);
        if (old.spec == null) {
            throw new IllegalArgumentException("Only a document the assistant made can be restyled");
        }
        Map<String, Object> spec = new LinkedHashMap<>(old.spec);
        // A newly picked theme replaces a look that was described earlier.
        if (theme != null && !theme.equals(old.theme)) {
            spec.remove("style");
        }
        return save(owner, spec, format == null ? old.format : format, theme == null ? old.theme : theme);
    }

    private AiFile save(String owner, Map<String, Object> spec, String format, String themeId) {
        String wanted = FORMATS.contains(format) ? format : "pdf";
        Theme theme = Theme.of(themeId).with(spec.get("style") instanceof Map<?, ?> style ? style : null);
        DocSpec doc = DocSpec.from(spec);
        AiFile file = new AiFile();
        file.ownerId = owner;
        file.format = wanted;
        file.theme = theme.id();
        file.spec = spec;
        file.name = fileName(doc.title()) + "." + wanted;
        file.data = switch (wanted) {
            case "docx" -> Office.docx(doc, theme);
            case "xlsx" -> Office.xlsx(doc, theme);
            case "csv" -> Office.csv(doc);
            default -> Pdf.of(doc, theme);
        };
        return mongo.save(file);
    }

    public AiFile find(String owner, String id) {
        AiFile file = mongo.findOne(Query.query(Criteria.where("_id").is(id).and("ownerId").is(owner)), AiFile.class);
        if (file == null) {
            throw new IllegalArgumentException("That file is no longer here. Files are kept for seven days.");
        }
        return file;
    }

    public List<Map<String, Object>> recent(String owner) {
        Query query = Query.query(Criteria.where("ownerId").is(owner)).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(20);
        query.fields().exclude("data").exclude("spec");
        return mongo.find(query, AiFile.class).stream().map(Documents::describe).toList();
    }

    public static Map<String, Object> describe(AiFile file) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", file.id);
        out.put("name", file.name);
        out.put("format", file.format);
        out.put("theme", file.theme);
        out.put("uploaded", file.uploaded);
        if (file.data != null) {
            out.put("size", file.data.length);
        }
        return out;
    }

    private static String fileName(String title) {
        String name = title.replaceAll("[^\\p{L}\\p{N} _-]", " ").replaceAll("\\s+", " ").strip();
        if (name.length() > 60) {
            name = name.substring(0, 60).strip();
        }
        return name.isEmpty() ? "Document" : name;
    }

    /**
     * A section may name where its rows come from instead of listing them. The rows are then copied from the service,
     * so figures in a report are the recorded ones and not retyped by the assistant.
     */
    private Map<String, Object> filled(String token, Map<String, Object> args) {
        Map<String, Object> spec = new LinkedHashMap<>(args);
        List<Object> sections = new ArrayList<>();
        if (args.get("sections") instanceof List<?> given) {
            for (Object o : given) {
                if (o instanceof Map<?, ?> section && section.get("data") instanceof Map<?, ?> data) {
                    sections.add(fill(token, section, data));
                } else {
                    sections.add(o);
                }
            }
        }
        spec.put("sections", sections);
        return spec;
    }

    private Map<String, Object> fill(String token, Map<?, ?> section, Map<?, ?> data) {
        List<String> columns = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        if (data.get("fields") instanceof List<?> fields) {
            for (Object o : fields) {
                if (o instanceof Map<?, ?> f && f.get("key") != null) {
                    keys.add(f.get("key").toString());
                    columns.add(f.get("label") == null ? f.get("key").toString() : f.get("label").toString());
                }
            }
        }
        if (keys.isEmpty()) {
            throw new IllegalArgumentException("A data section needs fields");
        }
        Object body = services.read(token, String.valueOf(data.get("what")), data.get("id"), data.get("params"));
        List<List<String>> rows = new ArrayList<>();
        for (Object item : Services.rows(body)) {
            rows.add(keys.stream().map(k -> value(item, k)).toList());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("heading", section.get("heading"));
        String text = section.get("text") == null ? "" : section.get("text").toString();
        out.put("text", rows.isEmpty() ? (text + "\nNo records.").strip() : text);
        out.put("columns", columns);
        out.put("rows", rows);
        return out;
    }

    private static String value(Object item, String path) {
        Object at = item;
        for (String part : path.split("\\.")) {
            at = at instanceof Map<?, ?> m ? m.get(part) : null;
        }
        if (at == null) {
            return "";
        }
        String text = at.toString();
        // 2026-12-26T19:30:00.123 reads better as 2026-12-26 19:30.
        return text.matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d.*") ? text.substring(0, 16).replace('T', ' ') : text;
    }
}
