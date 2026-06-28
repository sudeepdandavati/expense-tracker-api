package com.sudeep.expense_tracker_api.repository;

import com.sudeep.expense_tracker_api.entity.Transaction;
import com.sudeep.expense_tracker_api.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {
    List<Transaction> findByUser(User user);
    List<Transaction> findByUserAndType(User user, String type);
}