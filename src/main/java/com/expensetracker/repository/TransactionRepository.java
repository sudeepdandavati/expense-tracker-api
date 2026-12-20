package com.expensetracker.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.expensetracker.entity.Transaction;
import com.expensetracker.entity.TransactionType;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

	@Query("SELECT t FROM Transaction t WHERE t.user.id = :userId")
	List<Transaction> findByUserId(@Param("userId") Long userId);

	@Query("SELECT t FROM Transaction t WHERE t.id = :id AND t.user.id = :userId")
	Optional<Transaction> findByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);

	@Query("SELECT t FROM Transaction t WHERE t.user.id = :userId AND t.type = :type")
	List<Transaction> findByUserIdAndType(@Param("userId") Long userId, @Param("type") TransactionType type);

	@Query("SELECT t FROM Transaction t WHERE t.user.id = :userId AND t.transactionDate BETWEEN :startDate AND :endDate")
	List<Transaction> findByUserIdAndTransactionDateBetween(@Param("userId") Long userId,
			@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

	@Query("""
			SELECT CASE WHEN COUNT(t) > 0 THEN true ELSE false END
			FROM Transaction t
			WHERE t.category.id = :categoryId
			""")
	boolean existsByCategoryId(@Param("categoryId") Long categoryId);

}
