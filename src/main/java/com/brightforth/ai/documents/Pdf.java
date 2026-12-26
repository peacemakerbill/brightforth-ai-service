package com.brightforth.ai.documents;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A PDF with a title, paragraphs and tables, using the fonts every reader already has. Those cover Latin letters, so a
 * letter from another script shows as a question mark; Word and Excel files keep every script.
 */
public final class Pdf {
    private static final Charset LATIN = Charset.forName("windows-1252");
    private static final float MARGIN = 46;

    private final Theme theme;
    private final float wide;
    private final float tall;
    private Logo logo;
    private final List<StringBuilder> pages = new ArrayList<>();
    private StringBuilder page;
    private float y;

    private Pdf(Theme theme, boolean landscape) {
        this.theme = theme;
        this.wide = landscape ? 842 : 595;
        this.tall = landscape ? 595 : 842;
        newPage();
    }

    public static byte[] of(DocSpec spec, Theme theme, Logo logo) {
        Pdf pdf = new Pdf(theme, spec.landscape());
        pdf.logo = logo;
        pdf.title(spec.title(), spec.subtitle());
        pdf.drawLogo();
        for (DocSpec.Section s : spec.sections()) {
            pdf.section(s);
        }
        return pdf.bytes();
    }

    private void newPage() {
        page = new StringBuilder();
        pages.add(page);
        y = tall - MARGIN;
    }

    private void title(String title, String subtitle) {
        float room = wide - 2 * MARGIN;
        List<String> lines = wrap(title, 22, true, room - (logo == null ? 24 : 140));
        if ("band".equals(theme.header())) {
            float height = lines.size() * 27 + (subtitle.isBlank() ? 24 : 42);
            box(0, tall - height - 18, wide, height + 18, theme.primary());
            box(0, tall - height - 23, wide, 5, theme.accent());
            y = tall - 34;
            for (String l : lines) {
                y -= 22;
                text(l, MARGIN, y, 22, true, "FFFFFF");
                y -= 5;
            }
            if (!subtitle.isBlank()) {
                y -= 14;
                text(wrap(subtitle, 11, false, room).get(0), MARGIN, y, 11, false, "E8E8E8");
            }
            y = tall - height - 46;
            return;
        }
        for (String l : lines) {
            y -= 22;
            text(l, MARGIN, y, 22, true, theme.primary());
            y -= 5;
        }
        if (!subtitle.isBlank()) {
            y -= 13;
            text(wrap(subtitle, 11, false, room).get(0), MARGIN, y, 11, false, "6B6B6B");
        }
        y -= 12;
        if ("line".equals(theme.header())) {
            box(MARGIN, y, room, 2.5f, theme.accent());
        }
        y -= 12;
    }

    private void section(DocSpec.Section s) {
        float room = wide - 2 * MARGIN;
        if (!s.heading().isBlank()) {
            keep(56);
            y -= 10;
            for (String l : wrap(s.heading(), 13.5f, true, room)) {
                y -= 15;
                text(l, MARGIN, y, 13.5f, true, theme.accent());
                y -= 4;
            }
            y -= 3;
        }
        for (String p : s.paragraphs()) {
            for (String l : wrap(p, 10.5f, false, room)) {
                keep(15);
                y -= 11;
                text(l, MARGIN, y, 10.5f, false, "1F1F1F");
                y -= 4;
            }
            y -= 5;
        }
        if (!s.columns().isEmpty()) {
            if (s.chart().isEmpty() || !chart(s, room)) {
                table(s, room);
            }
        }
    }

    /** The logo sits at the top right of the first page. */
    private void drawLogo() {
        if (logo == null) {
            return;
        }
        float h = 38;
        float w = Math.min(120, h * logo.width() / Math.max(1, logo.height()));
        h = w * logo.height() / Math.max(1, logo.width());
        float x = wide - MARGIN - w;
        float bottom = tall - 24 - h;
        page = pages.get(0);
        box(x - 5, bottom - 5, w + 10, h + 10, "FFFFFF");
        page.append("q ").append(num(w)).append(" 0 0 ").append(num(h)).append(' ').append(num(x)).append(' ')
                .append(num(bottom)).append(" cm /Logo Do Q\n");
        page = pages.get(pages.size() - 1);
    }

