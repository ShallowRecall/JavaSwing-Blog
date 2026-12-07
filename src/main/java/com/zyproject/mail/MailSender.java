package com.zyproject.mail;

/** Hands a letter in plain text to whoever reads the address it is sent to. */
public interface MailSender {
    void send(String to, String subject, String text);
}
