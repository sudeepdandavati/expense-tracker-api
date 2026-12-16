package com.expensetracker.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import com.expensetracker.config.JwtProperties;
import com.expensetracker.dto.request.LoginRequest;
import com.expensetracker.dto.request.RegisterRequest;
import com.expensetracker.dto.response.AuthResponse;
import com.expensetracker.dto.response.UserResponse;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.User;
import com.expensetracker.exception.DuplicateEmailConstraintDetector;
import com.expensetracker.exception.DuplicateEmailException;
import com.expensetracker.mapper.UserMapper;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.security.JwtService;
import com.expensetracker.util.EmailNormalizer;

import jakarta.validation.Valid;

@Service
@Validated
public class AuthService {

	private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final AuthenticationManager authenticationManager;
	private final JwtService jwtService;
	private final JwtProperties jwtProperties;

	public AuthService(
			UserRepository userRepository,
			PasswordEncoder passwordEncoder,
			AuthenticationManager authenticationManager,
			JwtService jwtService,
			JwtProperties jwtProperties) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.authenticationManager = authenticationManager;
		this.jwtService = jwtService;
		this.jwtProperties = jwtProperties;
	}

	@Transactional
	public UserResponse register(@Valid RegisterRequest request) {
		String normalizedEmail = EmailNormalizer.normalize(request.email());

		if (userRepository.existsByEmail(normalizedEmail)) {
			throw new DuplicateEmailException("Email is already registered");
		}

		User user = new User(
				request.name(),
				normalizedEmail,
				passwordEncoder.encode(request.password()));
		user.setRole(Role.USER);

		try {
			User savedUser = userRepository.saveAndFlush(user);
			return UserMapper.toResponse(savedUser);
		}
		catch (DataIntegrityViolationException exception) {
			if (DuplicateEmailConstraintDetector.isDuplicateEmailViolation(exception)) {
				throw new DuplicateEmailException("Email is already registered");
			}
			throw exception;
		}
	}

	public AuthResponse login(@Valid LoginRequest request) {
		String normalizedEmail = EmailNormalizer.normalize(request.email());
		try {
			Authentication authentication = authenticationManager.authenticate(
					new UsernamePasswordAuthenticationToken(normalizedEmail, request.password()));
			String principalEmail = authentication.getName();
			String token = jwtService.generateToken(principalEmail);
			return AuthResponse.bearer(token, jwtProperties.getExpirationSeconds());
		}
		catch (AuthenticationException exception) {
			throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
		}
	}

	@Transactional(readOnly = true)
	public UserResponse getAuthenticatedUser(String principalEmail) {
		String normalizedEmail = EmailNormalizer.normalize(principalEmail);
		User user = userRepository.findByEmail(normalizedEmail)
				.orElseThrow(() -> new UsernameNotFoundException("User not found"));
		return UserMapper.toResponse(user);
	}

}