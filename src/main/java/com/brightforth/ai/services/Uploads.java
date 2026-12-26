package com.brightforth.ai.services;

import com.brightforth.ai.models.AiFile;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/** Files a person attaches in the chat: pictures, PDF, Word, Excel and plain text. Kept for seven days. */
@Service
public class Uploads {
    public static final int LARGEST = 10 * 1024 * 1024;
    private static final int LARGEST_PICTURE = 5 * 1024 * 1024;
    private static final int LARGEST_TEXT = 2 * 1024 * 1024;
    private static final int MOST_KEPT = 60;
    private static final int MOST_READ = 40000;
    private static final int LARGEST_PART = 8 * 1024 * 1024;

    private static final Map<String, String> PICTURES = Map.of("png", "image/png", "jpg", "image/jpeg", "jpeg", "image/jpeg",
            "gif", "image/gif", "webp", "image/webp");
    private static final List<String> TEXTS = List.of("txt", "csv", "md", "json", "log");

    private final MongoTemplate mongo;

    public Uploads(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public AiFile keep(String owner, String name, byte[] data) {
        String clean = name == null ? "" : name.replaceAll("[^\\p{L}\\p{N} ._()-]", " ").replaceAll("\\s+", " ").strip();
        int dot = clean.lastIndexOf('.');
        String kind = dot < 0 ? "" : clean.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (clean.length() > 90) {
            clean = clean.substring(0, 80).strip() + "." + kind;
        }
        if (data.length == 0) {
            throw new IllegalArgumentException("That file is empty");
        }
        boolean picture = PICTURES.containsKey(kind);
        boolean text = TEXTS.contains(kind);
        if (!picture && !text && !List.of("pdf", "docx", "xlsx").contains(kind)) {
            throw new IllegalArgumentException("Attach a picture, PDF, Word, Excel, CSV or text file");
        }
        int limit = picture ? LARGEST_PICTURE : text ? LARGEST_TEXT : LARGEST;
        if (data.length > limit) {
            throw new IllegalArgumentException("That file is too large. The limit for this kind is " + limit / 1024 / 1024 + " MB");
        }
        if (!looksRight(kind, data)) {
            throw new IllegalArgumentException("That file is not really a " + kind + " file");
        }
        Query mine = Query.query(Criteria.where("ownerId").is(owner).and("uploaded").is(true));
        if (mongo.count(mine, AiFile.class) >= MOST_KEPT) {
            throw new IllegalArgumentException("You have attached many files this week. Try again in a few days.");
        }
        AiFile file = new AiFile();
        file.ownerId = owner;
        file.name = clean;
        file.format = kind.equals("jpeg") ? "jpg" : kind;
        file.data = data;
        file.uploaded = true;
        return mongo.save(file);
    }

    private static boolean looksRight(String kind, byte[] d) {
        return switch (kind) {
            case "png" -> starts(d, 0x89, 'P', 'N', 'G');
            case "jpg", "jpeg" -> starts(d, 0xFF, 0xD8, 0xFF);
            case "gif" -> starts(d, 'G', 'I', 'F', '8');
            case "webp" -> starts(d, 'R', 'I', 'F', 'F') && d.length > 11 && d[8] == 'W' && d[9] == 'E' && d[10] == 'B' && d[11] == 'P';
            case "pdf" -> starts(d, '%', 'P', 'D', 'F');
            case "docx", "xlsx" -> starts(d, 'P', 'K', 3, 4);
            default -> true;
        };
    }

    private static boolean starts(byte[] data, int... wanted) {
        if (data.length < wanted.length) {
            return false;
        }
        for (int i = 0; i < wanted.length; i++) {
            if ((data[i] & 255) != wanted[i]) {
                return false;
            }
        }
        return true;
    }

    public static String picture(AiFile file) {
        return PICTURES.get(file.format);
    }

    /** The words inside a text, Word or Excel file, or null for a kind that has none to take out here. */
    public static String text(AiFile file) {
        String found;
        if (TEXTS.contains(file.format)) {
            found = new String(file.data, StandardCharsets.UTF_8);
        } else if ("docx".equals(file.format)) {
            found = plain(part(file.data, "word/document.xml").replace("</w:p>", "\n").replace("</w:tc>", "\t"));
        } else if ("xlsx".equals(file.format)) {
            found = sheet(file.data);
        } else {
            return null;
        }
        return found.length() > MOST_READ ? found.substring(0, MOST_READ) + "\n(The rest of the file is not included.)" : found;
    }

    private static final Pattern SHARED = Pattern.compile("<si>(.*?)</si>", Pattern.DOTALL);
    private static final Pattern ROW = Pattern.compile("<row[^>]*>(.*?)</row>", Pattern.DOTALL);
    private static final Pattern CELL = Pattern.compile("<c ([^>]*?)(?:/>|>(.*?)</c>)", Pattern.DOTALL);
    private static final Pattern VALUE = Pattern.compile("<v>(.*?)</v>|<t[^>]*>(.*?)</t>", Pattern.DOTALL);

    /** The first worksheet as tab separated lines. */
    private static String sheet(byte[] data) {
        List<String> shared = SHARED.matcher(part(data, "xl/sharedStrings.xml")).results().map(m -> plain(m.group(1))).toList();
        StringBuilder out = new StringBuilder();
        Matcher rows = ROW.matcher(part(data, "xl/worksheets/sheet1.xml"));
        while (rows.find() && out.length() < MOST_READ + 1) {
            Matcher cells = CELL.matcher(rows.group(1));
            while (cells.find()) {
                Matcher value = VALUE.matcher(cells.group(2) == null ? "" : cells.group(2));
                String text = "";
                if (value.find()) {
                    text = plain(value.group(1) != null ? value.group(1) : value.group(2));
                    if (cells.group(1).contains("t=\"s\"") && text.matches("\\d{1,6}") && Integer.parseInt(text) < shared.size()) {
                        text = shared.get(Integer.parseInt(text));
                    }
                }
                out.append(text).append('\t');
            }
            out.append('\n');
        }
        return out.toString();
    }

    /** One part of a Word or Excel package, read only up to a limit so a crafted file cannot fill the memory. */
    private static String part(byte[] data, String name) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.getName().equals(name)) {
                    return new String(zip.readNBytes(LARGEST_PART), StandardCharsets.UTF_8);
                }
            }
            return "";
        } catch (IOException e) {
            throw new IllegalArgumentException("That file could not be opened");
        }
    }

    private static String plain(String xml) {
        return xml.replaceAll("<[^>]*>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&").strip();
    }
}
