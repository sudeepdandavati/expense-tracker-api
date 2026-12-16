package com.expensetracker.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import com.expensetracker.entity.Role;
import com.expensetracker.entity.User;
import com.expensetracker.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class CustomUserDetailsServiceTest {

	@Mock
	private UserRepository userRepository;

	private CustomUserDetailsService userDetailsService;

	@BeforeEach
	void setUp() {
		userDetailsService = new CustomUserDetailsService(userRepository);
	}

	@Test
	void loadUserByUsername_returnsUserWithNormalizedEmailAndUserAuthority() {
		User user = new User("Alice", "alice@example.com", "$2a$10$hash");
		when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));

		UserDetails details = userDetailsService.loadUserByUsername("  Alice@Example.COM ");

		assertThat(details.getUsername()).isEqualTo("alice@example.com");
		assertThat(details.getPassword()).isEqualTo("$2a$10$hash");
		assertThat(details.getAuthorities()).extracting("authority").containsExactly("ROLE_USER");
	}

	@Test
	void loadUserByUsername_mapsAdminAuthority() {
		User admin = new User("Admin", "admin@example.com", "$2a$10$hash", Role.ADMIN);
		when(userRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(admin));

		UserDetails details = userDetailsService.loadUserByUsername("admin@example.com");

		assertThat(details.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");
	}

	@Test
	void loadUserByUsername_throwsForUnknownUser() {
		when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> userDetailsService.loadUserByUsername("missing@example.com"))
				.isInstanceOf(UsernameNotFoundException.class);
	}

}