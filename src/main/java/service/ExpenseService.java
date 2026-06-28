package com.sudeep.expense_tracker_api.service;

import com.sudeep.expense_tracker_api.entity.Expense;
import com.sudeep.expense_tracker_api.repository.ExpenseRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ExpenseService {

    @Autowired
    private ExpenseRepository expenseRepository;

    // Get all expenses
    public List<Expense> getAllExpenses() {
        return expenseRepository.findAll();
    }

    // Add new expense
    public Expense addExpense(Expense expense) {
        return expenseRepository.save(expense);
    }

    // Delete expense by id
    public void deleteExpense(Long id) {
        expenseRepository.deleteById(id);
    }

    // Update existing expense
    public Expense updateExpense(Long id, Expense updatedExpense) {
        Expense expense = expenseRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Expense not found with id: " + id));

        expense.setTitle(updatedExpense.getTitle());
        expense.setAmount(updatedExpense.getAmount());
        expense.setCategory(updatedExpense.getCategory());
        expense.setType(updatedExpense.getType());       // ← added
        expense.setDate(updatedExpense.getDate());
        expense.setNote(updatedExpense.getNote());       // ← added

        return expenseRepository.save(expense);
    }
}