package com.sudeep.expense_tracker_api.service;

import com.sudeep.expense_tracker_api.entity.Transaction;
import com.sudeep.expense_tracker_api.entity.User;
import com.sudeep.expense_tracker_api.repository.TransactionRepository;
import com.sudeep.expense_tracker_api.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class TransactionService {

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private UserRepository userRepository;

    public List<Transaction> getAllTransactions(String username) {
        User user = userRepository.findByUsername(username).orElseThrow();
        return transactionRepository.findByUser(user);
    }

    public List<Transaction> getByType(String username, String type) {
        User user = userRepository.findByUsername(username).orElseThrow();
        return transactionRepository.findByUserAndType(user, type);
    }

    public Transaction addTransaction(String username, Transaction transaction) {
        User user = userRepository.findByUsername(username).orElseThrow();
        transaction.setUser(user);
        return transactionRepository.save(transaction);
    }

    public Transaction updateTransaction(Long id, Transaction updated) {
        Transaction t = transactionRepository.findById(id).orElseThrow();
        t.setTitle(updated.getTitle());
        t.setAmount(updated.getAmount());
        t.setType(updated.getType());
        t.setDate(updated.getDate());
        t.setNote(updated.getNote());
        t.setCategory(updated.getCategory());
        return transactionRepository.save(t);
    }

    public void deleteTransaction(Long id) {
        transactionRepository.deleteById(id);
    }
}