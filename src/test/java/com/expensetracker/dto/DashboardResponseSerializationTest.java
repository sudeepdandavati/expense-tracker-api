package com.expensetracker.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.expensetracker.dto.response.CategoryExpenseResponse;
import com.expensetracker.dto.response.DashboardResponse;
import com.expensetracker.dto.response.DashboardSummaryResponse;
import com.expensetracker.dto.response.MonthlySummaryResponse;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class DashboardResponseSerializationTest {

    private static final JsonMapper MAPPER =
            JsonMapper.builder().findAndAddModules().build();

    @Test
    void summaryContainsExactlyApprovedProperties() {
        assertThat(DashboardSummaryResponse.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly("totalIncome", "totalExpenses", "netBalance");
    }

    @Test
    void monthlySummaryContainsExactlyApprovedProperties() {
        assertThat(MonthlySummaryResponse.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly("year", "month", "income", "expense", "netBalance");
    }

    @Test
    void categoryExpenseContainsExactlyApprovedProperties() {
        assertThat(CategoryExpenseResponse.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly("categoryId", "categoryName", "totalExpense");
    }

    @Test
    void dashboardContainsExactlyApprovedProperties() {
        assertThat(DashboardResponse.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly(
                        "startDate",
                        "endDate",
                        "summary",
                        "monthlySummaries",
                        "categoryExpenses",
                        "recentTransactions");
    }

    @Test
    void dashboardSerializesFinancialPrecisionDatesAndNestedCollections()
            throws Exception {

        DashboardResponse response = sample();

        String json = MAPPER.writeValueAsString(response);
        JsonNode node = MAPPER.readTree(json);

        assertThat(node.propertyNames()).containsExactlyInAnyOrder(
                "startDate",
                "endDate",
                "summary",
                "monthlySummaries",
                "categoryExpenses",
                "recentTransactions");

        assertThat(node.get("startDate").asString())
                .isEqualTo("2026-01-01");

        assertThat(node.get("endDate").asString())
                .isEqualTo("2026-12-31");

        JsonNode summary = node.get("summary");

        assertThat(summary.get("totalIncome").decimalValue())
                .isEqualByComparingTo("100000.50");

        assertThat(summary.get("totalExpenses").decimalValue())
                .isEqualByComparingTo("25000.25");

        assertThat(summary.get("netBalance").decimalValue())
                .isEqualByComparingTo("75000.25");

        assertThat(node.get("monthlySummaries")).hasSize(1);
        assertThat(node.get("monthlySummaries").get(0).get("year").asInt())
                .isEqualTo(2026);

        assertThat(node.get("monthlySummaries").get(0).get("month").asInt())
                .isEqualTo(1);

        assertThat(node.get("categoryExpenses")).hasSize(1);

        assertThat(node.get("categoryExpenses").get(0)
                .get("categoryName").asString()).isEqualTo("Food");

        assertThat(node.get("recentTransactions").isArray()).isTrue();
    }

    @Test
    void nullCollectionsBecomeEmptyLists() throws Exception {

        DashboardResponse response = new DashboardResponse(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 12, 31),
                new DashboardSummaryResponse(
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO),
                null,
                null,
                null);

        JsonNode node = MAPPER.readTree(MAPPER.writeValueAsString(response));

        assertThat(response.monthlySummaries()).isEmpty();
        assertThat(response.categoryExpenses()).isEmpty();
        assertThat(response.recentTransactions()).isEmpty();

        assertThat(node.get("monthlySummaries").isArray()).isTrue();
        assertThat(node.get("categoryExpenses").isArray()).isTrue();
        assertThat(node.get("recentTransactions").isArray()).isTrue();
    }

    @Test
    void dashboardCollectionsAreDefensivelyCopied() {

        List<MonthlySummaryResponse> monthly = new ArrayList<>();
        monthly.add(new MonthlySummaryResponse(
                2026, 1,
                new BigDecimal("100.00"),
                new BigDecimal("25.00"),
                new BigDecimal("75.00")));

        DashboardResponse response = new DashboardResponse(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 12, 31),
                new DashboardSummaryResponse(
                        new BigDecimal("100.00"),
                        new BigDecimal("25.00"),
                        new BigDecimal("75.00")),
                monthly,
                List.of(),
                List.of());

        monthly.clear();

        assertThat(response.monthlySummaries()).hasSize(1);
    }

    private static DashboardResponse sample() {

        return new DashboardResponse(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 12, 31),

                new DashboardSummaryResponse(
                        new BigDecimal("100000.50"),
                        new BigDecimal("25000.25"),
                        new BigDecimal("75000.25")),

                List.of(new MonthlySummaryResponse(
                        2026,
                        1,
                        new BigDecimal("100000.50"),
                        new BigDecimal("25000.25"),
                        new BigDecimal("75000.25"))),

                List.of(new CategoryExpenseResponse(
                        4L,
                        "Food",
                        new BigDecimal("25000.25"))),

                List.of());
    }
}