package com.cloudcost.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${app.mail.mode:send}")
    private String mailMode;

    @Value("${app.mail.from-name:CloudCost Monitor}")
    private String fromName;

    @Value("${app.frontend.url:http://localhost:5500/frontend/pages}")
    private String frontendUrl;

    @Async
    public void sendAlertEmail(String to, String name, String title,
                                String message, String severity, BigDecimal cost) {
        String subject = "[CloudCost] " + title;
        String html = buildAlertHtml(name, title, message, severity, cost);
        deliver(to, subject, html);
    }

    @Async
    public void sendWelcomeEmail(String to, String name) {
        deliver(to, "Your CloudCost account is ready", buildWelcomeHtml(name));
    }

    public boolean sendTestEmail(String to, String name) {
        String html = buildAlertHtml(name, "Test alert", "If you received this, Gmail delivery is working.", "LOW", new BigDecimal("1.00"));
        return deliverSync(to, "[CloudCost] Test email", html);
    }

    private void deliver(String to, String subject, String html) {
        if (!deliverSync(to, subject, html)) {
            log.warn("Async email delivery failed for {}", to);
        }
    }

    private boolean deliverSync(String to, String subject, String html) {
        try {
            if (isSaveMode()) {
                saveSentEmail(to, subject, html);
                log.info("Saved email locally for {} (mail.mode=save)", to);
                return true;
            }
            if (mailUsername == null || mailUsername.isBlank() || isPlaceholder(mailUsername)) {
                throw new IllegalStateException("Gmail username is not configured in application-local.properties");
            }

            MimeMessage msg = mailSender.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
            h.setFrom(mailUsername, fromName);
            h.setReplyTo(mailUsername);
            h.setTo(to);
            h.setSubject(subject);
            h.setText(html, true);
            mailSender.send(msg);
            log.info("Email sent to {} — {}", to, subject);
            return true;
        } catch (Exception e) {
            log.error("Email failed for {}: {}", to, e.getMessage());
            saveFailedEmail(to, subject, html, e);
            return false;
        }
    }

    private boolean isPlaceholder(String value) {
        String v = value.toLowerCase();
        return v.contains("your.email") || v.contains("replace");
    }

    private String buildAlertHtml(String name, String title, String message,
                                   String severity, BigDecimal cost) {
        String severityColor = switch (severity) {
            case "CRITICAL" -> "#b91c1c";
            case "HIGH" -> "#c2410c";
            case "MEDIUM" -> "#b45309";
            default -> "#1d4ed8";
        };
        String costBlock = cost != null
            ? "<tr><td style=\"padding:16px 24px;background:#f8fafc;border-top:1px solid #e2e8f0;\">"
                + "<p style=\"margin:0 0 4px;font-size:11px;color:#64748b;text-transform:uppercase;letter-spacing:0.5px;\">Amount</p>"
                + "<p style=\"margin:0;font-size:22px;font-weight:600;color:#0f172a;font-family:Consolas,monospace;\">$"
                + cost.setScale(2, RoundingMode.HALF_UP) + "</p></td></tr>"
            : "";

        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"></head>"
            + "<body style=\"margin:0;padding:0;background:#f1f5f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;\">"
            + "<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#f1f5f9;padding:32px 16px;\">"
            + "<tr><td align=\"center\">"
            + "<table width=\"560\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#ffffff;border:1px solid #e2e8f0;border-radius:6px;overflow:hidden;\">"
            + "<tr><td style=\"padding:20px 24px;border-bottom:1px solid #e2e8f0;\">"
            + "<p style=\"margin:0;font-size:13px;font-weight:600;color:#0f172a;\">CloudCost Monitor</p>"
            + "<p style=\"margin:4px 0 0;font-size:12px;color:#64748b;\">Cost alert notification</p></td></tr>"
            + "<tr><td style=\"padding:20px 24px;\">"
            + "<span style=\"display:inline-block;padding:3px 8px;border-radius:4px;font-size:11px;font-weight:600;"
            + "color:" + severityColor + ";background:" + severityColor + "14;border:1px solid " + severityColor + "40;\">"
            + severity + "</span>"
            + "<h1 style=\"margin:12px 0 0;font-size:18px;font-weight:600;color:#0f172a;line-height:1.4;\">" + esc(title) + "</h1>"
            + "<p style=\"margin:16px 0 0;font-size:14px;color:#334155;line-height:1.6;\">Hi " + esc(name) + ",</p>"
            + "<p style=\"margin:8px 0 0;font-size:14px;color:#475569;line-height:1.6;\">" + esc(message) + "</p>"
            + "<p style=\"margin:20px 0 0;\"><a href=\"" + dashboardLink() + "\" "
            + "style=\"display:inline-block;padding:10px 18px;background:#0f172a;color:#ffffff;text-decoration:none;"
            + "font-size:13px;font-weight:500;border-radius:4px;\">Open dashboard</a></p>"
            + "</td></tr>" + costBlock
            + "<tr><td style=\"padding:14px 24px;background:#f8fafc;border-top:1px solid #e2e8f0;\">"
            + "<p style=\"margin:0;font-size:11px;color:#94a3b8;line-height:1.5;\">"
            + "You received this because email alerts are enabled on your CloudCost account. "
            + "Manage preferences in Profile &amp; Settings.</p></td></tr>"
            + "</table></td></tr></table></body></html>";
    }

    private String buildWelcomeHtml(String name) {
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"></head>"
            + "<body style=\"margin:0;padding:0;background:#f1f5f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;\">"
            + "<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#f1f5f9;padding:32px 16px;\">"
            + "<tr><td align=\"center\">"
            + "<table width=\"560\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#ffffff;border:1px solid #e2e8f0;border-radius:6px;overflow:hidden;\">"
            + "<tr><td style=\"padding:20px 24px;border-bottom:1px solid #e2e8f0;\">"
            + "<p style=\"margin:0;font-size:13px;font-weight:600;color:#0f172a;\">CloudCost Monitor</p></td></tr>"
            + "<tr><td style=\"padding:24px;\">"
            + "<h1 style=\"margin:0 0 12px;font-size:20px;font-weight:600;color:#0f172a;\">Welcome, " + esc(name) + "</h1>"
            + "<p style=\"margin:0;font-size:14px;color:#475569;line-height:1.6;\">"
            + "Your account is set up. You can add AWS services, track daily spend, and receive alerts when "
            + "costs move outside your normal range or budget limits.</p>"
            + "<p style=\"margin:20px 0 0;\"><a href=\"" + dashboardLink() + "\" "
            + "style=\"display:inline-block;padding:10px 18px;background:#0f172a;color:#ffffff;text-decoration:none;"
            + "font-size:13px;font-weight:500;border-radius:4px;\">Go to dashboard</a></p>"
            + "</td></tr></table></td></tr></table></body></html>";
    }

    private String dashboardLink() {
        String base = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        return base + "/dashboard.html";
    }

    private String esc(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private boolean saveFailedEmail(String to, String subject, String htmlContent, Throwable e) {
        try {
            Path dir = Paths.get("failed-emails");
            Files.createDirectories(dir);
            String safeAddr = to.replaceAll("[^a-zA-Z0-9@._-]", "_");
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
            Path file = dir.resolve(String.format("failed-email-%s-%s.html", safeAddr, timestamp));
            String body = "<!-- Failed to send to " + to + " because: " + e.getMessage() + " -->\n"
                    + "<!-- Subject: " + subject + " -->\n" + htmlContent;
            Files.writeString(file, body);
            return true;
        } catch (IOException ioe) {
            log.error("Unable to save failed email: {}", ioe.getMessage());
            return false;
        }
    }

    private boolean saveSentEmail(String to, String subject, String htmlContent) {
        try {
            Path dir = Paths.get("sent-emails");
            Files.createDirectories(dir);
            String safeAddr = to.replaceAll("[^a-zA-Z0-9@._-]", "_");
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
            Path file = dir.resolve(String.format("sent-email-%s-%s.html", safeAddr, timestamp));
            String body = "<!-- Saved email for " + to + " -->\n"
                    + "<!-- Subject: " + subject + " -->\n" + htmlContent;
            Files.writeString(file, body);
            return true;
        } catch (IOException ioe) {
            log.error("Unable to save email: {}", ioe.getMessage());
            return false;
        }
    }

    private boolean isSaveMode() {
        return mailMode != null && mailMode.equalsIgnoreCase("save");
    }
}
