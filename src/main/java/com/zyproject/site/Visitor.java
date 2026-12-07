package com.zyproject.site;

import com.zyproject.domain.User;

/**
 * Who asks for a page or sends a form. A visitor without an account has no session, and carries instead the
 * secret that the forms for signing in and signing up are given.
 */
record Visitor(String token, User user, String csrf) {
    static final Visitor NONE = new Visitor(null, null, null);

    boolean signedIn() {
        return user != null;
    }

    /** Whether the form was opened in this browser, which is told by its repeating the secret it was given. */
    boolean trusts(Form form) {
        return form.carries(csrf);
    }
}
