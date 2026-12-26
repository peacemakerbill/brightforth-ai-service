package com.brightforth.ai.services;

import com.brightforth.ai.models.AiFile;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/** Sends a person's message and documents through the same mail account the auth service uses. */
@Service
public class Mail {
    private final JavaMailSenderImpl sender;
    private final String from;

    public Mail(@Value("${mail.host:}") String host, @Value("${mail.port:587}") int port,
                @Value("${mail.username:}") String username, @Value("${mail.password:}") String password,
                @Value("${mail.from:}") String from) {
        String server = plain(host);
        String user = plain(username);
        String address = plain(from);
        this.from = !address.isEmpty() && !address.endsWith(".local") ? address
                : user.contains("@") ? user : "no-reply@brightforth.local";
        if (server.isEmpty()) {
            this.sender = null;
            return;
        }
        this.sender = new JavaMailSenderImpl();
        sender.setHost(server);
        sender.setPort(port);
        sender.setDefaultEncoding("UTF-8");
        if (!user.isEmpty()) {
            sender.setUsername(user);
            String secret = plain(password);
            // Google shows an app password in four groups; the spaces are not part of it.
            if (server.endsWith("gmail.com") || server.endsWith("google.com")) {
                secret = secret.replaceAll("\\s+", "");
            }
            sender.setPassword(secret);
            sender.getJavaMailProperties().setProperty("mail.smtp.auth", "true");
        }
        sender.getJavaMailProperties().setProperty("mail.smtp.starttls.enable", "true");
        sender.getJavaMailProperties().setProperty("mail.smtp.connectiontimeout", "8000");
        sender.getJavaMailProperties().setProperty("mail.smtp.timeout", "20000");
        sender.getJavaMailProperties().setProperty("mail.smtp.writetimeout", "20000");
    }

    private static String plain(String raw) {
        String value = raw == null ? "" : raw.strip();
        if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"") || value.startsWith("'") && value.endsWith("'"))) {
            value = value.substring(1, value.length() - 1).strip();
        }
        return value;
    }

    public boolean configured() {
        return sender != null;
    }

    public void send(String to, String replyTo, String senderName, String subject, String message, List<AiFile> files)
            throws Exception {
        MimeMessage mail = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(mail, true, "UTF-8");
        helper.setFrom(from.contains("<") ? new InternetAddress(from) : new InternetAddress(from, "Brightforth", "UTF-8"));
        helper.setTo(to);
        if (replyTo != null && !replyTo.isBlank()) {
            helper.setReplyTo(replyTo);
        }
        helper.setSubject(subject);
        String footer = "Sent from Brightforth" + (senderName.isBlank() ? "" : " by " + senderName) + ".";
        helper.setText(message + "\n\n" + footer, "<div style=\"font-family:Arial,sans-serif;color:#1f1f1f;max-width:600px\">"
                + "<p style=\"white-space:pre-wrap;line-height:1.5\">" + html(message) + "</p>"
                + "<p style=\"color:#8a8a8a;font-size:12px;border-top:2px solid #ff5a36;padding-top:10px\">" + html(footer) + "</p></div>");
        for (AiFile file : files) {
            helper.addAttachment(file.name, new ByteArrayResource(file.data), type(file.format));
        }
        sender.send(mail);
    }

    private static String html(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public static String type(String format) {
        return switch (format) {
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "csv" -> "text/csv";
            case "png" -> "image/png";
            case "jpg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "txt", "log", "md" -> "text/plain";
            case "json" -> "application/json";
            default -> "application/pdf";
        };
    }
}