    /** Bars for the figures, one colour for each series. A line or pie request is drawn as bars too. */
    private boolean chart(DocSpec.Section s, float room) {
        List<List<String>> rows = s.rows();
        int series = s.columns().size() - 1;
        if (rows.isEmpty() || rows.size() > 24 || series < 1) {
            return false;
        }
        double most = 0;
        for (List<String> row : rows) {
            for (int i = 1; i <= series; i++) {
                most = Math.max(most, Math.abs(number(row.get(i))));
            }
        }
        if (most == 0) {
            return false;
        }
        float high = 150;
        keep(high + 50);
        y -= high + 14;
        float slot = room / rows.size();
        float bar = Math.min(34, slot * 0.72f / series);
        String[] colours = {theme.primary(), theme.accent(), "9CA3AF", "D1D5DB"};
        for (int r = 0; r < rows.size(); r++) {
            float x = MARGIN + slot * r + (slot - bar * series) / 2;
            for (int i = 1; i <= series; i++) {
                float h = (float) (Math.abs(number(rows.get(r).get(i))) / most * (high - 14));
                box(x, y, bar - 1, h, colours[(i - 1) % colours.length]);
                if (series == 1 && rows.size() <= 12) {
                    text(rows.get(r).get(i), x, y + h + 3, 7.5f, false, "4B5563");
                }
                x += bar;
            }
            String label = wrap(rows.get(r).get(0), 7.5f, false, slot - 2).get(0);
            text(label, MARGIN + slot * r + Math.max(1, (slot - measure(label, 7.5f, false)) / 2), y - 11, 7.5f, false, "4B5563");
        }
        box(MARGIN, y, room, 0.8f, "9CA3AF");
        y -= 24;
        if (series > 1) {
            float x = MARGIN;
            for (int i = 1; i <= series; i++) {
                box(x, y, 8, 8, colours[(i - 1) % colours.length]);
                text(s.columns().get(i), x + 12, y + 1, 8, false, "1F1F1F");
                x += 26 + measure(s.columns().get(i), 8, false);
            }
            y -= 12;
        }
        return true;
    }

