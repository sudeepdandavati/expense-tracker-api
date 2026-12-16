package com.expensetracker.dto.response;

import java.time.LocalDateTime;

import com.expensetracker.entity.Role;

public record UserResponse(

		Long id,

		String name,

		String email,

		Role role,

		LocalDateTime createdAt,

		LocalDateTime updatedAt

) {
}