package com.zyproject.service;

/**
 * A sign-up with an address an account has already. The site answers it as it answers a sign-up that went well,
 * without sending a letter, so that the page never says whether an address belongs to somebody.
 */
public final class AddressTakenException extends BusinessRuleException {
    public AddressTakenException(String message) {
        super(message);
    }
}
