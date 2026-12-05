package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.infrastructure.persistence.entity.AuthUserJpaEntity;
import com.veterinaria.consentidos.features.auth.infrastructure.persistence.repository.AuthUserJpaRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
@Profile("!local")
public class PostgresAuthUserRepositoryAdapter implements AuthUserRepository {

	private final AuthUserJpaRepository authUserJpaRepository;

	public PostgresAuthUserRepositoryAdapter(AuthUserJpaRepository authUserJpaRepository) {
		this.authUserJpaRepository = authUserJpaRepository;
	}

	@Override
	public Optional<AuthUser> findActiveByGoogleSub(String googleSub) {
		return authUserJpaRepository.findByGoogleSubAndActiveTrue(googleSub)
			.map(AuthUserJpaEntity::toDomain);
	}

	@Override
	public Optional<AuthUser> findActiveByEmail(String email) {
		return authUserJpaRepository.findByEmailIgnoreCaseAndActiveTrue(email)
			.map(AuthUserJpaEntity::toDomain);
	}

	@Override
	public Optional<AuthUser> findActiveByUserId(String userId) {
		try {
			UUID id = UUID.fromString(userId);
			return authUserJpaRepository.findByIdAndActiveTrue(id)
				.map(AuthUserJpaEntity::toDomain);
		} catch (IllegalArgumentException ex) {
			return Optional.empty();
		}
	}

	@Override
	@Transactional
	public AuthUser bindGoogleSub(String userId, String googleSub) {
		UUID id;
		try {
			id = UUID.fromString(userId);
		} catch (IllegalArgumentException ex) {
			throw AuthenticationFailedException.invalidCredentials();
		}

		AuthUserJpaEntity entity = authUserJpaRepository.findByIdAndActiveTrue(id)
			.orElseThrow(AuthenticationFailedException::invalidCredentials);

		if (googleSub.equals(entity.getGoogleSub())) {
			return entity.toDomain();
		}
		if (entity.getGoogleSub() != null) {
			throw AuthenticationFailedException.invalidCredentials();
		}

		try {
			int updated = authUserJpaRepository.bindGoogleSubIfUnbound(id, googleSub, Instant.now());
			if (updated == 1) {
				return requireActive(id).toDomain();
			}

			AuthUserJpaEntity reloaded = requireActive(id);
			if (googleSub.equals(reloaded.getGoogleSub())) {
				return reloaded.toDomain();
			}
			throw AuthenticationFailedException.invalidCredentials();
		} catch (DataIntegrityViolationException ex) {
			throw AuthenticationFailedException.invalidCredentials("Google sub already bound", ex);
		}
	}

	private AuthUserJpaEntity requireActive(UUID id) {
		return authUserJpaRepository.findByIdAndActiveTrue(id)
			.orElseThrow(AuthenticationFailedException::invalidCredentials);
	}
}
