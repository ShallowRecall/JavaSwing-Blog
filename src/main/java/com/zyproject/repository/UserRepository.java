package com.zyproject.repository;

import com.zyproject.domain.User;
import com.zyproject.domain.Role;

import java.util.Optional;

public interface UserRepository {
    Optional<User> findByUsername(String username);

    Optional<User> findById(long id);

    User create(String username, String passwordHash, Role role);
}
