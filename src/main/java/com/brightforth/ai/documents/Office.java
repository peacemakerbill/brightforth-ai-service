package com.brightforth.ai.documents;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Word, Excel and CSV files, written with nothing but the Java library. */
public final class Office {
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String NUMBER = "-?\\d{1,12}(\\.\\d{1,8})?";

    private Office() {
    }

    public static byte[] csv(DocSpec spec) {
        StringBuilder out = new StringBuilder("\uFEFF");
        boolean any = false;
        for (DocSpec.Section s : spec.sections()) {
            if (s.columns().isEmpty()) {
                continue;
            }
            if (any) {
                out.append("\r\n");
            }
            any = true;
            line(out, s.columns());
            s.rows().forEach(r -> line(out, r));
        }
        if (!any) {
            line(out, List.of(spec.title()));
            spec.sections().forEach(s -> s.paragraphs().forEach(p -> line(out, List.of(p))));
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void line(StringBuilder out, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            String v = cells.get(i);
            // A spreadsheet would run a cell that starts like a formula.
            if (!v.isEmpty() && "=+-@\t".indexOf(v.charAt(0)) >= 0 && !v.matches(NUMBER)) {
                v = "'" + v;
            }
            if (i > 0) {
                out.append(',');
            }
            out.append('"').append(v.replace("\"", "\"\"")).append('"');
        }
        out.append("\r\n");
    }

    // Excel

    public static byte[] xlsx(DocSpec spec, Theme theme) {
        StringBuilder rows = new StringBuilder();
        int[] widest = new int[12];
        int row = 1;
        row = cells(rows, row, List.of(spec.title()), 1, widest, false);
        if (!spec.subtitle().isBlank()) {
            row = cells(rows, row, List.of(spec.subtitle()), 0, widest, false);
        }
        for (DocSpec.Section s : spec.sections()) {
            row++;
            if (!s.heading().isBlank()) {
                row = cells(rows, row, List.of(s.heading()), 2, widest, false);
            }
            for (String p : s.paragraphs()) {
                row = cells(rows, row, List.of(p), 0, widest, false);
            }
            if (!s.columns().isEmpty()) {
                row = cells(rows, row, s.columns(), 3, widest, true);
                for (int i = 0; i < s.rows().size(); i++) {
                    row = cells(rows, row, s.rows().get(i), i % 2 == 1 ? 4 : 0, widest, true);
                }
            }
        }
        StringBuilder cols = new StringBuilder("<cols>");
        for (int i = 0; i < widest.length; i++) {
            cols.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1).append("\" width=\"")
                    .append(Math.min(60, Math.max(12, widest[i] + 3))).append("\" customWidth=\"1\"/>");
        }
        cols.append("</cols>");
        String font = switch (theme.font()) {
            case "serif" -> "Cambria";
            case "mono" -> "Consolas";
            default -> "Calibri";
        };
        String styles = XML + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<fonts count=\"4\">" + xfont(font, 11, "1F1F1F", false) + xfont(font, 18, theme.primary(), true)
                + xfont(font, 13, theme.accent(), true) + xfont(font, 11, "FFFFFF", true) + "</fonts>"
                + "<fills count=\"4\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>"
                + fill(theme.primary()) + fill(theme.zebra()) + "</fills>"
                + "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs>"
                + "<cellXfs count=\"5\">" + xf(0, 0) + xf(1, 0) + xf(2, 0) + xf(3, 2) + xf(0, 3) + "</cellXfs></styleSheet>";
        Map<String, String> parts = new LinkedHashMap<>();
        parts.put("[Content_Types].xml", types(
                override("/xl/workbook.xml", "spreadsheetml.sheet.main+xml")
                        + override("/xl/worksheets/sheet1.xml", "spreadsheetml.worksheet+xml")
                        + override("/xl/styles.xml", "spreadsheetml.styles+xml")));
        parts.put("_rels/.rels", rels(rel(1, "officeDocument", "xl/workbook.xml")));
        parts.put("xl/workbook.xml", XML + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\""
                + REL + "\"><sheets><sheet name=\"Report\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        parts.put("xl/_rels/workbook.xml.rels", rels(rel(1, "worksheet", "worksheets/sheet1.xml") + rel(2, "styles", "styles.xml")));
        parts.put("xl/styles.xml", styles);
        parts.put("xl/worksheets/sheet1.xml", XML + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + cols + "<sheetData>" + rows + "</sheetData><pageSetup orientation=\""
                + (spec.landscape() ? "landscape" : "portrait") + "\"/></worksheet>");
        return zip(parts);
    }

    private static int cells(StringBuilder out, int row, List<String> values, int style, int[] widest, boolean measure) {
        out.append("<row r=\"").append(row).append("\">");
        for (int i = 0; i < values.size(); i++) {
            String v = values.get(i);
            String at = "" + (char) ('A' + i) + row;
            if (measure) {
                widest[i] = Math.max(widest[i], v.length());
            }
            // Long digit strings such as phone numbers stay text, so they are not rounded.
            if (measure && v.matches(NUMBER) && !(v.length() > 1 && v.charAt(0) == '0' && v.charAt(1) != '.') && v.length() < 12) {
                out.append("<c r=\"").append(at).append("\" s=\"").append(style).append("\"><v>").append(v).append("</v></c>");
            } else {
                out.append("<c r=\"").append(at).append("\" s=\"").append(style).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        .append(escape(v)).append("</t></is></c>");
            }
        }
        out.append("</row>");
        return row + 1;
    }

    private static String xfont(String name, int size, String colour, boolean bold) {
        return "<font>" + (bold ? "<b/>" : "") + "<sz val=\"" + size + "\"/><color rgb=\"FF" + colour + "\"/><name val=\"" + name + "\"/></font>";
    }

    private static String fill(String colour) {
        return "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF" + colour + "\"/></patternFill></fill>";
    }

    private static String xf(int font, int fill) {
        return "<xf numFmtId=\"0\" fontId=\"" + font + "\" fillId=\"" + fill + "\" borderId=\"0\" applyFont=\"1\" applyFill=\"1\"/>";
    }

    // Word

    public static byte[] docx(DocSpec spec, Theme theme, Logo logo) {
        String font = switch (theme.font()) {
            case "serif" -> "Cambria";
            case "mono" -> "Consolas";
            default -> "Calibri";
        };
        boolean band = "band".equals(theme.header());
        StringBuilder body = new StringBuilder();
        if (logo != null) {
            body.append(drawing(logo));
        }
        String under = "line".equals(theme.header())
                ? "<w:pBdr><w:bottom w:val=\"single\" w:sz=\"18\" w:space=\"6\" w:color=\"" + theme.accent() + "\"/></w:pBdr>" : "";
        String shade = band ? "<w:shd w:val=\"clear\" w:fill=\"" + theme.primary() + "\"/>" : "";
        paragraph(body, spec.title(), font, 26, band ? "FFFFFF" : theme.primary(), true, under + shade);
        if (!spec.subtitle().isBlank()) {
            paragraph(body, spec.subtitle(), font, 11, "6B6B6B", false, "");
        }
        for (DocSpec.Section s : spec.sections()) {
            if (!s.heading().isBlank()) {
                paragraph(body, s.heading(), font, 14, theme.accent(), true, "<w:keepNext/><w:spacing w:before=\"240\"/>");
            }
            for (String p : s.paragraphs()) {
                paragraph(body, p, font, 11, "1F1F1F", false, "");
            }
            if (!s.columns().isEmpty()) {
                body.append("<w:tbl><w:tblPr><w:tblW w:w=\"5000\" w:type=\"pct\"/><w:tblBorders>")
                        .append("<w:bottom w:val=\"single\" w:sz=\"4\" w:color=\"D9D9D9\"/>")
                        .append("<w:insideH w:val=\"single\" w:sz=\"4\" w:color=\"D9D9D9\"/></w:tblBorders>")
                        .append("<w:tblCellMar><w:left w:w=\"90\" w:type=\"dxa\"/><w:right w:w=\"90\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>");
                int[] widths = twips(s, spec.landscape() ? 14838 : 9906);
                for (int w : widths) {
                    body.append("<w:gridCol w:w=\"").append(w).append("\"/>");
                }
                body.append("</w:tblGrid>");
                tableRow(body, s.columns(), widths, font, "FFFFFF", true, theme.primary(), true);
                for (int i = 0; i < s.rows().size(); i++) {
                    tableRow(body, s.rows().get(i), widths, font, "1F1F1F", false, i % 2 == 1 ? theme.zebra() : null, false);
                }
                body.append("</w:tbl>");
                paragraph(body, "", font, 6, "1F1F1F", false, "");
            }
        }
        String size = spec.landscape() ? "<w:pgSz w:w=\"16838\" w:h=\"11906\" w:orient=\"landscape\"/>" : "<w:pgSz w:w=\"11906\" w:h=\"16838\"/>";
        Map<String, String> parts = new LinkedHashMap<>();
        parts.put("[Content_Types].xml", types((logo == null ? "" : "<Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>")
                + override("/word/document.xml", "wordprocessingml.document.main+xml")));
        parts.put("_rels/.rels", rels(rel(1, "officeDocument", "word/document.xml")));
        parts.put("word/document.xml", XML + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>"
                + body + "<w:sectPr>" + size + "<w:pgMar w:top=\"1000\" w:right=\"1000\" w:bottom=\"1000\" w:left=\"1000\"/></w:sectPr></w:body></w:document>");
        if (logo == null) {
            return zip(parts);
        }
        parts.put("word/_rels/document.xml.rels", rels(rel(1, "image", "media/logo.jpeg")));
        return zip(parts, Map.of("word/media/logo.jpeg", logo.jpeg()));
    }

    /** The logo as a right aligned picture, 1.3 cm high and no wider than 4 cm. */
    private static String drawing(Logo logo) {
        long high = 468000;
        long across = Math.min(1440000, high * logo.width() / Math.max(1, logo.height()));
        high = across * logo.height() / Math.max(1, logo.width());
        String size = "cx=\"" + across + "\" cy=\"" + high + "\"";
        return "<w:p><w:pPr><w:jc w:val=\"right\"/></w:pPr><w:r><w:drawing>"
                + "<wp:inline xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\">"
                + "<wp:extent " + size + "/><wp:docPr id=\"1\" name=\"Logo\"/>"
                + "<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">"
                + "<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
                + "<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
                + "<pic:nvPicPr><pic:cNvPr id=\"1\" name=\"logo.jpeg\"/><pic:cNvPicPr/></pic:nvPicPr>"
                + "<pic:blipFill><a:blip xmlns:r=\"" + REL + "\" r:embed=\"rId1\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>"
                + "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext " + size + "/></a:xfrm>"
                + "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic>"
                + "</wp:inline></w:drawing></w:r></w:p>";
    }

    private static void paragraph(StringBuilder out, String text, String font, int size, String colour, boolean bold, String props) {
        out.append("<w:p><w:pPr>").append(props).append("</w:pPr>").append(run(text, font, size, colour, bold)).append("</w:p>");
    }

    private static String run(String text, String font, int size, String colour, boolean bold) {
        return "<w:r><w:rPr><w:rFonts w:ascii=\"" + font + "\" w:hAnsi=\"" + font + "\"/>" + (bold ? "<w:b/>" : "")
                + "<w:color w:val=\"" + colour + "\"/><w:sz w:val=\"" + size * 2 + "\"/></w:rPr><w:t xml:space=\"preserve\">"
                + escape(text) + "</w:t></w:r>";
    }

    private static void tableRow(StringBuilder out, List<String> cells, int[] widths, String font, String colour, boolean bold, String fill, boolean head) {
        out.append("<w:tr>").append(head ? "<w:trPr><w:tblHeader/></w:trPr>" : "");
        for (int i = 0; i < cells.size(); i++) {
            String c = cells.get(i);
            out.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(widths[i]).append("\" w:type=\"dxa\"/>").append(fill == null ? "" : "<w:shd w:val=\"clear\" w:fill=\"" + fill + "\"/>")
                    .append("</w:tcPr><w:p>").append(run(c, font, 10, colour, bold)).append("</w:p></w:tc>");
        }
        out.append("</w:tr>");
    }

    /** Column widths that follow how long the text in each column is. */
    private static int[] twips(DocSpec.Section s, int room) {
        float[] weights = Weights.of(s);
        float total = 0;
        for (float w : weights) {
            total += w;
        }
        int[] widths = new int[weights.length];
        for (int i = 0; i < weights.length; i++) {
            widths[i] = (int) (room * weights[i] / total);
        }
        return widths;
    }

    // The package shared by Word and Excel

    private static String types(String overrides) {
        return XML + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" + overrides + "</Types>";
    }

    private static String override(String part, String type) {
        return "<Override PartName=\"" + part + "\" ContentType=\"application/vnd.openxmlformats-officedocument." + type + "\"/>";
    }

    private static String rels(String inner) {
        return XML + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" + inner + "</Relationships>";
    }

    private static String rel(int id, String type, String target) {
        return "<Relationship Id=\"rId" + id + "\" Type=\"" + REL + "/" + type + "\" Target=\"" + target + "\"/>";
    }

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static byte[] zip(Map<String, String> parts) {
        return zip(parts, Map.of());
    }

    private static byte[] zip(Map<String, String> parts, Map<String, byte[]> pictures) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
                for (Map.Entry<String, String> part : parts.entrySet()) {
                    zip.putNextEntry(new ZipEntry(part.getKey()));
                    zip.write(part.getValue().getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
                for (Map.Entry<String, byte[]> picture : pictures.entrySet()) {
                    zip.putNextEntry(new ZipEntry(picture.getKey()));
                    zip.write(picture.getValue());
                    zip.closeEntry();
                }
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
