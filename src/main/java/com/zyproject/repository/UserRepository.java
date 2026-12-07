package com.zyproject.repository;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;

import java.util.Optional;

public interface UserRepository {
    Optional<User> findByUsername(String username);

    Optional<User> findById(long id);

    User create(String username, String passwordHash, Role role);

    /**
     * The account that was given the address, which one account at most has. A store that keeps no addresses
     * has none to find, and says that it keeps none.
     */
    default Optional<User> findByEmail(String email) {
        throw new UnsupportedOperationException("This store keeps no addresses");
    }

    /** Makes the account with the address, whose link has yet to be opened; a null address needs none. */
    default User create(String username, String passwordHash, Role role, String email) {
        if (email == null) {
            return create(username, passwordHash, role);
        }
        throw new UnsupportedOperationException("This store keeps no addresses");
    }
}
