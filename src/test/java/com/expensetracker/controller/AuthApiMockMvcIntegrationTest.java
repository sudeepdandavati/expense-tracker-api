package com.expensetracker.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.expensetracker.config.JwtProperties;
import com.expensetracker.entity.Role;
import com.expensetracker.entity.User;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.security.JwtAuthenticationFilter;
import com.expensetracker.security.JwtService;
import com.expensetracker.support.JwtTestSupport;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthApiMockMvcIntegrationTest {

	private static final String PASSWORD = "Password1!";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private JwtProperties jwtProperties;

	@Autowired
	private ApplicationContext applicationContext;

	@BeforeEach
	void cleanUsers() {
		userRepository.deleteAll();
	}

	@Test
	void register_returnsCreatedWithoutPasswordFields() throws Exception {
		mockMvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "name": "Alice",
						  "email": "alice@example.com",
						  "password": "Password1!"
						}
						"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.email").value("alice@example.com"))
				.andExpect(jsonPath("$.role").value("USER"))
				.andExpect(jsonPath("$.password").doesNotExist())
				.andExpect(jsonPath("$.id").isNumber());
	}

	@Test
	void register_rejectsDuplicateEmailWith409() throws Exception {
		registerUser("dup@example.com", "Dup User", PASSWORD);

		mockMvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "name": "Other",
						  "email": "dup@example.com",
						  "password": "Password1!"
						}
						"""))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409));
	}

	@Test
	void register_rejectsCaseInsensitiveDuplicateEmailWith409() throws Exception {
		registerUser("dup@example.com", "Dup User", PASSWORD);

		mockMvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "name": "Other",
						  "email": "DUP@example.com",
						  "password": "Password1!"
						}
						"""))
				.andExpect(status().isConflict());
	}

	@Test
	void register_rejectsInvalidEmailValidation() throws Exception {
		mockMvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "name": "Alice",
						  "email": "invalid-email",
						  "password": "Password1!"
						}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[?(@.field=='email')]").exists());
	}

	@Test
	void register_rejectsMissingRequiredFields() throws Exception {
		mockMvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors").isArray());
	}

	@Test
	void register_rejectsShortAndOversizedPassword() throws Exception {
		mockMvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "name": "Alice",
						  "email": "short-pass@example.com",
						  "password": "short1"
						}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[?(@.field=='password')]").exists());

		String oversized = "a".repeat(73);
		mockMvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"name", "Alice",
						"email", "oversized-pass@example.com",
						"password", oversized))))
				.andExpect(status().isBadRequest());
	}

	@Test
	void register_alwaysAssignsUserRole() throws Exception {
		registerUser("role@example.com", "Role User", PASSWORD);

		mockMvc.perform(get("/api/auth/me")
				.header("Authorization", bearerToken("role@example.com", PASSWORD)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("USER"));
	}

	@Test
	void login_returnsJwtForValidCredentials() throws Exception {
		registerUser("login@example.com", "Login User", PASSWORD);

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "email": "login@example.com",
						  "password": "Password1!"
						}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty())
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.expiresIn").value(jwtProperties.getExpirationSeconds()));
	}

	@Test
	void login_rejectsInvalidCredentialsWithSameGenericMessage() throws Exception {
		registerUser("creds@example.com", "Creds", PASSWORD);

		MvcResult wrongPassword = mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "email": "creds@example.com",
						  "password": "WrongPass1!"
						}
						"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value("Invalid email or password"))
				.andReturn();

		MvcResult unknownEmail = mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "email": "ghost@example.com",
						  "password": "Password1!"
						}
						"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value("Invalid email or password"))
				.andReturn();

		assertThat(wrongPassword.getResponse().getContentAsString()).doesNotContain(PASSWORD);
		assertThat(unknownEmail.getResponse().getContentAsString()).doesNotContain("accessToken");
	}

	@Test
	void login_supportsCaseInsensitiveEmail() throws Exception {
		registerUser("case@example.com", "Case", PASSWORD);

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "email": "CASE@example.com",
						  "password": "Password1!"
						}
						"""))
				.andExpect(status().isOk());
	}

	@Test
	void login_rejectsMissingAndOversizedCredentials() throws Exception {
		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "email": "",
						  "password": ""
						}
						"""))
				.andExpect(status().isBadRequest());

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"email", "user@example.com",
						"password", "a".repeat(73)))))
				.andExpect(status().isBadRequest());
	}

	@Test
	void me_returnsAuthenticatedProfileWithoutPassword() throws Exception {
		registerUser("me@example.com", "Me User", PASSWORD);

		mockMvc.perform(get("/api/auth/me")
				.header("Authorization", bearerToken("me@example.com", PASSWORD)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value("me@example.com"))
				.andExpect(jsonPath("$.name").value("Me User"))
				.andExpect(jsonPath("$.password").doesNotExist());
	}

	@Test
	void me_rejectsMissingExpiredMalformedTamperedAndWrongKeyTokens() throws Exception {
		registerUser("secure@example.com", "Secure", PASSWORD);
		String validToken = loginToken("secure@example.com", PASSWORD);

		mockMvc.perform(get("/api/auth/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("WWW-Authenticate", containsString("Bearer")));

		Clock pastClock = Clock.offset(Clock.systemUTC(), Duration.ofHours(-2));
		JwtService expiredJwtService = new JwtService(jwtProperties, pastClock);
		String expiredToken = expiredJwtService.generateToken("secure@example.com");

		mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + expiredToken))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer not-a-jwt"))
				.andExpect(status().isUnauthorized());

		String tampered = validToken.substring(0, validToken.length() - 3) + "xyz";
		mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tampered))
				.andExpect(status().isUnauthorized());

		JwtProperties otherKey = JwtTestSupport.initializedProperties(JwtTestSupport.base64Secret(33), 3_600_000L);
		JwtService otherJwtService = new JwtService(otherKey, Clock.systemUTC());
		String wrongKeyToken = otherJwtService.generateToken("secure@example.com");
		mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + wrongKeyToken))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void me_rejectsTokenForUnknownOrDeletedUser() throws Exception {
		registerUser("deleted@example.com", "Deleted", PASSWORD);
		String token = loginToken("deleted@example.com", PASSWORD);
		userRepository.deleteAll();

		mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void me_ignoresRequestParametersForIdentitySelection() throws Exception {
		registerUser("identity@example.com", "Identity", PASSWORD);
		registerUser("other@example.com", "Other", PASSWORD);

		mockMvc.perform(get("/api/auth/me").param("email", "other@example.com")
				.header("Authorization", bearerToken("identity@example.com", PASSWORD)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value("identity@example.com"));
	}

	@Test
	void adminAuthorization_enforcesRoleBasedAccessOnTestProbe() throws Exception {
		userRepository.save(new User("Admin", "admin-probe@example.com", passwordEncoder.encode(PASSWORD), Role.ADMIN));
		registerUser("user-probe@example.com", "User", PASSWORD);

		mockMvc.perform(get("/api/admin/probe")
				.header("Authorization", bearerToken("user-probe@example.com", PASSWORD)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));

		mockMvc.perform(get("/api/admin/probe")
				.header("Authorization", bearerToken("admin-probe@example.com", PASSWORD)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("admin"));

		mockMvc.perform(get("/api/admin/probe"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void publicAuthEndpointsWorkWithoutTokenAndMalformedJsonReturns400() throws Exception {
		mockMvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{invalid-json"))
				.andExpect(status().isBadRequest());

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "email": "no-user@example.com",
						  "password": "Password1!"
						}
						"""))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void authenticationDoesNotPersistAcrossRequests() throws Exception {
		registerUser("session@example.com", "Session", PASSWORD);
		mockMvc.perform(get("/api/auth/me")
				.header("Authorization", bearerToken("session@example.com", PASSWORD)))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/auth/me"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void unsupportedMediaTypeReturns415WithoutCredentialDetails() throws Exception {
		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.TEXT_PLAIN)
				.content("email=user@example.com&password=Password1!"))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.status").value(415))
				.andExpect(jsonPath("$.message").value("Unsupported media type"))
				.andExpect(jsonPath("$.password").doesNotExist());
	}

	@Test
	void jwtAuthenticationFilterIsRegisteredOnce() {
		assertThat(applicationContext.getBeansOfType(JwtAuthenticationFilter.class)).hasSize(1);
	}

	private void registerUser(String email, String name, String password) throws Exception {
		mockMvc.perform(post("/api/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"name", name,
						"email", email,
						"password", password))))
				.andExpect(status().isCreated());
	}

	private String bearerToken(String email, String password) throws Exception {
		return "Bearer " + loginToken(email, password);
	}

	private String loginToken(String email, String password) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"email", email,
						"password", password))))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
		return body.get("accessToken").asString();
	}

}