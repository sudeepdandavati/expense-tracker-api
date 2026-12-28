package com.expensetracker.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.expensetracker.dto.TransactionFilter;
import com.expensetracker.dto.request.TransactionRequest;
import com.expensetracker.dto.response.TransactionPageResponse;
import com.expensetracker.dto.response.TransactionResponse;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.service.TransactionService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TransactionControllerTest {

	private static final LocalDate TX_DATE = LocalDate.of(2026, 12, 16);
	private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 16, 10, 0);
	private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 16, 10, 5);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private TransactionService transactionService;

	@Test
	void postDelegatesTrustedEmailAndReturnsCreatedLocation() throws Exception {
		when(transactionService.createTransaction(eq("owner@example.com"), any(TransactionRequest.class)))
				.thenReturn(response(15L, "250.50", TransactionType.EXPENSE, "Lunch", 1L, "Food"));

		mockMvc.perform(post("/api/transactions")
				.with(owner())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"amount":250.50,"type":"EXPENSE","description":"Lunch","transactionDate":"2026-12-16","categoryId":1,"userId":9,"ownerId":4,"role":"ADMIN","id":99}
						"""))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/transactions/15"))
				.andExpect(jsonPath("$.id").value(15));

		ArgumentCaptor<TransactionRequest> captor = ArgumentCaptor.forClass(TransactionRequest.class);
		verify(transactionService).createTransaction(eq("owner@example.com"), captor.capture());
		org.assertj.core.api.Assertions.assertThat(captor.getValue().amount()).isEqualByComparingTo("250.50");
		org.assertj.core.api.Assertions.assertThat(captor.getValue().categoryId()).isEqualTo(1L);
	}

	@Test
	void listAndItemOperationsDelegateTheTrustedEmail() throws Exception {
		when(transactionService.getTransactions(eq("owner@example.com"), any(TransactionFilter.class)))
				.thenReturn(new TransactionPageResponse(List.of(), 0, 20, 0, 0, true, true));
		when(transactionService.getTransaction("owner@example.com", 8L))
				.thenReturn(response(8L, "12.50", TransactionType.EXPENSE, null, 1L, "Food"));
		when(transactionService.updateTransaction(eq("owner@example.com"), eq(8L), any(TransactionRequest.class)))
				.thenReturn(response(8L, "13.00", TransactionType.EXPENSE, "Dinner", 1L, "Food"));

		mockMvc.perform(get("/api/transactions").param("userId", "99").with(owner()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content").isArray());
		mockMvc.perform(get("/api/transactions/8").with(owner())).andExpect(status().isOk());
		mockMvc.perform(put("/api/transactions/8").with(owner()).contentType(MediaType.APPLICATION_JSON)
				.content(validBody()))
				.andExpect(status().isOk());
		mockMvc.perform(delete("/api/transactions/8").with(owner()))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		verify(transactionService).getTransaction("owner@example.com", 8L);
		verify(transactionService).deleteTransaction("owner@example.com", 8L);
	}

	@Test
	void invalidIdsAndQueryParametersDoNotCallTheService() throws Exception {
		mockMvc.perform(get("/api/transactions/0").with(owner())).andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/transactions/-1").with(owner()).contentType(MediaType.APPLICATION_JSON)
				.content(validBody())).andExpect(status().isBadRequest());
		mockMvc.perform(delete("/api/transactions/01").with(owner())).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/transactions").param("page", "0").param("page", "1").with(owner()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Transaction filter is invalid"));

		verify(transactionService, never()).getTransaction(any(), any());
		verify(transactionService, never()).updateTransaction(any(), any(), any());
		verify(transactionService, never()).deleteTransaction(any(), any());
		verify(transactionService, never()).getTransactions(any(), any());
	}

	@Test
	void missingBodyAndLiteralNullDoNotCallTheService() throws Exception {
		mockMvc.perform(post("/api/transactions").with(owner()).contentType(MediaType.APPLICATION_JSON))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/transactions").with(owner()).contentType(MediaType.APPLICATION_JSON).content("null"))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(transactionService);
	}

	@Test
	void missingPersistedPrincipalFromTheControllerReturnsFixed401() throws Exception {
		when(transactionService.getTransactions(eq("ghost@example.com"), any(TransactionFilter.class)))
				.thenThrow(new UsernameNotFoundException("User not found ghost@example.com"));

		mockMvc.perform(get("/api/transactions").with(principal("ghost@example.com")))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.containsString("Bearer")))
				.andExpect(jsonPath("$.message").value("Authentication is required"))
				.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("ghost@example.com"))));
	}

	@Test
	void unexpectedServiceFailureReturnsSanitized500() throws Exception {
		when(transactionService.getTransaction("owner@example.com", 8L))
				.thenThrow(new RuntimeException("select * from transactions where password='secret'"));

		mockMvc.perform(get("/api/transactions/8").with(owner()))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.message").value("An unexpected error occurred"))
				.andExpect(jsonPath("$.fieldErrors").isArray())
				.andExpect(content().string(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("password"))))
				.andExpect(content().string(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("RuntimeException"))));
	}

	private static String validBody() {
		return """
				{"amount":12.50,"type":"EXPENSE","description":"Lunch","transactionDate":"2026-12-16","categoryId":1}
				""";
	}

	private static TransactionResponse response(Long id, String amount, TransactionType type, String description,
			Long categoryId, String categoryName) {
		return new TransactionResponse(id, new BigDecimal(amount), type, description, TX_DATE, categoryId, categoryName,
				CREATED_AT, UPDATED_AT);
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor owner() {
		return principal("owner@example.com");
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor principal(String email) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(
				email, null, AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

}
