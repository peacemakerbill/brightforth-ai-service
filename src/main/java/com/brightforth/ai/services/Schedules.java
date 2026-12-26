package com.brightforth.ai.services;

import com.brightforth.ai.documents.DocSpec;
import com.brightforth.ai.documents.Office;
import com.brightforth.ai.documents.Pdf;
import com.brightforth.ai.documents.Theme;
import com.brightforth.ai.models.AiFile;
import com.brightforth.ai.models.AiSchedule;
import com.brightforth.ai.models.AiSettings;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/** Makes each scheduled wallet statement and emails it to its owner. */
@Service
public class Schedules {
    private static final int MOST = 5;

    private final MongoTemplate mongo;
    private final Preferences preferences;
    private final Mail mail;
    private final RestClient wallet;
    private final ZoneId zone;

    public Schedules(MongoTemplate mongo, Preferences preferences, Mail mail,
                     @Value("${WALLET_SERVICE_URL:http://localhost:9105}") String walletUrl,
                     @Value("${internal.api-key}") String internalKey,
                     @Value("${ai.report-time-zone:Africa/Nairobi}") String zone) {
        this.mongo = mongo;
        this.preferences = preferences;
        this.mail = mail;
        this.wallet = RestClient.builder().baseUrl(walletUrl.replaceAll("/+$", ""))
                .defaultHeader("X-Internal-Api-Key", internalKey).build();
        this.zone = ZoneId.of(zone);
    }

    public List<Map<String, Object>> list(String owner) {
        return mongo.find(Query.query(Criteria.where("ownerId").is(owner)), AiSchedule.class).stream().map(s -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", s.id);
            out.put("period", s.period);
            out.put("format", s.format);
            out.put("theme", s.theme);
            out.put("email", s.email);
            out.put("nextRun", s.nextRun.toString());
            out.put("lastError", s.lastError);
            return out;
        }).toList();
    }

    public void add(String owner, String email, String period, String format, String theme) {
        if (!mail.configured()) {
            throw new IllegalArgumentException("Email is not set up on this server");
        }
        if (mongo.count(Query.query(Criteria.where("ownerId").is(owner)), AiSchedule.class) >= MOST) {
            throw new IllegalArgumentException("Five scheduled reports are the most. Delete one first.");
        }
        AiSchedule s = new AiSchedule();
        s.ownerId = owner;
        s.email = email;
        s.period = "MONTHLY".equals(period) ? "MONTHLY" : "WEEKLY";
        s.format = Documents.FORMATS.contains(format) ? format : "pdf";
        s.theme = Theme.of(theme).id();
        s.nextRun = next(s.period);
        mongo.save(s);
    }

    public void delete(String owner, String id) {
        mongo.remove(Query.query(Criteria.where("_id").is(id).and("ownerId").is(owner)), AiSchedule.class);
    }

    /** Mondays for weekly reports and the first of the month for monthly ones, at eight in the morning. */
    private Instant next(String period) {
        ZonedDateTime now = ZonedDateTime.now(zone);
        LocalDate day = "MONTHLY".equals(period) ? now.toLocalDate().with(TemporalAdjusters.firstDayOfNextMonth())
                : now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        return day.atTime(8, 0).atZone(zone).toInstant();
    }

    @Scheduled(fixedDelay = 600000, initialDelay = 60000)
    public void run() {
        List<AiSchedule> due = mongo.find(Query.query(Criteria.where("nextRun").lte(Instant.now())).limit(100), AiSchedule.class);
        for (AiSchedule s : due) {
            // Claimed first, so two copies of the service do not both send it.
            long claimed = mongo.updateFirst(Query.query(Criteria.where("_id").is(s.id).and("nextRun").is(s.nextRun)),
                    new Update().set("nextRun", next(s.period)), AiSchedule.class).getModifiedCount();
            if (claimed == 0) {
                continue;
            }
            try {
                send(s);
                mongo.updateFirst(Query.query(Criteria.where("_id").is(s.id)),
                        new Update().set("lastSent", Instant.now()).unset("lastError"), AiSchedule.class);
            } catch (Exception e) {
                System.err.println("A scheduled report could not be sent: " + e.getClass().getName());
                mongo.updateFirst(Query.query(Criteria.where("_id").is(s.id)), new Update()
                        .set("lastError", "The last report could not be sent. It will be tried again in an hour.")
                        .set("nextRun", Instant.now().plus(Duration.ofHours(1))), AiSchedule.class);
            }
        }
    }

    private void send(AiSchedule s) throws Exception {
        LocalDate today = LocalDate.now(zone);
        LocalDate from = "MONTHLY".equals(s.period) ? today.minusMonths(1).withDayOfMonth(1) : today.minusDays(7);
        LocalDate to = "MONTHLY".equals(s.period) ? today.withDayOfMonth(1).minusDays(1) : today.minusDays(1);
        Map<?, ?> statement = wallet.get().uri("/internal/reports/statement?userId={u}&from={f}&to={t}", s.ownerId, from, to)
                .retrieve().body(Map.class);
        List<List<String>> rows = new ArrayList<>();
        if (statement != null && statement.get("entries") instanceof List<?> entries) {
            for (Object o : entries) {
                if (o instanceof Map<?, ?> e) {
                    String at = String.valueOf(e.get("createdAt")).replace('T', ' ');
                    rows.add(List.of(at.substring(0, Math.min(16, at.length())), text(e.get("description")),
                            text(e.get("direction")), text(e.get("status")), text(e.get("amount"))));
                }
            }
        }
        String period = from + " to " + to;
        String summary = statement == null ? "" : "Opening balance: USD " + text(statement.get("openingBalance")) + "\nMoney in: USD "
                + text(statement.get("totalCredits")) + "\nMoney out: USD " + text(statement.get("totalDebits"))
                + "\nClosing balance: USD " + text(statement.get("closingBalance"));
        AiSettings settings = preferences.of(s.ownerId);
        String subtitle = settings.letterhead.isEmpty() ? period : settings.letterhead + " | " + period;
        DocSpec doc = new DocSpec("Wallet statement", subtitle, settings.landscape, List.of(
                new DocSpec.Section("Summary", List.of(summary.split("\n")), List.of(), List.of(), ""),
                new DocSpec.Section("Activity", rows.isEmpty() ? List.of("No activity in this period.") : List.of(),
                        rows.isEmpty() ? List.of() : List.of("Date", "Details", "In or out", "Status", "Amount"), rows, "")));
        Theme theme = Theme.of(s.theme);
        AiFile file = new AiFile();
        file.format = s.format;
        file.name = "Wallet statement " + period + "." + s.format;
        file.data = switch (s.format) {
            case "docx" -> Office.docx(doc, theme, Preferences.logoOf(settings));
            case "xlsx" -> Office.xlsx(doc, theme);
            case "csv" -> Office.csv(doc);
            default -> Pdf.of(doc, theme, Preferences.logoOf(settings));
        };
        mail.send(s.email, s.email, "", "Your Brightforth statement, " + period,
                "Your " + s.period.toLowerCase() + " wallet statement is attached.\n\nTo stop these, open the assistant settings in Brightforth.",
                List.of(file));
    }

    private static String text(Object o) {
        return o == null ? "" : o.toString();
    }
}
