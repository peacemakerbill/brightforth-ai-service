package com.brightforth.ai.controllers;

import com.brightforth.ai.clients.Services;
import com.brightforth.ai.documents.Theme;
import com.brightforth.ai.models.AiFile;
import com.brightforth.ai.services.Documents;
import com.brightforth.ai.services.Mail;
import com.brightforth.ai.services.Uploads;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** The person's documents: download them, restyle them and email them. */
@RestController
@RequestMapping("/api/v1/ai")
public class FileController {
    public record Restyle(@Size(max = 8) String format, @Size(max = 30) String theme) {}
    public record Email(@Size(max = 254) String to, @NotBlank @Size(max = 200) String subject,
                        @NotBlank @Size(max = 8000) String message, @Size(max = 4) List<String> fileIds) {}

    private static final Pattern ADDRESS = Pattern.compile("[^@\\s,;<>\"]{1,64}@[^@\\s,;<>\"]+\\.[^@\\s,;<>\"]{2,}");
    private static final int EMAILS_PER_HOUR = 10;

    private final Documents documents;
    private final Mail mail;
    private final Services services;
    private final Uploads uploads;
    private final Map<String, Deque<Instant>> sent = new ConcurrentHashMap<>();

    public FileController(Documents documents, Mail mail, Services services, Uploads uploads) {
        this.uploads = uploads;
        this.documents = documents;
        this.mail = mail;
        this.services = services;
    }

    @GetMapping("/themes")
    public List<Theme> themes() {
        return Theme.ALL;
    }

    @GetMapping("/files")
    public List<Map<String, Object>> files(Principal me) {
        return documents.recent(me.getName());
    }

    /** An attachment, sent as the plain request body. */
    @PostMapping("/uploads")
    public Map<String, Object> upload(Principal me, @RequestParam String name, HttpServletRequest request) throws IOException {
        // Read no more than the limit, whatever the request says about its size.
        byte[] data = request.getInputStream().readNBytes(Uploads.LARGEST + 1);
        if (data.length > Uploads.LARGEST) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That file is too large. The limit is 10 MB");
        }
        try {
            return Documents.describe(uploads.keep(me.getName(), name, data));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @GetMapping("/files/{id}")
    public ResponseEntity<byte[]> download(Principal me, @PathVariable String id) {
        AiFile file = find(me, id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, Mail.type(file.format))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.name, StandardCharsets.UTF_8).build().toString())
                .body(file.data);
    }

    @PostMapping("/files/{id}/restyle")
    public Map<String, Object> restyle(Principal me, @PathVariable String id, @Valid @RequestBody Restyle body) {
        if (find(me, id).uploaded) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only a document the assistant made can be restyled");
        }
        return Documents.describe(documents.remake(me.getName(), id, body.format(), body.theme()));
    }

    /** Sends only when the person presses Send in the app; the assistant can prepare a message but not call this. */
    @PostMapping("/emails")
    public Map<String, String> email(Principal me, @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
                                     @Valid @RequestBody Email body) {
        if (!mail.configured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email is not set up on this server");
        }
        String own = "";
        String name = "";
        try {
            if (services.read(authorization.substring(7), "me", null, null) instanceof Map<?, ?> account) {
                own = String.valueOf(account.get("email"));
                name = account.get("fullName") != null ? account.get("fullName").toString()
                        : account.get("name") != null ? account.get("name").toString() : "";
            }
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Your account could not be checked, so nothing was sent");
        }
        String to = body.to() == null || body.to().isBlank() ? own : body.to().strip();
        if (!ADDRESS.matcher(to).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter one email address");
        }
        List<AiFile> attachments = new ArrayList<>();
        if (body.fileIds() != null) {
            body.fileIds().forEach(id -> attachments.add(find(me, id)));
        }
        Deque<Instant> times = sent.computeIfAbsent(me.getName(), k -> new ArrayDeque<>());
        synchronized (times) {
            Instant cutoff = Instant.now().minusSeconds(3600);
            while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
                times.pollFirst();
            }
            if (times.size() >= EMAILS_PER_HOUR) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You can send 10 emails an hour. Try again later.");
            }
            times.addLast(Instant.now());
        }
        try {
            mail.send(to, own, name, body.subject(), body.message(), attachments);
        } catch (Exception e) {
            System.err.println("An assistant email could not be sent: " + e.getClass().getName());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The mail server did not accept the message");
        }
        return Map.of("sentTo", to);
    }

    private AiFile find(Principal me, String id) {
        try {
            return documents.find(me.getName(), id);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }
}
