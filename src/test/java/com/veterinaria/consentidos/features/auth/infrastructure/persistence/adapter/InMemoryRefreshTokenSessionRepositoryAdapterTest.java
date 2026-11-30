package com.veterinaria.consentidos.features.auth.infrastructure.persistence.adapter;

import com.veterinaria.consentidos.features.auth.domain.repository.RefreshTokenSessionRepository;

class InMemoryRefreshTokenSessionRepositoryAdapterTest extends RefreshTokenSessionRepositoryContract {

    @Override
    protected RefreshTokenSessionRepository newRepository() {
        return new InMemoryRefreshTokenSessionRepositoryAdapter();
    }
}
