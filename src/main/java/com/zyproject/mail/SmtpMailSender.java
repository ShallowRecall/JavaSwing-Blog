package com.zyproject.mail;

import com.zyproject.config.MailConfig;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import java.time.Instant;
import java.util.Date;
import java.util.Properties;

/** Sends a letter over SMTP, as {@link MailConfig} names the server and the way to it. */
public final class SmtpMailSender implements MailSender {
    /** A server that says nothing for this long is given up on, so that a sign-up is not held up for long. */
    private static final int TIMEOUT_MILLIS = 10_000;

    private final MailConfig config;
    private final Session session;

    public SmtpMailSender(MailConfig config) {
        this.config = config;
        Properties properties = new Properties();
        properties.put("mail.transport.protocol", "smtp");
        properties.put("mail.smtp.host", config.host());
        properties.put("mail.smtp.port", Integer.toString(config.port()));
        properties.put("mail.smtp.connectiontimeout", Integer.toString(TIMEOUT_MILLIS));
        properties.put("mail.smtp.timeout", Integer.toString(TIMEOUT_MILLIS));
        properties.put("mail.smtp.writetimeout", Integer.toString(TIMEOUT_MILLIS));
        // A server that takes anybody needs no name, and then none is offered.
        properties.put("mail.smtp.auth", config.user().isEmpty() ? "false" : "true");
        if (config.security() == MailConfig.Security.STARTTLS) {
            properties.put("mail.smtp.starttls.enable", "true");
            // Required, so that the name and the password never travel over a connection left unprotected.
            properties.put("mail.smtp.starttls.required", "true");
        }
        if (config.security() == MailConfig.Security.SSL) {
            properties.put("mail.smtp.ssl.enable", "true");
        }
        // A certificate is trusted only for the name it was made out to, so that a server answering for another
        // one is refused. It is the default of the library, and is named here because a letter carries a secret.
        properties.put("mail.smtp.ssl.checkserveridentity", "true");
        session = Session.getInstance(properties);
    }

    @Override
    public void send(String to, String subject, String text) {
        try {
            MimeMessage letter = new MimeMessage(session);
            letter.setFrom(new InternetAddress(config.from()));
            letter.setRecipient(Message.RecipientType.TO, new InternetAddress(to));
            letter.setSubject(subject, "UTF-8");
            letter.setText(text, "UTF-8");
            letter.setSentDate(Date.from(Instant.now()));
            try (Transport transport = session.getTransport()) {
                if (config.user().isEmpty()) {
                    // An empty name and password would be offered as credentials all the same, and a server that
                    // takes anybody may refuse them.
                    transport.connect();
                } else {
                    transport.connect(config.host(), config.port(), config.user(), config.password());
                }
                transport.sendMessage(letter, letter.getAllRecipients());
            }
        } catch (MessagingException failure) {
            throw new MailException("The letter to the mail server could not be handed over", failure);
        }
    }
}
