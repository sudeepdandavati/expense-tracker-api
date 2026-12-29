package com.expensetracker.controller;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.expensetracker.dto.request.DashboardPeriod;
import com.expensetracker.dto.response.DashboardResponse;
import com.expensetracker.dto.response.DashboardSummaryResponse;
import com.expensetracker.entity.User;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.DashboardService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardService dashboardService;

    @MockitoBean
    private UserRepository userRepository;

    private static final String EMAIL = "owner@example.com";

    private static final Long USER_ID = 7L;

    private static org.springframework.test.web.servlet.request.RequestPostProcessor owner() {
        return authentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        EMAIL,
                        null,
                        AuthorityUtils.createAuthorityList("ROLE_USER")));
    }

    private User persistedUser() {
        User user = new User(
                "Dashboard Owner",
                EMAIL,
                "test-password");

        user.setId(USER_ID);

        return user;
    }

    private DashboardResponse response() {
        return new DashboardResponse(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 12, 29),
                new DashboardSummaryResponse(
                        new BigDecimal("1000.00"),
                        new BigDecimal("250.00"),
                        new BigDecimal("750.00")),
                List.of(),
                List.of(),
                List.of());
    }

    @Test
    void unauthenticatedRequest_returnsUnauthorized() throws Exception {

        mockMvc.perform(get("/api/dashboard"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(dashboardService);
    }

    @Test
    void defaultRequest_usesAuthenticatedOwnerAndDefaultPeriod() throws Exception {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(persistedUser()));

        when(dashboardService.getDashboard(USER_ID, null, null, null))
                .thenReturn(response());

        mockMvc.perform(get("/api/dashboard")
                        .with(owner())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalIncome").value(1000.00))
                .andExpect(jsonPath("$.summary.totalExpenses").value(250.00))
                .andExpect(jsonPath("$.summary.netBalance").value(750.00));

        verify(dashboardService)
                .getDashboard(USER_ID, null, null, null);
    }

    @Test
    void presetPeriod_isPassedToService() throws Exception {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(persistedUser()));

        when(dashboardService.getDashboard(
                USER_ID, DashboardPeriod.MONTH, null, null))
                .thenReturn(response());

        mockMvc.perform(get("/api/dashboard")
                        .param("period", "MONTH")
                        .with(owner()))
                .andExpect(status().isOk());

        verify(dashboardService)
                .getDashboard(USER_ID, DashboardPeriod.MONTH, null, null);
    }

    @Test
    void customDateRange_isPassedToService() throws Exception {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(persistedUser()));

        LocalDate start = LocalDate.of(2026, 3, 1);
        LocalDate end = LocalDate.of(2026, 8, 31);

        when(dashboardService.getDashboard(
                USER_ID, DashboardPeriod.CUSTOM, start, end))
                .thenReturn(response());

        mockMvc.perform(get("/api/dashboard")
                        .param("period", "CUSTOM")
                        .param("startDate", "2026-03-01")
                        .param("endDate", "2026-08-31")
                        .with(owner()))
                .andExpect(status().isOk());

        verify(dashboardService)
                .getDashboard(USER_ID, DashboardPeriod.CUSTOM, start, end);
    }

    @Test
    void invalidPeriod_returnsBadRequest() throws Exception {

        mockMvc.perform(get("/api/dashboard")
                        .param("period", "invalid")
                        .with(owner()))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(dashboardService);
    }

    @Test
    void invalidDate_returnsBadRequest() throws Exception {

        mockMvc.perform(get("/api/dashboard")
                        .param("startDate", "not-a-date")
                        .with(owner()))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(dashboardService);
    }

    @Test
    void unknownAuthenticatedUser_returnsUnauthorized() throws Exception {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/dashboard")
                        .with(owner()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(dashboardService);
    }

    @Test
    void clientCannotOverrideAuthenticatedUserId() throws Exception {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(persistedUser()));

        when(dashboardService.getDashboard(USER_ID, null, null, null))
                .thenReturn(response());

        mockMvc.perform(get("/api/dashboard")
                        .param("userId", "999")
                        .with(owner()))
                .andExpect(status().isOk());

        verify(dashboardService)
                .getDashboard(USER_ID, null, null, null);
    }
}