package com.zyproject.site;

/** Who may make an account of their own: anybody, anybody who confirms an address, or nobody. */
public enum SignUpMode {
    /** Anybody who fills in the form is signed in at once. */
    OPEN,
    /** Whoever fills in the form is sent a letter, and signs in once the link in it has been opened. */
    VERIFIED,
    /** The form is not offered; accounts are made by an administrator only. */
    CLOSED;

    /** The mode of its name, in any case, or null for a name that is none of them. */
    static SignUpMode named(String name) {
        for (SignUpMode mode : values()) {
            if (mode.name().equalsIgnoreCase(name)) {
                return mode;
            }
        }
        return null;
    }
}
