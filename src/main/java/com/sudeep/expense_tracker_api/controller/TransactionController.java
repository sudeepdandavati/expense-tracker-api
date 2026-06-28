package com.sudeep.expense_tracker_api.controller;

import com.sudeep.expense_tracker_api.entity.Transaction;
import com.sudeep.expense_tracker_api.service.TransactionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/transactions")
public class TransactionController {

    @Autowired
    private TransactionService transactionService;

    @GetMapping
    public List<Transaction> getAll(Principal principal) {
        return transactionService.getAllTransactions(principal.getName());
    }

    @GetMapping("/type/{type}")
    public List<Transaction> getByType(Principal principal,
                                       @PathVariable String type) {
        return transactionService.getByType(principal.getName(), type);
    }

    @PostMapping
    public Transaction add(Principal principal,
                           @RequestBody Transaction transaction) {
        return transactionService.addTransaction(principal.getName(), transaction);
    }

    @PutMapping("/{id}")
    public Transaction update(@PathVariable Long id,
                              @RequestBody Transaction transaction) {
        return transactionService.updateTransaction(id, transaction);
    }

    @DeleteMapping("/{id}")
    public String delete(@PathVariable Long id) {
        transactionService.deleteTransaction(id);
        return "Transaction deleted!";
    }
}