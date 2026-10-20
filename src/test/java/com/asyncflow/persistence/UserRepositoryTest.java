package com.asyncflow.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

class UserRepositoryTest extends RepositoryTestBase {

    @Autowired
    private UserRepository userRepository;

    @Test
    void savesAndFindsUserByEmail() {
        persistUser("alice");

        assertThat(userRepository.findByEmail("alice@example.com")).isPresent();
        assertThat(userRepository.existsByUsername("alice")).isTrue();
    }

    @Test
    void emailUniquenessIsCaseInsensitive() {
        persistUser("alice");

        assertThatThrownBy(() -> userRepository.saveAndFlush(
                new User("ALICE@example.com", "alice2", "$2a$10$hash", Role.USER)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void usernameMustBeUnique() {
        persistUser("alice");

        assertThatThrownBy(() -> userRepository.saveAndFlush(
                new User("other@example.com", "alice", "$2a$10$hash", Role.USER)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void timestampsAreSetOnCreate() {
        User alice = persistUser("alice");

        assertThat(alice.getCreatedAt()).isNotNull();
        assertThat(alice.getUpdatedAt()).isNotNull();
    }
}
