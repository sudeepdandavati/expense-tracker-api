
package com.expensetracker.util;

import java.io.IOException;

import org.springframework.stereotype.Component;

import com.expensetracker.dto.response.ErrorResponse;

import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;

@Component
public class SecurityErrorWriter {

    private final ObjectMapper objectMapper;

    public SecurityErrorWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletResponse response,
                      ErrorResponse errorResponse) throws IOException {
        objectMapper.writeValue(response.getOutputStream(), errorResponse);
    }
}
