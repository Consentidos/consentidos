package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.application.usecase.GetAuthSessionUseCase;
import com.veterinaria.consentidos.features.auth.domain.entity.RefreshTokenSession;
import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;
import com.veterinaria.consentidos.features.auth.infrastructure.persistence.entity.AuthUserJpaEntity;
import com.veterinaria.consentidos.features.auth.infrastructure.persistence.repository.AuthUserJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DataJpaTest
class AuthSessionUserStatusIntegrationTest {

	@Autowired
	private TestEntityManager entityManager;

	@Autowired
	private AuthUserJpaRepository authUserJpaRepository;

	@Test
	void sessionFollowsPersistedUserStatusAndDeletion() {
		AuthUserJpaEntity user = new AuthUserJpaEntity();
		user.setPersonId(1L);
		user.setEmail("user@example.com");
		user.setDisplayName("User");
		user.setActive(true);
		entityManager.persistAndFlush(user);

		RefreshTokenSessionRepository sessions = mock(RefreshTokenSessionRepository.class);
		RefreshTokenSession session = new RefreshTokenSession(
			"token-1", user.getId().toString(), "session-1",
			Instant.now().plusSeconds(60), Instant.now(), null, null
		);
		when(sessions.findActiveBySessionId("session-1")).thenReturn(Optional.of(session));
		GetAuthSessionUseCase useCase = new GetAuthSessionUseCase(
			sessions, new PostgresAuthUserRepositoryAdapter(authUserJpaRepository)
		);

		assertEquals(Optional.of(session), useCase.execute("session-1"));

		user.setActive(false);
		entityManager.flush();
		assertTrue(useCase.execute("session-1").isEmpty());

		user.setActive(true);
		entityManager.flush();
		assertEquals(Optional.of(session), useCase.execute("session-1"));

		entityManager.remove(user);
		entityManager.flush();
		assertTrue(useCase.execute("session-1").isEmpty());
	}
}
