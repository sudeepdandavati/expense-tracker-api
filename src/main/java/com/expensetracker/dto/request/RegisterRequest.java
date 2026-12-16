package com.expensetracker.dto.request;

import com.expensetracker.validation.ValidPassword;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(

		@NotBlank @Size(max = 100) String name,

		@NotBlank @Email @Size(max = 255) String email,

		@NotBlank @ValidPassword String password

) {
}