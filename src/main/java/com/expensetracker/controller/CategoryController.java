package com.expensetracker.controller;

import java.net.URI;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.expensetracker.dto.request.CategoryCreateRequest;
import com.expensetracker.dto.request.CategoryUpdateRequest;
import com.expensetracker.dto.response.CategoryResponse;
import com.expensetracker.entity.TransactionType;
import com.expensetracker.service.CategoryService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

	private final CategoryService categoryService;

	public CategoryController(CategoryService categoryService) {
		this.categoryService = categoryService;
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<CategoryResponse> createCategory(
			Authentication authentication,
			@Valid @RequestBody CategoryCreateRequest request) {
		CategoryResponse response = categoryService.createCategory(authentication.getName(), request);
		return ResponseEntity.created(URI.create("/api/categories/" + response.id())).body(response);
	}

	@GetMapping
	public List<CategoryResponse> getCategories(Authentication authentication, HttpServletRequest request) {
		return categoryService.getCategories(authentication.getName(), resolveType(request.getParameterValues("type")));
	}

	@GetMapping("/{id}")
	public CategoryResponse getCategory(Authentication authentication, @PathVariable String id) {
		return categoryService.getCategoryById(authentication.getName(), parseCategoryId(id));
	}

	@PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
	public CategoryResponse updateCategory(
			Authentication authentication,
			@PathVariable String id,
			@Valid @RequestBody CategoryUpdateRequest request) {
		return categoryService.updateCategory(authentication.getName(), parseCategoryId(id), request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteCategory(Authentication authentication, @PathVariable String id) {
		categoryService.deleteCategory(authentication.getName(), parseCategoryId(id));
	}

	/**
	 * Accepts only a canonical positive decimal id: no sign, no leading zero,
	 * and no value above {@link Long#MAX_VALUE}. {@code +1} and {@code 01} are
	 * rejected.
	 */
	private static long parseCategoryId(String raw) {
		if (raw == null || !raw.matches("[1-9][0-9]{0,18}")) {
			throw invalidParameter("id");
		}
		try {
			return Long.parseLong(raw);
		}
		catch (NumberFormatException exception) {
			throw invalidParameter("id");
		}
	}

	private static TransactionType resolveType(String[] values) {
		if (values == null) {
			return null;
		}
		if (values.length == 1 && ("INCOME".equals(values[0]) || "EXPENSE".equals(values[0]))) {
			return TransactionType.valueOf(values[0]);
		}
		throw invalidParameter("type");
	}

	private static MethodArgumentTypeMismatchException invalidParameter(String name) {
		return new MethodArgumentTypeMismatchException(
				null,
				"id".equals(name) ? Long.class : TransactionType.class,
				name,
				null,
				new IllegalArgumentException("invalid request parameter"));
	}

}
