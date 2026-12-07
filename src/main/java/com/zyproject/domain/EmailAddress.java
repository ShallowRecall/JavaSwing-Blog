package com.zyproject.domain;

import java.util.regex.Pattern;

/**
 * Whether a value is an e-mail address in its simplest shape: a name, an @, and a domain of letters, digits and
 * hyphens with a dot in it. The letters that can make a second address out of one line, or a note inside one,
 * are left out, so that a value which passes is safe on either end of a letter: kept as the address of an
 * account, and written into a header.
 */
public final class EmailAddress {
    /** The longest address the table keeps, which is also what a mail server has to take. */
    public static final int LIMIT = 254;
    private static final String NAME_LETTER = "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]";
    private static final String DOMAIN_LABEL = "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?";
    private static final Pattern SHAPE = Pattern.compile(
            NAME_LETTER + "+(?:\\." + NAME_LETTER + "+)*@" + DOMAIN_LABEL + "(?:\\." + DOMAIN_LABEL + ")+");

    private EmailAddress() {
    }

    public static boolean isAddress(String value) {
        return value != null && value.length() <= LIMIT && SHAPE.matcher(value).matches();
    }
}
