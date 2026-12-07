package com.zyproject.mail;

/** A letter that could not be handed to the mail server. What was in it is not repeated here. */
public class MailException extends RuntimeException {
    public MailException(String message, Throwable cause) {
        super(message, cause);
    }
}
