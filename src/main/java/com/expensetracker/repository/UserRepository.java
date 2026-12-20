package com.expensetracker.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.expensetracker.entity.User;

import jakarta.persistence.LockModeType;

public interface UserRepository extends JpaRepository<User, Long> {

	Optional<User> findByEmail(String email);

	boolean existsByEmail(String email);

	/**
	 * Locks the matching user in the caller's transaction. The email is expected
	 * to already be normalized. This is the first lock for a category write,
	 * before the owned category, under READ_COMMITTED. The lock does not refresh
	 * a snapshot taken by an earlier read.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT u FROM User u WHERE u.email = :email")
	Optional<User> findByEmailForUpdate(@Param("email") String email);

}
