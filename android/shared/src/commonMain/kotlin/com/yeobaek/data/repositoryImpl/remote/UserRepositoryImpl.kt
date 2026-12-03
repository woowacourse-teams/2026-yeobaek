package com.yeobaek.data.repositoryImpl.remote

import com.yeobaek.core.network.requestApi
import com.yeobaek.core.network.requestApiBody
import com.yeobaek.core.readingprogress.ReadingProgressSyncCoordinator
import com.yeobaek.data.api.UserApi
import com.yeobaek.data.dto.UserRequest
import com.yeobaek.data.dto.toModel
import com.yeobaek.data.local.UserPreferences
import com.yeobaek.data.model.RecentReadingModel
import com.yeobaek.data.model.UserModel
import com.yeobaek.data.repository.UserRepository
import io.ktor.http.HttpStatusCode.Companion.NoContent
import io.ktor.http.HttpStatusCode.Companion.OK
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class UserRepositoryImpl(
    private val userApi: UserApi,
    private val userPreferences: UserPreferences,
    private val readingProgressSync: ReadingProgressSyncCoordinator,
    private val onCleanupFailure: (Exception) -> Unit = {},
) : UserRepository {
    private val cleanupMutex = Mutex()

    override suspend fun setUserData(nickname: String): UserModel {
        val user = requestApiBody { userApi.createUser(UserRequest(nickname = nickname)) }.toModel()
        userPreferences.saveUser(user.id, user.name)
        return user
    }

    override suspend fun updateNickname(nickname: String): UserModel {
        val user = requestApiBody { userApi.updateNickname(UserRequest(nickname = nickname)) }.toModel()
        userPreferences.saveUser(user.id, user.name)
        return user
    }

    override suspend fun getRecentReading(): RecentReadingModel? {
        val response = requestApi { userApi.getRecentReading() }

        return when (response.status) {
            OK -> response.body()?.toModel()
                ?: throw IllegalArgumentException("최근에 읽은 책 정보가 없네요")

            NoContent -> null

            else -> throw IllegalArgumentException("최근에 읽은 책 정보를 가져오는데 실패했습니다. ${response.status}")
        }
    }

    override suspend fun getUserId(): Int =
        userPreferences.getUserId() ?: throw IllegalArgumentException("유저 아이디 정보가 없네요")

    override suspend fun getUsername(): String = userPreferences.getUsername() ?: throw IllegalArgumentException(
        "유저 이름 정보가 없네요",
    )

    override suspend fun deleteAccount() {
        val deletedMemberId = getUserId()
        val response = userApi.deleteAccount()

        if (response.isSuccessful) {
            userPreferences.markReadingProgressForDeletion(deletedMemberId)
            if (userPreferences.getUserId() == deletedMemberId) userPreferences.clearUser()
            retryPendingReadingProgressCleanup()
        } else {
            throw IllegalArgumentException("회원 탈퇴 실패 ${response.status}")
        }
    }

    suspend fun retryPendingReadingProgressCleanup() {
        cleanupMutex.withLock {
            for (memberId in userPreferences.pendingReadingProgressDeletions()) {
                try {
                    readingProgressSync.removeMember(memberId).await()
                    userPreferences.completeReadingProgressDeletion(memberId)
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    try {
                        onCleanupFailure(exception)
                    } catch (_: Exception) {
                        // The persisted deletion remains available even if diagnostics fails.
                    }
                }
            }
        }
    }

    override suspend fun blockUser(userId: Int) {
        val response = userApi.blockUser(userId)

        if (!response.isSuccessful) throw IllegalArgumentException("회원 차단 실패 ${response.status}")
    }

    override suspend fun unBlockUser(userId: Int) {
        val response = userApi.unBlockUser(userId)

        if (!response.isSuccessful) throw IllegalArgumentException("회원 차단 해제 실패 ${response.status}")
    }
}
