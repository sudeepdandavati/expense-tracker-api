package com.expensetracker.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.exception.DuplicateEmailException;
import com.expensetracker.repository.UserRepository;

@SpringBootTest
@ActiveProfiles("test")
class AuthServiceConcurrentRegistrationTest {

	private static final String PASSWORD = "Password1!";

	@Autowired
	private AuthService authService;

	@Autowired
	private UserRepository userRepository;

	@Test
	void concurrentRegistrationOfSameEmail_persistsExactlyOneUser() throws Exception {
		String email = "race-" + UUID.randomUUID() + "@example.com";
		CyclicBarrier start = new CyclicBarrier(2);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		AtomicInteger successes = new AtomicInteger();
		AtomicInteger duplicates = new AtomicInteger();

		try {
			Future<?> first = submitRegistration(executor, start, email, successes, duplicates);
			Future<?> second = submitRegistration(executor, start, email, successes, duplicates);
			first.get(10, TimeUnit.SECONDS);
			second.get(10, TimeUnit.SECONDS);

			assertThat(successes.get()).isEqualTo(1);
			assertThat(duplicates.get()).isEqualTo(1);
			assertThat(userRepository.findByEmail(email)).isPresent();
			assertThat(userRepository.findAll().stream().filter(user -> email.equals(user.getEmail()))).hasSize(1);
		}
		finally {
			userRepository.findByEmail(email).ifPresent(userRepository::delete);
			executor.shutdownNow();
		}
	}

	private Future<?> submitRegistration(
			ExecutorService executor,
			CyclicBarrier start,
			String email,
			AtomicInteger successes,
			AtomicInteger duplicates) {
		return executor.submit(() -> {
			start.await(5, TimeUnit.SECONDS);
			try {
				authService.register(new RegisterRequest("Race User", email, PASSWORD));
				successes.incrementAndGet();
			}
			catch (DuplicateEmailException exception) {
				duplicates.incrementAndGet();
			}
			return null;
		});
	}

}