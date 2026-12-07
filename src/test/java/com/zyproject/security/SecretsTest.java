package com.zyproject.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The secrets that travel in a cookie, a form or a link, and what is kept of them. */
class SecretsTest {
    @Test
    void onlyASecretMadeHereHasTheShapeOfOne() {
        assertTrue(Secrets.looksRight(Secrets.fresh()));

        for (String other : new String[]{null, "", " ", "not-a-token", "a".repeat(42), "a".repeat(44),
                "a".repeat(21) + "+" + "a".repeat(21), "a".repeat(21) + "/" + "a".repeat(21),
                "a".repeat(21) + "=" + "a".repeat(21), "a".repeat(21) + "." + "a".repeat(21),
                Secrets.fresh() + "\n"}) {
            assertFalse(Secrets.looksRight(other), "\"" + other + "\" is taken for a secret");
        }
    }

    @Test
    void aDigestIsAsLongForEverySecretAndSaysNothingOfIt() {
        String secret = Secrets.fresh();
        String digest = Secrets.hash(secret);

        assertEquals(64, digest.length());
        assertEquals(digest, Secrets.hash(secret));
        assertNotEquals(digest, Secrets.hash(Secrets.fresh()));
        assertFalse(digest.contains(secret.substring(0, 8)));
    }
}
