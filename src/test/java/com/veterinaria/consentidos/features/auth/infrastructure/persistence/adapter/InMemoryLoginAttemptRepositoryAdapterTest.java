package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.repository.LoginAttemptRepository;

class InMemoryLoginAttemptRepositoryAdapterTest extends LoginAttemptRepositoryContract {

    @Override
    protected LoginAttemptRepository newRepository() {
        return new InMemoryLoginAttemptRepositoryAdapter();
    }
}
