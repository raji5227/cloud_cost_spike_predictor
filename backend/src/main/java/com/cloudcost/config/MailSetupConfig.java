package com.cloudcost.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.mail.MailProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import java.util.Properties;

@Configuration
@EnableConfigurationProperties(MailProperties.class)
@Slf4j
public class MailSetupConfig {

    @Bean
    public JavaMailSender javaMailSender(MailProperties mailProperties) {
        sanitizeCredentials(mailProperties);

        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(mailProperties.getHost());
        sender.setPort(mailProperties.getPort());
        sender.setUsername(mailProperties.getUsername());
        sender.setPassword(mailProperties.getPassword());
        sender.setProtocol(mailProperties.getProtocol());
        sender.setDefaultEncoding(mailProperties.getDefaultEncoding() != null
            ? mailProperties.getDefaultEncoding().name() : "UTF-8");

        Properties props = sender.getJavaMailProperties();
        props.putAll(mailProperties.getProperties());
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.starttls.required", "true");
        props.put("mail.smtp.ssl.trust", mailProperties.getHost());
        props.put("mail.smtp.connectiontimeout", "15000");
        props.put("mail.smtp.timeout", "15000");
        props.put("mail.smtp.writetimeout", "15000");
        return sender;
    }

    private void sanitizeCredentials(MailProperties mailProperties) {
        String user = mailProperties.getUsername();
        String pass = mailProperties.getPassword();

        if (pass != null) {
            pass = pass.replaceAll("\\s+", "");
            mailProperties.setPassword(pass);
        }

        if (isPlaceholder(user) || isPlaceholder(pass)) {
            log.error("Gmail credentials are missing or still placeholders in application-local.properties");
            log.error("Set spring.mail.username and spring.mail.password (Google App Password from https://myaccount.google.com/apppasswords)");
        }
    }

    private boolean isPlaceholder(String value) {
        if (value == null || value.isBlank()) return true;
        String v = value.toLowerCase();
        return v.contains("your.email") || v.contains("your-16-char") || v.contains("replace_with");
    }
}
