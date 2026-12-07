package com.zyproject.service;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.DataAccessException;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The address an account is made with: it has to be one, it has to be new, and it has to be confirmed. */
class AddressRulesTest {
    private static final String PASSWORD = "a-password";

    private final Accounts users = new Accounts();
    private final AuthService accounts = new AuthService(users, new PasswordHasher(4));

    @Test
    void anAccountWithAnAddressKeepsItAsTypedAndWaitsForItsConfirmation() {
        User reader = accounts.register("reader", PASSWORD.toCharArray(), "  Reader@Example.org  ");

        assertEquals("Reader@Example.org", reader.email());
        assertEquals(Set.of(Role.READER), reader.roles());
        assertTrue(reader.awaitingConfirmation());
        // The password is right, so the account is found; it still may not sign in.
        assertTrue(accounts.login("reader", PASSWORD).isEmpty());
        assertEquals(Optional.of(reader), accounts.authenticate("reader", PASSWORD));
        assertTrue(accounts.waitingForConfirmation(" reader@example.ORG ").isPresent());

        users.confirm(reader.id());

        assertFalse(accounts.login("reader", PASSWORD).orElseThrow().awaitingConfirmation());
        assertTrue(accounts.waitingForConfirmation("Reader@Example.org").isEmpty());
    }

    @Test
    void anAccountMadeWithoutAnAddressNeedsNoConfirmation() {
        User reader = accounts.register("reader", PASSWORD.toCharArray());

        assertNullAddress(reader);
        assertTrue(accounts.login("reader", PASSWORD).isPresent());
        assertTrue(accounts.waitingForConfirmation("").isEmpty());
        assertTrue(accounts.waitingForConfirmation("   ").isEmpty());
    }

    @Test
    void aDisabledAccountIsSentNoLetter() {
        accounts.register("reader", PASSWORD.toCharArray(), "reader@example.org");
        users.setEnabled("reader", false);

        assertTrue(accounts.waitingForConfirmation("reader@example.org").isEmpty());
    }

    @Test
    void signUpThatAsksForAnAddressMakesNoAccountWithoutOne() {
        for (String nothing : new String[]{null, "", "   "}) {
            BusinessRuleException problem = assertThrows(BusinessRuleException.class,
                    () -> accounts.register("reader", PASSWORD.toCharArray(), nothing), "'" + nothing + "'");

            assertTrue(problem.getMessage().contains("请填写邮箱地址"), problem.getMessage());
        }
        assertTrue(users.rows.isEmpty());
    }

    @Test
    void anAddressHasToLookLikeOne() {
        for (String notAnAddress : new String[]{"noreply", "@example.org", "reader@", "reader@example",
                "reader@@example.org", "reader name@example.org", "reader@exa\tmple.org", "博客<blog@example.org>",
                "reader@-example.org", ".reader@example.org", "reader..doe@example.org", "x".repeat(255) + "@e.org"}) {
            BusinessRuleException problem = assertThrows(BusinessRuleException.class,
                    () -> accounts.register("reader", PASSWORD.toCharArray(), notAnAddress), notAnAddress);

            assertTrue(problem.getMessage().contains("邮箱地址写得不对"), problem.getMessage());
        }
        assertTrue(users.rows.isEmpty());
    }

    @Test
    void anAddressOf254CharactersIsKeptAndALongerOneIsRefused() {
        String longest = "x".repeat(254 - "@example.org".length()) + "@example.org";

        assertEquals(longest, accounts.register("first", PASSWORD.toCharArray(), longest).email());
        assertThrows(BusinessRuleException.class,
                () -> accounts.register("second", PASSWORD.toCharArray(), "x" + longest));
        assertEquals(1, users.rows.size());
    }

    @Test
    void anAddressBelongsToOneAccountWhateverCaseItIsWrittenIn() {
        accounts.register("first", PASSWORD.toCharArray(), "reader@example.org");

        AddressTakenException taken = assertThrows(AddressTakenException.class,
                () -> accounts.register("second", PASSWORD.toCharArray(), " Reader@EXAMPLE.org "));

        assertEquals(1, users.rows.size());
        // The same answer whether it is the name or the address that is taken, as far as what made it so.
        // A taken name is still said to be a name that is taken, whichever else the form carries.
        BusinessRuleException nameTaken = assertThrows(BusinessRuleException.class,
                () -> accounts.register("first", PASSWORD.toCharArray(), "another@example.org"));
        assertTrue(nameTaken.getMessage().contains("用户名"));
        assertFalse(nameTaken instanceof AddressTakenException);
        assertThrows(AddressTakenException.class,
                () -> accounts.register("third", PASSWORD.toCharArray(), "reader@example.org"));
        assertTrue(taken.getMessage().contains("邮箱"));
        assertEquals(1, users.rows.size());
    }

    @Test
    void anAddressTakenByTheTimeTheRowIsWrittenIsSaidToBeTaken() {
        AddressTakenException taken = assertThrows(AddressTakenException.class,
                () -> accounts.register("race", PASSWORD.toCharArray(), "reader@example.org"));

        assertTrue(taken.getMessage().contains("邮箱"));
        // A name the database refuses on the way is still a name that is taken, and nothing else is mistaken for either.
        BusinessRuleException nameTaken = assertThrows(BusinessRuleException.class,
                () -> accounts.register("race-name", PASSWORD.toCharArray(), "reader@example.org"));
        assertTrue(nameTaken.getMessage().contains("用户名"));
        DataAccessException outage = assertThrows(DataAccessException.class,
                () -> accounts.register("outage", PASSWORD.toCharArray(), "reader@example.org"));
        assertTrue(outage.getMessage().contains("create user"));
        assertTrue(users.rows.isEmpty());
    }

