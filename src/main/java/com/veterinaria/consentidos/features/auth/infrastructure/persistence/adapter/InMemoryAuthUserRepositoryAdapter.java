package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.entity.AuthUser;
import com.veterinaria.consentidos.features.auth.domain.exception.AuthenticationFailedException;
import com.veterinaria.consentidos.features.auth.domain.repository.AuthUserRepository;
import com.veterinaria.consentidos.features.auth.infrastructure.config.PreRegisteredUsersProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Profile("local")
public class InMemoryAuthUserRepositoryAdapter implements AuthUserRepository {

    private final Map<String, AuthUser> byGoogleSub = new ConcurrentHashMap<>();
    private final Map<String, AuthUser> byEmail = new ConcurrentHashMap<>();
    private final Map<String, AuthUser> byUserId = new ConcurrentHashMap<>();

    public InMemoryAuthUserRepositoryAdapter(PreRegisteredUsersProperties properties) {
        properties.getPreRegistered().forEach(user -> {
            String identityKey = user.getGoogleSub() != null && !user.getGoogleSub().isBlank()
                ? user.getGoogleSub()
                : user.getEmail();
            String userId = UUID.nameUUIDFromBytes(
                ("auth-user:" + identityKey).getBytes(StandardCharsets.UTF_8)
            ).toString();
            AuthUser authUser = new AuthUser(
                userId,
                blankToNull(user.getGoogleSub()),
                user.getEmail(),
                user.getDisplayName(),
                user.isActive()
            );
            index(authUser);
        });
    }

    @Override
    public Optional<AuthUser> findActiveByGoogleSub(String googleSub) {
        return activeOf(byGoogleSub.get(googleSub));
    }

    @Override
    public Optional<AuthUser> findActiveByEmail(String email) {
        return activeOf(byEmail.get(normalizeEmail(email)));
    }

    @Override
    public Optional<AuthUser> findActiveByUserId(String userId) {
        return activeOf(byUserId.get(userId));
    }

    @Override
    public AuthUser bindGoogleSub(String userId, String googleSub) {
        AuthUser current = byUserId.get(userId);
        if (current == null || !current.active()) {
            throw AuthenticationFailedException.invalidCredentials();
        }
        if (googleSub.equals(current.googleSub())) {
            return current;
        }
        if (current.googleSub() != null) {
            throw AuthenticationFailedException.invalidCredentials();
        }
        if (byGoogleSub.containsKey(googleSub)) {
            throw AuthenticationFailedException.invalidCredentials();
        }

        AuthUser bound = new AuthUser(
            current.userId(),
            googleSub,
            current.email(),
            current.displayName(),
            current.active()
        );
        index(bound);
        return bound;
    }

    private void index(AuthUser authUser) {
        byUserId.put(authUser.userId(), authUser);
        byEmail.put(normalizeEmail(authUser.email()), authUser);
        if (authUser.googleSub() != null) {
            byGoogleSub.put(authUser.googleSub(), authUser);
        }
    }

    private static Optional<AuthUser> activeOf(AuthUser user) {
        if (user == null || !user.active()) {
            return Optional.empty();
        }
        return Optional.of(user);
    }

    private static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
