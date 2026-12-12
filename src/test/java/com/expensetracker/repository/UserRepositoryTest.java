package com.expensetracker.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import com.expensetracker.entity.Role;
import com.expensetracker.entity.User;

@DataJpaTest
@ActiveProfiles("test")
class UserRepositoryTest {

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void tc06_saveValidUser_userSavedWithGeneratedId() {
		User user = new User("Alice", "alice@example.com", "secret");

		User saved = userRepository.save(user);
		entityManager.flush();

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getRole()).isEqualTo(Role.USER);
		assertThat(saved.getCreatedAt()).isNotNull();
		assertThat(saved.getUpdatedAt()).isNotNull();
	}

	@Test
	void tc07_saveDuplicateUserEmail_duplicateEmailRejected() {
		userRepository.save(new User("Alice", "dup@example.com", "secret"));
		entityManager.flush();

		assertThatThrownBy(() -> {
			userRepository.save(new User("Bob", "dup@example.com", "other"));
			entityManager.flush();
		}).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void tc08_findUserByEmail_correctUserReturned() {
		User saved = userRepository.save(new User("Carol", "carol@example.com", "secret"));
		entityManager.flush();
		entityManager.clear();

		assertThat(userRepository.findByEmail("carol@example.com"))
				.get()
				.extracting(User::getId, User::getName)
				.containsExactly(saved.getId(), "Carol");
		assertThat(userRepository.existsByEmail("carol@example.com")).isTrue();
		assertThat(userRepository.existsByEmail("missing@example.com")).isFalse();
	}

}