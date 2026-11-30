package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.infrastructure.config.PreRegisteredUsersProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryAuthUserRepositoryAdapterTest {

    @Test
    void emailOnlyUsersAreFoundByEmailAndBindGoogleSubOnce() {
        PreRegisteredUsersProperties properties = new PreRegisteredUsersProperties();
        PreRegisteredUsersProperties.PreRegisteredUser row = new PreRegisteredUsersProperties.PreRegisteredUser();
        row.setEmail("User@Mail.com");
        row.setDisplayName("User");
        row.setActive(true);
        properties.setPreRegistered(List.of(row));

        InMemoryAuthUserRepositoryAdapter adapter = new InMemoryAuthUserRepositoryAdapter(properties);

        AuthUser unbound = adapter.findActiveByEmail("user@mail.com").orElseThrow();
        assertNull(unbound.googleSub());
        assertTrue(adapter.findActiveByGoogleSub("sub-1").isEmpty());

        AuthUser bound = adapter.bindGoogleSub(unbound.userId(), "sub-1");
        assertEquals("sub-1", bound.googleSub());
        assertEquals(bound, adapter.findActiveByGoogleSub("sub-1").orElseThrow());
        assertEquals(bound, adapter.bindGoogleSub(unbound.userId(), "sub-1"));
        assertThrows(SecurityException.class, () -> adapter.bindGoogleSub(unbound.userId(), "other-sub"));
    }
}
