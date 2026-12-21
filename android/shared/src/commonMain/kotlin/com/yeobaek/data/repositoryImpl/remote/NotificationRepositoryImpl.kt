package com.yeobaek.data.repositoryImpl.remote

import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.apiCall
import com.yeobaek.core.network.requestApi
import com.yeobaek.data.api.NotificationApi
import com.yeobaek.data.dto.GroupNotificationPreferenceDto
import com.yeobaek.data.dto.NotificationPreferencesUpdateRequest
import com.yeobaek.data.dto.NotificationRegistrationRequest
import com.yeobaek.data.dto.toModel
import com.yeobaek.data.model.NotificationPreferences
import com.yeobaek.data.model.NotificationSetting
import com.yeobaek.data.repository.NotificationPreferencesException
import com.yeobaek.data.repository.NotificationRegistrationException
import com.yeobaek.data.repository.NotificationRepository
import de.jensklingenberg.ktorfit.Response

class NotificationRepositoryImpl(
    private val notificationApi: NotificationApi,
) : NotificationRepository {
    override suspend fun register(memberId: Int, fid: String) {
        try {
            requestApi { notificationApi.register(memberId, NotificationRegistrationRequest(fid)) }
        } catch (exception: ApiException) {
            throw exception.statusCode?.let { NotificationRegistrationException(it) } ?: exception
        }
    }

    override suspend fun getPreferences(memberId: Int, fid: String): NotificationPreferences =
        withRegisteredDevice(memberId, fid) {
            val response = notificationApi.getPreferences(memberId, fid)
            response.requireSuccess()
            response.body()?.toModel() ?: throw ApiException(ApiFailureKind.INVALID_RESPONSE)
        }

    override suspend fun updatePreferences(memberId: Int, fid: String, setting: NotificationSetting, enabled: Boolean) {
        withRegisteredDevice(memberId, fid) {
            notificationApi.updatePreferences(
                memberId,
                fid,
                NotificationPreferencesUpdateRequest.from(setting, enabled),
            )
                .requireSuccess()
        }
    }

    override suspend fun getGroupPreference(memberId: Int, fid: String, groupId: Long): Boolean =
        withRegisteredDevice(memberId, fid) {
            val response = notificationApi.getGroupPreference(groupId, memberId, fid)
            response.requireSuccess()
            response.body()?.enabled ?: throw ApiException(ApiFailureKind.INVALID_RESPONSE)
        }

    override suspend fun updateGroupPreference(memberId: Int, fid: String, groupId: Long, enabled: Boolean) {
        withRegisteredDevice(memberId, fid) {
            notificationApi.updateGroupPreference(groupId, memberId, fid, GroupNotificationPreferenceDto(enabled))
                .requireSuccess()
        }
    }

    private suspend fun <T> withRegisteredDevice(memberId: Int, fid: String, request: suspend () -> T): T = apiCall {
        try {
            request()
        } catch (exception: NotificationPreferencesException) {
            if (exception.statusCode != 400 || exception.code != "NOTIFICATION_REGISTRATION_NOT_FOUND") throw exception
            register(memberId, fid)
            request()
        }
    }

    private suspend fun Response<*>.requireSuccess() {
        try {
            requestApi { this }
        } catch (exception: ApiException) {
            throw exception.statusCode?.let { NotificationPreferencesException(it, exception.code) } ?: exception
        }
    }
}
