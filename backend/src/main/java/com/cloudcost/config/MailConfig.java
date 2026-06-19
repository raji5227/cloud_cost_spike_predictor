package com.cloudcost.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.mail.MailProperties;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class MailConfig {

    private final MailProperties mailProperties;

    @Value("${app.mail.mode:send}")
    private String mailMode;

    public MailConfig(MailProperties mailProperties) {
        this.mailProperties = mailProperties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void validateMailSetup() {
        if (isSaveMode()) {
            log.warn("Mail is in SAVE mode — emails are written to sent-emails/ instead of Gmail.");
            log.warn("To enable Gmail delivery: copy application-local.properties.example to application-local.properties");
            return;
        }

        String user = mailProperties.getUsername();
        String pass = mailProperties.getPassword();
        if (user == null || user.isBlank() || pass == null || pass.isBlank()) {
            log.error("Gmail SMTP is not configured. Alert emails will fail until credentials are set.");
            log.error("Copy backend/application-local.properties.example to application-local.properties and add your Gmail App Password.");
        } else {
            log.info("Gmail SMTP configured for sender: {}", user);
        }
    }

    private boolean isSaveMode() {
        return mailMode != null && mailMode.equalsIgnoreCase("save");
    }
}
