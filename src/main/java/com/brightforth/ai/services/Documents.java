package com.brightforth.ai.services;

import com.brightforth.ai.clients.Services;
import com.brightforth.ai.documents.DocSpec;
import com.brightforth.ai.documents.Office;
import com.brightforth.ai.documents.Logo;
import com.brightforth.ai.documents.Pdf;
import com.brightforth.ai.documents.Theme;
import com.brightforth.ai.models.AiFile;
import com.brightforth.ai.models.AiSettings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    private final Preferences preferences;

    public Documents(MongoTemplate mongo, Services services, Preferences preferences) {
        this.preferences = preferences;
        this.mongo = mongo;
        this.services = services;
    }

    public AiFile make(String owner, String token, Map<String, Object> args, String preferredTheme, Set<String> allowed) {
        Map<String, Object> spec = filled(token, args, allowed);
        AiSettings settings = preferences.of(owner);
        if (spec.get("landscape") == null) {
            spec.put("landscape", settings.landscape);
        }
        Object theme = args.get("theme") != null ? args.get("theme") : preferredTheme != null ? preferredTheme : settings.theme;
        Object format = args.get("format") != null ? args.get("format") : settings.format;
        return save(owner, spec, String.valueOf(format), String.valueOf(theme));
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
        AiSettings settings = preferences.of(owner);
        if (!settings.letterhead.isEmpty()) {
            doc = new DocSpec(doc.title(), doc.subtitle().isBlank() ? settings.letterhead : settings.letterhead + " | " + doc.subtitle(),
                    doc.landscape(), doc.sections());
        }
        Logo logo = Preferences.logoOf(settings);
        AiFile file = new AiFile();
        file.ownerId = owner;
        file.format = wanted;
        file.theme = theme.id();
        file.spec = spec;
        file.name = fileName(doc.title()) + "." + wanted;
        file.data = switch (wanted) {
            case "docx" -> Office.docx(doc, theme, logo);
            case "xlsx" -> Office.xlsx(doc, theme);
            case "csv" -> Office.csv(doc);
            default -> Pdf.of(doc, theme, logo);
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
    private Map<String, Object> filled(String token, Map<String, Object> args, Set<String> allowed) {
        Map<String, Object> spec = new LinkedHashMap<>(args);
        List<Object> sections = new ArrayList<>();
        if (args.get("sections") instanceof List<?> given) {
            for (Object o : given) {
                if (o instanceof Map<?, ?> section && section.get("chart") instanceof Map<?, ?> chart) {
                    sections.add(charted(section, chart(token, chart, allowed)));
                } else if (o instanceof Map<?, ?> section && section.get("data") instanceof Map<?, ?> data) {
                    sections.add(fill(token, section, data, allowed));
                } else {
                    sections.add(o);
                }
            }
        }
        spec.put("sections", sections);
        return spec;
    }

    private Map<String, Object> fill(String token, Map<?, ?> section, Map<?, ?> data, Set<String> allowed) {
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
        Object body = read(token, data, allowed);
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

    private Object read(String token, Map<?, ?> data, Set<String> allowed) {
        String what = String.valueOf(data.get("what"));
        if (!allowed.contains(Services.category(what))) {
            throw new IllegalArgumentException("The person has switched off access to " + Services.category(what)
                    + ". They can turn it on in the assistant settings.");
        }
        return services.read(token, what, data.get("id"), data.get("params"));
    }

    /**
     * A chart's labels and figures, ready to draw. They come either as given or, better, from the person's records,
     * added up by day, month or label so that the assistant does no arithmetic.
     */
    public Map<String, Object> chart(String token, Map<?, ?> args, Set<String> allowed) {
        List<String> labels = new ArrayList<>();
        List<Map<String, Object>> series = new ArrayList<>();
        if (args.get("data") instanceof Map<?, ?> data) {
            String labelKey = String.valueOf(data.get("label_key"));
            String valueKey = String.valueOf(data.get("value_key"));
            String by = String.valueOf(data.get("by"));
            Map<String, java.math.BigDecimal> totals = new java.util.TreeMap<>();
            for (Object item : Services.rows(read(token, data, allowed))) {
                String label = value(item, labelKey);
                if ("month".equals(by) && label.length() >= 7) {
                    label = label.substring(0, 7);
                } else if ("day".equals(by) && label.length() >= 10) {
                    label = label.substring(0, 10);
                }
                try {
                    totals.merge(label, new java.math.BigDecimal(value(item, valueKey)).abs(), java.math.BigDecimal::add);
                } catch (NumberFormatException e) {
                    // A record without a figure is left out.
                }
            }
            List<Double> values = new ArrayList<>();
            totals.entrySet().stream().skip(Math.max(0, totals.size() - 24L)).forEach(e -> {
                labels.add(e.getKey());
                values.add(e.getValue().doubleValue());
            });
            series.add(Map.of("name", args.get("unit") == null ? "Total" : String.valueOf(args.get("unit")), "values", values));
        } else {
            if (args.get("labels") instanceof List<?> l) {
                l.stream().limit(24).forEach(x -> labels.add(String.valueOf(x)));
            }
            if (args.get("series") instanceof List<?> l) {
                for (Object o : l.stream().limit(4).toList()) {
                    if (o instanceof Map<?, ?> m && m.get("values") instanceof List<?> v) {
                        List<Double> values = new ArrayList<>();
                        for (int i = 0; i < labels.size(); i++) {
                            values.add(i < v.size() && v.get(i) instanceof Number n ? n.doubleValue() : 0d);
                        }
                        series.add(Map.of("name", String.valueOf(m.get("name")), "values", values));
                    }
                }
            }
        }
        if (labels.isEmpty() || series.isEmpty()) {
            throw new IllegalArgumentException("There are no figures to draw");
        }
        String type = String.valueOf(args.get("type"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("title", args.get("title") == null ? "" : String.valueOf(args.get("title")));
        out.put("type", List.of("bar", "line", "pie").contains(type) ? type : "bar");
        out.put("labels", labels);
        out.put("series", series);
        return out;
    }

    private static Map<String, Object> charted(Map<?, ?> section, Map<String, Object> chart) {
        List<?> labels = (List<?>) chart.get("labels");
        List<?> series = (List<?>) chart.get("series");
        List<String> columns = new ArrayList<>(List.of(""));
        series.forEach(s -> columns.add(String.valueOf(((Map<?, ?>) s).get("name"))));
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) {
            List<String> row = new ArrayList<>(List.of(String.valueOf(labels.get(i))));
            for (Object s : series) {
                double v = (Double) ((List<?>) ((Map<?, ?>) s).get("values")).get(i);
                row.add(java.math.BigDecimal.valueOf(v).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
            }
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("heading", section.get("heading") == null ? chart.get("title") : section.get("heading"));
        out.put("text", section.get("text"));
        out.put("columns", columns);
        out.put("rows", rows);
        out.put("chart", chart.get("type"));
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
