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

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.service.CategoryService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CategoryControllerTest {

	private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 16, 10, 0);
	private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 16, 10, 5);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CategoryService categoryService;

	@Test
	void postDelegatesTrustedEmailAndReturnsCreatedLocation() throws Exception {
		when(categoryService.createCategory(eq("owner@example.com"), any(CategoryCreateRequest.class)))
				.thenReturn(response(15L, "Café", TransactionType.EXPENSE, "Weekly  shop"));

		mockMvc.perform(post("/api/categories")
				.with(owner())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"  Café  ","type":"EXPENSE","description":"\\u00A0Weekly  shop\\u3000","userId":9,"ownerId":4,"role":"ADMIN","id":99}
						"""))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/categories/15"))
				.andExpect(jsonPath("$.id").value(15));

		ArgumentCaptor<CategoryCreateRequest> captor = ArgumentCaptor.forClass(CategoryCreateRequest.class);
		verify(categoryService).createCategory(eq("owner@example.com"), captor.capture());
		CategoryCreateRequest request = captor.getValue();
		assertNormalized(request.name(), request.type(), request.description(), "Café", TransactionType.EXPENSE, "Weekly  shop");
	}

	@Test
	void getListMapsAbsentAndExactTypeWithoutClientOwner() throws Exception {
		when(categoryService.getCategories("owner@example.com", null)).thenReturn(List.of());
		when(categoryService.getCategories("owner@example.com", TransactionType.INCOME))
				.thenReturn(List.of(response(3L, "Pay", TransactionType.INCOME, null)));

		mockMvc.perform(get("/api/categories").param("userId", "99").header("X-Owner-Email", "other@example.com").with(owner()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));
		mockMvc.perform(get("/api/categories").param("type", "INCOME").with(owner()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(3));

		verify(categoryService).getCategories("owner@example.com", null);
		verify(categoryService).getCategories("owner@example.com", TransactionType.INCOME);
	}

	@Test
	void invalidAndRepeatedTypeFiltersDoNotCallTheService() throws Exception {
		mockMvc.perform(get("/api/categories").param("type", "income").with(owner()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Invalid request parameter"));
		mockMvc.perform(get("/api/categories").param("type", "INCOME").param("type", "EXPENSE").with(owner()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Invalid request parameter"))
				.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("INCOME"))));

		verifyNoInteractions(categoryService);
	}

	@Test
	void getPutAndDeleteDelegateTheParsedIdAndTrustedEmail() throws Exception {
		when(categoryService.getCategoryById("owner@example.com", 8L))
				.thenReturn(response(8L, "Rent", TransactionType.EXPENSE, null));
		when(categoryService.updateCategory(eq("owner@example.com"), eq(8L), any(CategoryUpdateRequest.class)))
				.thenReturn(response(8L, "Rent", TransactionType.EXPENSE, null));

		mockMvc.perform(get("/api/categories/8").with(owner())).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(8));
		mockMvc.perform(put("/api/categories/8").with(owner()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Rent\",\"type\":\"EXPENSE\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(delete("/api/categories/8").with(owner()))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		verify(categoryService).getCategoryById("owner@example.com", 8L);
		verify(categoryService).updateCategory(eq("owner@example.com"), eq(8L), any(CategoryUpdateRequest.class));
		verify(categoryService).deleteCategory("owner@example.com", 8L);
	}

	@Test
	void invalidIdsDoNotCallTheService() throws Exception {
		mockMvc.perform(get("/api/categories/0").with(owner())).andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/categories/-1").with(owner()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Rent\",\"type\":\"EXPENSE\"}")).andExpect(status().isBadRequest());
		mockMvc.perform(delete("/api/categories/01").with(owner())).andExpect(status().isBadRequest());

		verify(categoryService, never()).getCategoryById(any(), any());
		verify(categoryService, never()).updateCategory(any(), any(), any());
		verify(categoryService, never()).deleteCategory(any(), any());
	}

	@Test
	void missingPersistedPrincipalFromTheControllerReturnsFixed401() throws Exception {
		when(categoryService.getCategories("ghost@example.com", null))
				.thenThrow(new UsernameNotFoundException("User not found ghost@example.com"));

		mockMvc.perform(get("/api/categories").with(principal("ghost@example.com")))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.containsString("Bearer")))
				.andExpect(jsonPath("$.message").value("Authentication is required"))
				.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("ghost@example.com"))))
				.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("User not found"))));
	}

	private static void assertNormalized(String name, TransactionType type, String description, String expectedName,
			TransactionType expectedType, String expectedDescription) {
		org.assertj.core.api.Assertions.assertThat(name).isEqualTo(expectedName);
		org.assertj.core.api.Assertions.assertThat(type).isEqualTo(expectedType);
		org.assertj.core.api.Assertions.assertThat(description).isEqualTo(expectedDescription);
	}

	private static CategoryResponse response(Long id, String name, TransactionType type, String description) {
		return new CategoryResponse(id, name, type, description, CREATED_AT, UPDATED_AT);
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor owner() {
		return principal("owner@example.com");
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor principal(String email) {
		return authentication(UsernamePasswordAuthenticationToken.authenticated(
				email, null, AuthorityUtils.createAuthorityList("ROLE_USER")));
	}

}
