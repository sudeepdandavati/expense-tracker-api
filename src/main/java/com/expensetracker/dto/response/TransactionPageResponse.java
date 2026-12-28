package com.expensetracker.dto.response;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

public record TransactionPageResponse(

		List<TransactionResponse> content,

		int page,

		int size,

		long totalElements,

		int totalPages,

		boolean first,

		boolean last

) {

	public TransactionPageResponse {
		content = content == null ? List.of() : List.copyOf(content);
	}

	public static TransactionPageResponse empty(int page, int size) {
		return from(Page.empty(PageRequest.of(page, size)));
	}

	public static TransactionPageResponse from(Page<TransactionResponse> page) {
		if (page == null) {
			throw new NullPointerException("page");
		}
		return new TransactionPageResponse(
				page.getContent(),
				page.getNumber(),
				page.getSize(),
				page.getTotalElements(),
				page.getTotalPages(),
				page.isFirst(),
				page.isLast());
	}

}
