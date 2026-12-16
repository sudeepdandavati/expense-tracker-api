package com.expensetracker.dto.request;

import com.expensetracker.validation.ValidLoginPassword;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(

		@NotBlank @Email @Size(max = 255) String email,

		@NotBlank @ValidLoginPassword String password

) {
}