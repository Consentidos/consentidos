package com.veterinaria.consentidos.features.auth.infrastructure.persistence.repository;

import com.veterinaria.consentidos.features.auth.infrastructure.persistence.entity.AuthUserJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AuthUserJpaRepository extends JpaRepository<AuthUserJpaEntity, UUID> {
	Optional<AuthUserJpaEntity> findByGoogleSubAndActiveTrue(String googleSub);

	Optional<AuthUserJpaEntity> findByEmailIgnoreCaseAndActiveTrue(String email);

	Optional<AuthUserJpaEntity> findByIdAndActiveTrue(UUID id);

	/**
	 * Atomically binds {@code googleSub} only when the active user still has none.
	 * Returns 1 when the row was updated, 0 when a concurrent bind already happened
	 * (or the user is no longer eligible). Unique collisions on {@code google_sub}
	 * still surface as {@code DataIntegrityViolationException} after flush.
	 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
		UPDATE AuthUserJpaEntity u
		   SET u.googleSub = :googleSub,
		       u.updatedAt = :updatedAt
		 WHERE u.id = :id
		   AND u.active = true
		   AND u.googleSub IS NULL
		""")
	int bindGoogleSubIfUnbound(
		@Param("id") UUID id,
		@Param("googleSub") String googleSub,
		@Param("updatedAt") Instant updatedAt
	);
}
