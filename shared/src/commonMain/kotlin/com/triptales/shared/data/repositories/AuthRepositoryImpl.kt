package com.triptales.shared.data.repositories

import com.triptales.shared.core.network.TripTalesApiClient
import com.triptales.shared.core.storage.SecureTokenStorage
import com.triptales.shared.data.local.LocalCacheDataSource
import com.triptales.shared.data.local.LocalSeedData
import com.triptales.shared.data.mappers.toDomain
import com.triptales.shared.domain.models.UserProfile
import com.triptales.shared.domain.repositories.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AuthRepositoryImpl(
    private val api: TripTalesApiClient,
    private val tokenStorage: SecureTokenStorage,
    private val cache: LocalCacheDataSource
) : AuthRepository {
    private val _currentUser = MutableStateFlow(cache.getProfile())
    override val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    private val _authToken = MutableStateFlow(tokenStorage.getToken())
    override val authToken: StateFlow<String?> = _authToken.asStateFlow()

    private val _isDemoMode = MutableStateFlow(true)
    override val isDemoMode: StateFlow<Boolean> = _isDemoMode.asStateFlow()

    override suspend fun demoLogin(username: String): Result<UserProfile> {
        cache.seedIfEmpty()
        return runCatching {
            val session = api.demoLogin(username)
            val user = session.user.toDomain()
            tokenStorage.saveToken(session.token)
            tokenStorage.saveUserId(user.id)
            cache.saveProfile(user)
            _authToken.value = session.token
            _currentUser.value = user
            _isDemoMode.value = session.isDemo
            user
        }.recoverCatching {
            val fallback = LocalSeedData.demoUser.copy(username = username.ifBlank { "alex_explorer" })
            val demoToken = "demo-token-${fallback.id}"
            tokenStorage.saveToken(demoToken)
            tokenStorage.saveUserId(fallback.id)
            cache.saveProfile(fallback)
            _authToken.value = demoToken
            _currentUser.value = fallback
            _isDemoMode.value = true
            fallback
        }
    }

    override suspend fun restoreOrAutoDemoLogin(): UserProfile {
        cache.seedIfEmpty()
        val existingToken = tokenStorage.getToken()
        if (!existingToken.isNullOrBlank()) {
            runCatching { api.getMe().toDomain() }.onSuccess { user ->
                cache.saveProfile(user)
                _currentUser.value = user
                _authToken.value = existingToken
                return user
            }
            cache.getProfile()?.let { cached ->
                _currentUser.value = cached
                _authToken.value = existingToken
                return cached
            }
        }
        return demoLogin("alex_explorer").getOrElse { LocalSeedData.demoUser }
    }

    override suspend fun logout() {
        runCatching { api.logout() }
        tokenStorage.clear()
        _authToken.value = null
        _currentUser.value = null
    }
}
