package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.infrastructure.persistence.entity.AuthUserJpaEntity;
import com.veterinaria.consentidos.features.auth.infrastructure.persistence.repository.AuthUserJpaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PostgresAuthUserRepositoryAdapterTest {

	@Mock
	private AuthUserJpaRepository authUserJpaRepository;

	@InjectMocks
	private PostgresAuthUserRepositoryAdapter adapter;

	@Test
	void should_findActiveByGoogleSub() {
		AuthUserJpaEntity entity = activeEntity(UUID.randomUUID(), "sub-1", "user@mail.com");
		when(authUserJpaRepository.findByGoogleSubAndActiveTrue("sub-1")).thenReturn(Optional.of(entity));

		AuthUser user = adapter.findActiveByGoogleSub("sub-1").orElseThrow();

		assertEquals("sub-1", user.googleSub());
		assertEquals("user@mail.com", user.email());
	}

	@Test
	void should_findActiveByEmail() {
		AuthUserJpaEntity entity = activeEntity(UUID.randomUUID(), null, "user@mail.com");
		when(authUserJpaRepository.findByEmailIgnoreCaseAndActiveTrue("user@mail.com"))
			.thenReturn(Optional.of(entity));

		assertTrue(adapter.findActiveByEmail("user@mail.com").isPresent());
	}

	@Test
	void should_returnEmpty_when_userIdIsNotAUuid() {
		assertTrue(adapter.findActiveByUserId("not-a-uuid").isEmpty());
		verify(authUserJpaRepository, never()).findByIdAndActiveTrue(any(UUID.class));
	}

	@Test
	void should_findActiveByUserId() {
		UUID id = UUID.randomUUID();
		when(authUserJpaRepository.findByIdAndActiveTrue(id))
			.thenReturn(Optional.of(activeEntity(id, "sub-1", "user@mail.com")));

		assertEquals(id.toString(), adapter.findActiveByUserId(id.toString()).orElseThrow().userId());
	}

	@Test
	void should_rejectBind_when_userIdIsInvalid() {
		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> adapter.bindGoogleSub("bad-id", "sub-1")
		);
		assertEquals("Invalid login credentials", error.getMessage());
	}

	@Test
	void should_rejectBind_when_userIsMissing() {
		UUID id = UUID.randomUUID();
		when(authUserJpaRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.empty());

		assertThrows(AuthenticationFailedException.class, () -> adapter.bindGoogleSub(id.toString(), "sub-1"));
	}

	@Test
	void should_returnSameUser_when_googleSubAlreadyBound() {
		UUID id = UUID.randomUUID();
		AuthUserJpaEntity entity = activeEntity(id, "sub-1", "user@mail.com");
		when(authUserJpaRepository.findByIdAndActiveTrue(id)).thenReturn(Optional.of(entity));

		AuthUser user = adapter.bindGoogleSub(id.toString(), "sub-1");

		assertEquals("sub-1", user.googleSub());
		verify(authUserJpaRepository, never())
			.bindGoogleSubIfUnbound(any(UUID.class), any(String.class), any(Instant.class));
	}

	@Test
	void should_rejectBind_when_anotherGoogleSubIsAlreadyBound() {
		UUID id = UUID.randomUUID();
		when(authUserJpaRepository.findByIdAndActiveTrue(id))
			.thenReturn(Optional.of(activeEntity(id, "sub-existing", "user@mail.com")));

		assertThrows(AuthenticationFailedException.class, () -> adapter.bindGoogleSub(id.toString(), "sub-new"));
		verify(authUserJpaRepository, never())
			.bindGoogleSubIfUnbound(any(UUID.class), any(String.class), any(Instant.class));
	}

	@Test
	void should_bindGoogleSub_when_userHasNoGoogleSubYet() {
		UUID id = UUID.randomUUID();
		AuthUserJpaEntity unbound = activeEntity(id, null, "user@mail.com");
		AuthUserJpaEntity bound = activeEntity(id, "sub-1", "user@mail.com");
		when(authUserJpaRepository.findByIdAndActiveTrue(id))
			.thenReturn(Optional.of(unbound))
			.thenReturn(Optional.of(bound));
		when(authUserJpaRepository.bindGoogleSubIfUnbound(eq(id), eq("sub-1"), any(Instant.class)))
			.thenReturn(1);

		AuthUser user = adapter.bindGoogleSub(id.toString(), "sub-1");

		assertEquals("sub-1", user.googleSub());
		assertEquals(id.toString(), user.userId());
	}

	@Test
	void should_rejectBind_when_googleSubCollides() {
		UUID id = UUID.randomUUID();
		when(authUserJpaRepository.findByIdAndActiveTrue(id))
			.thenReturn(Optional.of(activeEntity(id, null, "user@mail.com")));
		when(authUserJpaRepository.bindGoogleSubIfUnbound(eq(id), eq("sub-1"), any(Instant.class)))
			.thenThrow(new DataIntegrityViolationException("dup"));

		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> adapter.bindGoogleSub(id.toString(), "sub-1")
		);
		assertEquals("Invalid login credentials", error.getMessage());
	}

	@Test
	void should_rejectBind_when_conditionalUpdateAffectsNoRows() {
		UUID id = UUID.randomUUID();
		AuthUserJpaEntity unbound = activeEntity(id, null, "user@mail.com");
		AuthUserJpaEntity takenByOtherBind = activeEntity(id, "sub-other", "user@mail.com");
		when(authUserJpaRepository.findByIdAndActiveTrue(id))
			.thenReturn(Optional.of(unbound))
			.thenReturn(Optional.of(takenByOtherBind));
		when(authUserJpaRepository.bindGoogleSubIfUnbound(eq(id), eq("sub-1"), any(Instant.class)))
			.thenReturn(0);

		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> adapter.bindGoogleSub(id.toString(), "sub-1")
		);
		assertEquals("Invalid login credentials", error.getMessage());
	}

	@Test
	void should_returnUser_when_concurrentBindWonWithSameSub() {
		UUID id = UUID.randomUUID();
		AuthUserJpaEntity unbound = activeEntity(id, null, "user@mail.com");
		AuthUserJpaEntity boundByPeer = activeEntity(id, "sub-1", "user@mail.com");
		when(authUserJpaRepository.findByIdAndActiveTrue(id))
			.thenReturn(Optional.of(unbound))
			.thenReturn(Optional.of(boundByPeer));
		when(authUserJpaRepository.bindGoogleSubIfUnbound(eq(id), eq("sub-1"), any(Instant.class)))
			.thenReturn(0);

		AuthUser user = adapter.bindGoogleSub(id.toString(), "sub-1");

		assertEquals("sub-1", user.googleSub());
		assertEquals(id.toString(), user.userId());
	}

	@Test
	void should_rejectBind_when_reloadAfterSuccessfulUpdateFindsNoUser() {
		UUID id = UUID.randomUUID();
		when(authUserJpaRepository.findByIdAndActiveTrue(id))
			.thenReturn(Optional.of(activeEntity(id, null, "user@mail.com")))
			.thenReturn(Optional.empty());
		when(authUserJpaRepository.bindGoogleSubIfUnbound(eq(id), eq("sub-1"), any(Instant.class)))
			.thenReturn(1);

		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> adapter.bindGoogleSub(id.toString(), "sub-1")
		);
		assertEquals("Invalid login credentials", error.getMessage());
	}

	@Test
	void should_rejectBind_when_reloadAfterZeroUpdateFindsNoUser() {
		UUID id = UUID.randomUUID();
		when(authUserJpaRepository.findByIdAndActiveTrue(id))
			.thenReturn(Optional.of(activeEntity(id, null, "user@mail.com")))
			.thenReturn(Optional.empty());
		when(authUserJpaRepository.bindGoogleSubIfUnbound(eq(id), eq("sub-1"), any(Instant.class)))
			.thenReturn(0);

		AuthenticationFailedException error = assertThrows(
			AuthenticationFailedException.class, () -> adapter.bindGoogleSub(id.toString(), "sub-1")
		);
		assertEquals("Invalid login credentials", error.getMessage());
	}

	private static AuthUserJpaEntity activeEntity(UUID id, String googleSub, String email) {
		AuthUserJpaEntity entity = new AuthUserJpaEntity();
		entity.setId(id);
		entity.setPersonId(1L);
		entity.setGoogleSub(googleSub);
		entity.setEmail(email);
		entity.setDisplayName("User");
		entity.setActive(true);
		return entity;
	}
}
