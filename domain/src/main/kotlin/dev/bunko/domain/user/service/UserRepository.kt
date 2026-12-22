package dev.bunko.domain.user.service

import dev.bunko.domain.user.model.LoginData

interface UserRepository {
    suspend fun loginUI(username: String, password: String): LoginData

    suspend fun refreshUI(refreshToken: String): String

    suspend fun loginSimple(username: String, password: String): String
}
