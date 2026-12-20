package com.expensetracker.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.expensetracker.entity.Category;
import com.expensetracker.entity.TransactionType;

import jakarta.persistence.LockModeType;

public interface CategoryRepository extends JpaRepository<Category, Long> {

	@Query("SELECT c FROM Category c WHERE c.user.id = :userId")
	List<Category> findByUserId(@Param("userId") Long userId);

	@Query("SELECT c FROM Category c WHERE c.id = :id AND c.user.id = :userId")
	Optional<Category> findByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);

	@Query("SELECT c FROM Category c WHERE c.user.id = :userId AND c.type = :type")
	List<Category> findByUserIdAndType(@Param("userId") Long userId, @Param("type") TransactionType type);

	@Query("""
			SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END
			FROM Category c
			WHERE c.user.id = :userId AND c.name = :name AND c.type = :type
			""")
	boolean existsByUserIdAndNameAndType(@Param("userId") Long userId, @Param("name") String name,
			@Param("type") TransactionType type);

	@Query("""
			SELECT c FROM Category c
			WHERE c.user.id = :userId
			ORDER BY c.name ASC, c.id ASC
			""")
	List<Category> findByUserIdOrderByNameAscIdAsc(@Param("userId") Long userId);

	@Query("""
			SELECT c FROM Category c
			WHERE c.user.id = :userId AND c.type = :type
			ORDER BY c.name ASC, c.id ASC
			""")
	List<Category> findByUserIdAndTypeOrderByNameAscIdAsc(@Param("userId") Long userId,
			@Param("type") TransactionType type);

	@Query("""
			SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END
			FROM Category c
			WHERE c.user.id = :userId AND LOWER(c.name) = LOWER(:name) AND c.type = :type
			""")
	boolean existsByUserIdAndNameIgnoreCaseAndType(@Param("userId") Long userId, @Param("name") String name,
			@Param("type") TransactionType type);

	@Query("""
			SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END
			FROM Category c
			WHERE c.user.id = :userId AND LOWER(c.name) = LOWER(:name) AND c.type = :type AND c.id <> :excludedId
			""")
	boolean existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(@Param("userId") Long userId, @Param("name") String name,
			@Param("type") TransactionType type, @Param("excludedId") Long excludedId);

	/**
	 * Locks the matching category in the caller's transaction. Category writes
	 * should lock the owning user first, then this row, under READ_COMMITTED.
	 * Acquiring the lock does not refresh a snapshot taken by an earlier read.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT c FROM Category c WHERE c.id = :id AND c.user.id = :userId")
	Optional<Category> findOwnedByIdForUpdate(@Param("id") Long id, @Param("userId") Long userId);

}
