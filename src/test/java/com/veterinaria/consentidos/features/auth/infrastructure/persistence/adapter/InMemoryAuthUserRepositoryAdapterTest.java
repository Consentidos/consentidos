package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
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
        assertThrows(AuthenticationFailedException.class, () -> adapter.bindGoogleSub(unbound.userId(), "other-sub"));
    }

    @Test
    void should_indexPreRegisteredGoogleSubAndFindByUserId() {
        PreRegisteredUsersProperties properties = new PreRegisteredUsersProperties();
        PreRegisteredUsersProperties.PreRegisteredUser row = new PreRegisteredUsersProperties.PreRegisteredUser();
        row.setGoogleSub("  ");
        row.setEmail("bound@mail.com");
        row.setDisplayName("Bound");
        row.setActive(true);
        PreRegisteredUsersProperties.PreRegisteredUser withSub = new PreRegisteredUsersProperties.PreRegisteredUser();
        withSub.setGoogleSub("sub-ready");
        withSub.setEmail("ready@mail.com");
        withSub.setDisplayName("Ready");
        withSub.setActive(true);
        properties.setPreRegistered(List.of(row, withSub));

        InMemoryAuthUserRepositoryAdapter adapter = new InMemoryAuthUserRepositoryAdapter(properties);

        AuthUser ready = adapter.findActiveByGoogleSub("sub-ready").orElseThrow();
        assertEquals(ready, adapter.findActiveByUserId(ready.userId()).orElseThrow());
        assertNull(adapter.findActiveByEmail("bound@mail.com").orElseThrow().googleSub());
    }

    @Test
    void should_hideInactiveUsersAndRejectInvalidBinds() {
        PreRegisteredUsersProperties properties = new PreRegisteredUsersProperties();
        PreRegisteredUsersProperties.PreRegisteredUser inactive = new PreRegisteredUsersProperties.PreRegisteredUser();
        inactive.setEmail("inactive@mail.com");
        inactive.setDisplayName("Inactive");
        inactive.setActive(false);
        PreRegisteredUsersProperties.PreRegisteredUser active = new PreRegisteredUsersProperties.PreRegisteredUser();
        active.setEmail("active@mail.com");
        active.setDisplayName("Active");
        active.setActive(true);
        PreRegisteredUsersProperties.PreRegisteredUser taken = new PreRegisteredUsersProperties.PreRegisteredUser();
        taken.setGoogleSub("taken-sub");
        taken.setEmail("taken@mail.com");
        taken.setDisplayName("Taken");
        taken.setActive(true);
        properties.setPreRegistered(List.of(inactive, active, taken));

        InMemoryAuthUserRepositoryAdapter adapter = new InMemoryAuthUserRepositoryAdapter(properties);

        assertTrue(adapter.findActiveByEmail("inactive@mail.com").isEmpty());
        assertThrows(AuthenticationFailedException.class, () -> adapter.bindGoogleSub("missing", "sub-1"));

        AuthUser unbound = adapter.findActiveByEmail("active@mail.com").orElseThrow();
        assertThrows(AuthenticationFailedException.class, () -> adapter.bindGoogleSub(unbound.userId(), "taken-sub"));
    }
}
