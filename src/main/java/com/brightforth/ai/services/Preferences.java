package com.brightforth.ai.services;

import com.brightforth.ai.documents.Logo;
import com.brightforth.ai.documents.Theme;
import com.brightforth.ai.models.AiSettings;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

/** Reads and saves each person's choices for the assistant. */
@Service
public class Preferences {
    private static final int MOST_MEMORIES = 50;

    private final MongoTemplate mongo;

    public Preferences(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public AiSettings of(String owner) {
        AiSettings found = mongo.findById(owner, AiSettings.class);
        if (found == null) {
            found = new AiSettings();
            found.ownerId = owner;
        }
        return found;
    }

    public Map<String, Object> view(AiSettings s) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("readAccount", s.readAccount);
        out.put("readWallet", s.readWallet);
        out.put("readFunding", s.readFunding);
        out.put("readSocial", s.readSocial);
        out.put("readChats", s.readChats);
        out.put("callMe", s.callMe);
        out.put("instructions", s.instructions);
        out.put("tone", s.tone);
        out.put("length", s.length);
        out.put("language", s.language);
        out.put("suggestions", s.suggestions);
        out.put("webSearch", s.webSearch);
        out.put("theme", s.theme);
        out.put("format", s.format);
        out.put("landscape", s.landscape);
        out.put("letterhead", s.letterhead);
        out.put("hasLogo", s.logo != null);
        out.put("emailTo", s.emailTo);
        out.put("signature", s.signature);
        out.put("memoryOn", s.memoryOn);
        out.put("memory", s.memory);
        return out;
    }

    /** Changes only the fields that were sent. */
    public Map<String, Object> change(String owner, Map<String, Object> wanted) {
        AiSettings s = of(owner);
        s.readAccount = flag(wanted, "readAccount", s.readAccount);
        s.readWallet = flag(wanted, "readWallet", s.readWallet);
        s.readFunding = flag(wanted, "readFunding", s.readFunding);
        s.readSocial = flag(wanted, "readSocial", s.readSocial);
        s.readChats = flag(wanted, "readChats", s.readChats);
        s.suggestions = flag(wanted, "suggestions", s.suggestions);
        s.webSearch = flag(wanted, "webSearch", s.webSearch);
        s.landscape = flag(wanted, "landscape", s.landscape);
        s.memoryOn = flag(wanted, "memoryOn", s.memoryOn);
        s.callMe = text(wanted, "callMe", s.callMe, 40);
        s.instructions = text(wanted, "instructions", s.instructions, 1500);
        s.tone = one(wanted, "tone", s.tone, List.of("balanced", "friendly", "professional", "direct"));
        s.length = one(wanted, "length", s.length, List.of("short", "normal", "detailed"));
        s.language = text(wanted, "language", s.language, 40);
        s.theme = Theme.of(text(wanted, "theme", s.theme, 30)).id();
        s.format = one(wanted, "format", s.format, Documents.FORMATS);
        s.letterhead = text(wanted, "letterhead", s.letterhead, 120);
        s.emailTo = text(wanted, "emailTo", s.emailTo, 254);
        s.signature = text(wanted, "signature", s.signature, 400);
        if (wanted.get("memory") instanceof List<?> list) {
            s.memory = new ArrayList<>(list.stream().map(String::valueOf).map(m -> cut(m.strip(), 300))
                    .filter(m -> !m.isEmpty()).limit(MOST_MEMORIES).toList());
        }
        mongo.save(s);
        return view(s);
    }

    public boolean remember(AiSettings s, String fact) {
        String clean = cut(fact == null ? "" : fact.strip(), 300);
        if (!s.memoryOn || clean.isEmpty() || s.memory.contains(clean) || s.memory.size() >= MOST_MEMORIES) {
            return false;
        }
        s.memory.add(clean);
        mongo.save(s);
        return true;
    }

    /** Stores a logo as a small JPEG, which both PDF and Word can hold as it is. */
    public void logo(String owner, byte[] picture) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(picture))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("Use a PNG, JPG or GIF picture for the logo");
            }
            ImageReader reader = readers.next();
            reader.setInput(in);
            // Checked before decoding, so a small file that claims a huge size cannot fill the memory.
            if ((long) reader.getWidth(0) * reader.getHeight(0) > 25_000_000) {
                throw new IllegalArgumentException("That picture is too large for a logo");
            }
            BufferedImage source = reader.read(0);
            double scale = Math.min(1, 360.0 / Math.max(source.getWidth(), source.getHeight()));
            int w = Math.max(1, (int) (source.getWidth() * scale));
            int h = Math.max(1, (int) (source.getHeight() * scale));
            BufferedImage flat = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = flat.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, 0, 0, w, h, null);
            g.dispose();
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            ImageIO.write(flat, "jpg", jpeg);
            AiSettings s = of(owner);
            s.logo = jpeg.toByteArray();
            s.logoWidth = w;
            s.logoHeight = h;
            mongo.save(s);
        } catch (IOException e) {
            throw new IllegalArgumentException("That picture could not be read");
        }
    }

    public void removeLogo(String owner) {
        AiSettings s = of(owner);
        s.logo = null;
        mongo.save(s);
    }

    public static Logo logoOf(AiSettings s) {
        return s.logo == null ? null : new Logo(s.logo, s.logoWidth, s.logoHeight);
    }

    private static boolean flag(Map<String, Object> m, String key, boolean otherwise) {
        return m.get(key) instanceof Boolean b ? b : otherwise;
    }

    private static String text(Map<String, Object> m, String key, String otherwise, int most) {
        return m.get(key) instanceof String s ? cut(s.strip(), most) : otherwise;
    }

    private static String one(Map<String, Object> m, String key, String otherwise, List<String> allowed) {
        return m.get(key) instanceof String s && allowed.contains(s) ? s : otherwise;
    }

    private static String cut(String s, int most) {
        return s.length() > most ? s.substring(0, most) : s;
    }
}