    @Test
    void thePasswordIsHashedBeforeAnyNameOrAddressIsLookedUp() {
        // Hashing takes a tenth of a second or more at this cost, and a lookup far less. So the first lookup
        // coming at least half a hash after the sign-up began says that the hash came first, and a name or an
        // address that is taken takes as long as one that is free.
        PasswordHasher hasher = new PasswordHasher(11);
        AuthService accounts = new AuthService(users, hasher);
        accounts.register("warm-up", PASSWORD.toCharArray(), "warm-up@example.org");
        long shortestHash = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            long began = System.nanoTime();
            hasher.hash(PASSWORD.toCharArray());
            shortestHash = Math.min(shortestHash, System.nanoTime() - began);
        }

        assertLookupCameAfterTheHash(() -> accounts.register("reader", PASSWORD.toCharArray(), "reader@example.org"),
                shortestHash);
        // The name is taken.
        assertLookupCameAfterTheHash(() -> assertThrows(BusinessRuleException.class,
                () -> accounts.register("reader", PASSWORD.toCharArray(), "other@example.org")), shortestHash);
        // The address is taken.
        assertLookupCameAfterTheHash(() -> assertThrows(AddressTakenException.class,
                () -> accounts.register("another", PASSWORD.toCharArray(), "reader@example.org")), shortestHash);
        // The same where no address is asked for.
        assertLookupCameAfterTheHash(() -> accounts.register("plain", PASSWORD.toCharArray()), shortestHash);
        assertLookupCameAfterTheHash(() -> assertThrows(BusinessRuleException.class,
                () -> accounts.register("plain", PASSWORD.toCharArray())), shortestHash);
        assertEquals(Set.of("warm-up", "reader", "plain"), users.rows.keySet());
    }

    /** Runs the sign-up and says whether the first lookup of a name or an address began after the hash was made. */
    private void assertLookupCameAfterTheHash(Runnable signUp, long shortestHash) {
        users.firstLookupAt = 0;
        long began = System.nanoTime();

        signUp.run();

        long lookedUpAfter = users.firstLookupAt - began;
        assertTrue(lookedUpAfter >= shortestHash / 2, "the first lookup came " + lookedUpAfter / 1_000_000
                + " ms after the sign-up began, and hashing alone takes " + shortestHash / 1_000_000 + " ms");
    }

    private static void assertNullAddress(User reader) {
        assertFalse(reader.awaitingConfirmation());
        assertTrue(reader.email() == null && reader.emailVerifiedAt() == null);
    }

    /** Accounts in memory, which refuse a second name or address the way the table's keys do, when told to. */
    private static final class Accounts implements UserRepository {
        final Map<String, User> rows = new LinkedHashMap<>();
        /** When the first lookup began, as System.nanoTime counts; a test of the sign-up measures it. */
        long firstLookupAt;

        private void lookedUp() {
            if (firstLookupAt == 0) {
                firstLookupAt = System.nanoTime();
            }
        }

        void setEnabled(String username, boolean enabled) {
            User user = rows.get(username);
            rows.put(username, new User(user.id(), user.username(), user.passwordHash(), user.roles(), enabled,
                    user.email(), user.emailVerifiedAt()));
        }

        void confirm(long id) {
            rows.values().stream().filter(user -> user.id() == id).findFirst().ifPresent(user -> rows.put(
                    user.username(), new User(user.id(), user.username(), user.passwordHash(), user.roles(),
                            user.enabled(), user.email(), Instant.parse("2026-12-08T00:00:00Z"))));
        }

        @Override
        public Optional<User> findByUsername(String username) {
            lookedUp();
            return rows.values().stream().filter(user -> user.username().equalsIgnoreCase(username)).findFirst();
        }

        @Override
        public Optional<User> findById(long id) {
            return rows.values().stream().filter(user -> user.id() == id).findFirst();
        }

        @Override
        public Optional<User> findByEmail(String email) {
            lookedUp();
            return rows.values().stream().filter(user -> user.email() != null && user.email().equalsIgnoreCase(email))
                    .findFirst();
        }

        @Override
        public User create(String username, String passwordHash, Role role) {
            return create(username, passwordHash, role, null);
        }

        /** "race" and "race-name" pass every lookup, as a second sign-up sent at the same moment would. */
        @Override
        public User create(String username, String passwordHash, Role role, String email) {
            lookedUp();
            if (username.equals("race")) {
                throw refused("reader@example.org", "uq_users_email");
            }
            if (username.equals("race-name")) {
                throw refused("race-name", "uq_users_username");
            }
            if (username.equals("outage")) {
                throw new DataAccessException("Database operation failed: create user",
                        new SQLException("Communications link failure"));
            }
            User user = new User(rows.size() + 1L, username, passwordHash, EnumSet.of(role), true, email, null);
            rows.put(username, user);
            return user;
        }

        private static DataAccessException refused(String value, String key) {
            return new DataAccessException("Database operation failed: create user",
                    new SQLException("Duplicate entry '" + value + "' for key '" + key + "'"));
        }
    }
}
