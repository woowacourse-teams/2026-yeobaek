package com.yeobaek.data.repositoryImpl.remote

import com.yeobaek.core.readingprogress.ReadingProgressSyncCoordinator
import com.yeobaek.data.api.UserApi
import com.yeobaek.data.dto.UserRequest
import com.yeobaek.data.dto.toModel
import com.yeobaek.data.local.UserPreferences
import com.yeobaek.data.model.RecentReadingModel
import com.yeobaek.data.model.UserModel
import com.yeobaek.data.repository.InvalidNicknameException
import com.yeobaek.data.repository.UserRepository
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode.Companion.BadRequest
import io.ktor.http.HttpStatusCode.Companion.NoContent
import io.ktor.http.HttpStatusCode.Companion.OK
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class UserRepositoryImpl(
    private val userApi: UserApi,
    private val userPreferences: UserPreferences,
    private val readingProgressSync: ReadingProgressSyncCoordinator,
    private val onCleanupFailure: (Exception) -> Unit = {},
) : UserRepository {
    private val cleanupMutex = Mutex()

    override suspend fun setUserData(nickname: String): UserModel {
        val response = userApi.createUser(UserRequest(nickname = nickname))

        return if (response.isSuccessful) {
            val setUser = response.body()?.toModel() ?: throw IllegalArgumentException("유저 정보가 없네요")

            userPreferences.saveUser(
                setUser.id,
                setUser.name,
            )
            setUser
        } else {
            throw IllegalArgumentException("회원 생성 실패 ${response.status}")
        }
    }

    override suspend fun updateNickname(nickname: String): UserModel {
        val response = userApi.updateNickname(UserRequest(nickname = nickname))

        if (!response.isSuccessful) {
            if (response.status == BadRequest) {
                val errorBody = response.raw().bodyAsText()
                val error = runCatching { Json.parseToJsonElement(errorBody) }.getOrNull() as? JsonObject
                if ((error?.get("code") as? JsonPrimitive)?.content == "INVALID_REQUEST") {
                    throw InvalidNicknameException()
                }
            }
            throw IllegalArgumentException("닉네임 변경 실패 ${response.status}")
        }

        val updatedUser = response.body()?.toModel()
            ?: throw IllegalArgumentException("닉네임 변경 응답에 유저 정보가 없습니다.")

        userPreferences.saveUser(
            updatedUser.id,
            updatedUser.name,
        )
        return updatedUser
    }

    override suspend fun getRecentReading(): RecentReadingModel? {
        val response = userApi.getRecentReading()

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
