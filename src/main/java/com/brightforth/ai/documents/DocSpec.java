package com.brightforth.ai.documents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What goes into a document: a title and sections of paragraphs and tables. */
public record DocSpec(String title, String subtitle, boolean landscape, List<Section> sections) {

    /** A chart is bar, line or pie when the table also holds the figures of a chart, and empty otherwise. */
    public record Section(String heading, List<String> paragraphs, List<String> columns, List<List<String>> rows, String chart) {
    }

    private static final int MOST_SECTIONS = 60;
    private static final int MOST_ROWS = 3000;
    private static final int MOST_COLUMNS = 12;
    private static final int MOST_TEXT = 4000;

    /** Reads the arguments the assistant sends. Anything missing is left out; sizes are capped. */
    public static DocSpec from(Map<?, ?> args) {
        List<Section> sections = new ArrayList<>();
        int rowsLeft = MOST_ROWS;
        for (Object o : list(args.get("sections"))) {
            if (!(o instanceof Map<?, ?> m) || sections.size() >= MOST_SECTIONS) {
                continue;
            }
            List<String> paragraphs = new ArrayList<>();
            for (String p : text(m.get("text")).split("\n")) {
                if (!p.isBlank()) {
                    paragraphs.add(p.strip());
                }
            }
            List<String> columns = new ArrayList<>();
            for (Object c : list(m.get("columns"))) {
                if (columns.size() < MOST_COLUMNS) {
                    columns.add(text(c));
                }
            }
            List<List<String>> rows = new ArrayList<>();
            for (Object r : list(m.get("rows"))) {
                if (columns.isEmpty() || rowsLeft <= 0) {
                    break;
                }
                List<?> cells = list(r);
                List<String> row = new ArrayList<>();
                for (int i = 0; i < columns.size(); i++) {
                    row.add(i < cells.size() ? text(cells.get(i)) : "");
                }
                rows.add(row);
                rowsLeft--;
            }
            String chart = text(m.get("chart"));
            sections.add(new Section(text(m.get("heading")), paragraphs, columns, rows,
                    List.of("bar", "line", "pie").contains(chart) ? chart : ""));
        }
        String title = text(args.get("title"));
        return new DocSpec(title.isBlank() ? "Document" : title, text(args.get("subtitle")),
                Boolean.TRUE.equals(args.get("landscape")), sections);
    }

    private static List<?> list(Object value) {
        return value instanceof List<?> l ? l : List.of();
    }

    /** Text without control characters, which neither XML nor PDF accepts. */
    private static String text(Object value) {
        if (value == null) {
            return "";
        }
        String s = value.toString().replaceAll("[\\p{Cntrl}&&[^\n]]", " ");
        return s.length() > MOST_TEXT ? s.substring(0, MOST_TEXT) : s;
    }
}
