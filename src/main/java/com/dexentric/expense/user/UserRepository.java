package com.dexentric.expense.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** Database access for users. Spring generates the implementation at startup. */
public interface UserRepository extends JpaRepository<User, UUID> {

    // Spring builds the query from the method name: select ... where email = ?
    Optional<User> findByEmail(String email);
}