    private static double number(String s) {
        try {
            return Double.parseDouble(s.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void table(DocSpec.Section s, float room) {
        int n = s.columns().size();
        float[] weight = Weights.of(s);
        float total = 0;
        for (float w : weight) {
            total += w;
        }
        float[] width = new float[n];
        for (int i = 0; i < n; i++) {
            width[i] = room * weight[i] / total;
        }
        y -= 4;
        keep(44);
        row(s.columns(), width, true, theme.primary());
        for (int r = 0; r < s.rows().size(); r++) {
            if (y - height(s.rows().get(r), width, false) < MARGIN + 14) {
                newPage();
                row(s.columns(), width, true, theme.primary());
            }
            row(s.rows().get(r), width, false, r % 2 == 1 ? theme.zebra() : null);
        }
        y -= 10;
    }

    private float height(List<String> cells, float[] width, boolean bold) {
        int lines = 1;
        for (int i = 0; i < cells.size(); i++) {
            lines = Math.max(lines, Math.min(12, wrap(cells.get(i), 9, bold, width[i] - 10).size()));
        }
        return lines * 11.5f + 8;
    }

    private void row(List<String> cells, float[] width, boolean head, String fill) {
        float high = height(cells, width, head);
        float total = 0;
        for (float w : width) {
            total += w;
        }
        if (fill != null) {
            box(MARGIN, y - high, total, high, fill);
        }
        box(MARGIN, y - high, total, 0.5f, "DDDDDD");
        float x = MARGIN;
        for (int i = 0; i < cells.size(); i++) {
            List<String> lines = wrap(cells.get(i), 9, head, width[i] - 10);
            for (int l = 0; l < Math.min(12, lines.size()); l++) {
                text(lines.get(l), x + 5, y - 12 - l * 11.5f, 9, head, head ? "FFFFFF" : "1F1F1F");
            }
            x += width[i];
        }
        y -= high;
    }

    private void keep(float needed) {
        if (y - needed < MARGIN + 14) {
            newPage();
        }
    }

    /** The width of one letter as a share of the font size. Close enough to wrap lines without overflowing. */
    private float letter(char c, boolean bold) {
        if ("mono".equals(theme.font())) {
            return 0.6f;
        }
        float share;
        if ("il.,:;'|!".indexOf(c) >= 0) {
            share = 0.28f;
        } else if ("fjtr()[]-/ ".indexOf(c) >= 0) {
            share = 0.34f;
        } else if ("mwMW@%".indexOf(c) >= 0) {
            share = 0.9f;
        } else if (Character.isUpperCase(c)) {
            share = 0.7f;
        } else {
            share = 0.56f;
        }
        return bold ? share * 1.07f : share;
    }

    private float measure(String s, float size, boolean bold) {
        float w = 0;
        for (int i = 0; i < s.length(); i++) {
            w += letter(s.charAt(i), bold) * size;
        }
        return w;
    }

    private List<String> wrap(String text, float size, boolean bold, float room) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (measure(candidate, size, bold) <= room) {
                line = new StringBuilder(candidate);
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
            }
            line = new StringBuilder();
            for (int i = 0; i < word.length(); i++) {
                if (measure(line.toString() + word.charAt(i), size, bold) > room && !line.isEmpty()) {
                    lines.add(line.toString());
                    line = new StringBuilder();
                }
                line.append(word.charAt(i));
            }
        }
        lines.add(line.toString());
        return lines;
    }

    private static String num(float f) {
        return String.format(Locale.ROOT, "%.2f", f);
    }

    private static String rgb(String hex) {
        int v = Integer.parseInt(hex, 16);
        return num((v >> 16 & 255) / 255f) + " " + num((v >> 8 & 255) / 255f) + " " + num((v & 255) / 255f);
    }

    private void box(float x, float bottom, float w, float h, String colour) {
        page.append(rgb(colour)).append(" rg ").append(num(x)).append(' ').append(num(bottom)).append(' ')
                .append(num(w)).append(' ').append(num(h)).append(" re f\n");
    }

    private void text(String s, float x, float base, float size, boolean bold, String colour) {
        // Each byte becomes one character again when the page is written out in the same charset.
        String bytes = new String(s.getBytes(LATIN), LATIN).replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
        page.append("BT /").append(bold ? "F2" : "F1").append(' ').append(num(size)).append(" Tf ").append(rgb(colour))
                .append(" rg ").append(num(x)).append(' ').append(num(base)).append(" Td (").append(bytes).append(") Tj ET\n");
    }

    private byte[] bytes() {
        String[] names = switch (theme.font()) {
            case "serif" -> new String[] {"Times-Roman", "Times-Bold"};
            case "mono" -> new String[] {"Courier", "Courier-Bold"};
            default -> new String[] {"Helvetica", "Helvetica-Bold"};
        };
        for (int i = 0; i < pages.size(); i++) {
            page = pages.get(i);
            text("Page " + (i + 1) + " of " + pages.size(), wide - MARGIN - 56, 24, 8, false, "8A8A8A");
            text("Made with Brightforth", MARGIN, 24, 8, false, "8A8A8A");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        write(out, "%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n");
        StringBuilder kids = new StringBuilder();
        // With a logo its picture is object 5, so the pages start one later.
        int first = logo == null ? 5 : 6;
        for (int i = 0; i < pages.size(); i++) {
            kids.append(first + i * 2).append(" 0 R ");
        }
        object(out, offsets, "<< /Type /Catalog /Pages 2 0 R >>");
        object(out, offsets, "<< /Type /Pages /Count " + pages.size() + " /Kids [" + kids + "] >>");
        for (String name : names) {
            object(out, offsets, "<< /Type /Font /Subtype /Type1 /BaseFont /" + name + " /Encoding /WinAnsiEncoding >>");
        }
        if (logo != null) {
            offsets.add(out.size());
            write(out, offsets.size() + " 0 obj\n<< /Type /XObject /Subtype /Image /Width " + logo.width() + " /Height "
                    + logo.height() + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length "
                    + logo.jpeg().length + " >>\nstream\n");
            out.write(logo.jpeg(), 0, logo.jpeg().length);
            write(out, "\nendstream\nendobj\n");
        }
        for (int i = 0; i < pages.size(); i++) {
            object(out, offsets, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + num(wide) + " " + num(tall)
                    + "] /Resources << /Font << /F1 3 0 R /F2 4 0 R >>"
                    + (logo == null ? "" : " /XObject << /Logo 5 0 R >>") + " >> /Contents " + (first + 1 + i * 2) + " 0 R >>");
            String content = pages.get(i).toString();
            object(out, offsets, "<< /Length " + content.getBytes(LATIN).length + " >>\nstream\n" + content + "endstream");
        }
        int xref = out.size();
        write(out, "xref\n0 " + (offsets.size() + 1) + "\n0000000000 65535 f \n");
        offsets.forEach(o -> write(out, String.format(Locale.ROOT, "%010d 00000 n \n", o)));
        write(out, "trailer\n<< /Size " + (offsets.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
        return out.toByteArray();
    }

    private static void object(ByteArrayOutputStream out, List<Integer> offsets, String body) {
        offsets.add(out.size());
        write(out, offsets.size() + " 0 obj\n" + body + "\nendobj\n");
    }

    private static void write(ByteArrayOutputStream out, String s) {
        byte[] b = s.getBytes(LATIN);
        out.write(b, 0, b.length);
    }
}
