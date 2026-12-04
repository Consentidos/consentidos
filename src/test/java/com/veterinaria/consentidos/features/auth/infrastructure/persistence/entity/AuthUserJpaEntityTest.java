package com.veterinaria.consentidos.features.auth.infrastructure.persistence.entity;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthUserJpaEntityTest {

	@Test
	void should_mapToDomain_when_idPresent() {
		UUID id = UUID.randomUUID();
		AuthUserJpaEntity entity = new AuthUserJpaEntity();
		entity.setId(id);
		entity.setGoogleSub("sub-1");
		entity.setEmail("user@mail.com");
		entity.setDisplayName("User");
		entity.setActive(true);

		AuthUser user = entity.toDomain();

		assertEquals(id.toString(), user.userId());
		assertEquals("sub-1", user.googleSub());
		assertEquals("user@mail.com", user.email());
		assertEquals("User", user.displayName());
		assertTrue(user.active());
	}

	@Test
	void should_mapNullUserId_when_entityIdMissing() {
		AuthUserJpaEntity entity = new AuthUserJpaEntity();
		entity.setEmail("user@mail.com");
		entity.setDisplayName("User");
		entity.setActive(false);

		assertNull(entity.toDomain().userId());
	}

	@Test
	void should_assignIdAndTimestamps_onPrePersist() {
		AuthUserJpaEntity entity = new AuthUserJpaEntity();
		entity.setPersonId(10L);
		entity.setEmail("user@mail.com");
		entity.setDisplayName("User");
		entity.setActive(true);

		entity.prePersist();

		assertNotNull(entity.getId());
		assertNotNull(entity.getCreatedAt());
		assertNotNull(entity.getUpdatedAt());
		assertEquals(entity.getCreatedAt(), entity.getUpdatedAt());
	}

	@Test
	void should_keepExistingIdAndCreatedAt_onPrePersist() {
		UUID id = UUID.randomUUID();
		AuthUserJpaEntity entity = new AuthUserJpaEntity();
		entity.setId(id);
		entity.setCreatedAt(java.time.Instant.parse("2026-01-01T00:00:00Z"));
		entity.setPersonId(10L);
		entity.setEmail("user@mail.com");
		entity.setDisplayName("User");
		entity.setActive(true);

		entity.prePersist();

		assertEquals(id, entity.getId());
		assertEquals(java.time.Instant.parse("2026-01-01T00:00:00Z"), entity.getCreatedAt());
		assertNotNull(entity.getUpdatedAt());
	}

	@Test
	void should_refreshUpdatedAt_onPreUpdate() {
		AuthUserJpaEntity entity = new AuthUserJpaEntity();
		entity.setUpdatedAt(java.time.Instant.parse("2026-01-01T00:00:00Z"));

		entity.preUpdate();

		assertTrue(entity.getUpdatedAt().isAfter(java.time.Instant.parse("2026-01-01T00:00:00Z")));
	}
}
