package com.yeobaek.data.repository

import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.httpApiFailure
import com.yeobaek.data.model.NotificationPreferences
import com.yeobaek.data.model.NotificationSetting

interface NotificationRepository {
    suspend fun register(memberId: Int, fid: String)
    suspend fun getPreferences(memberId: Int, fid: String): NotificationPreferences
    suspend fun updatePreferences(memberId: Int, fid: String, setting: NotificationSetting, enabled: Boolean)
    suspend fun getGroupPreference(memberId: Int, fid: String, groupId: Long): Boolean
    suspend fun updateGroupPreference(memberId: Int, fid: String, groupId: Long, enabled: Boolean)
}

class NotificationRegistrationException(
    override val statusCode: Int,
) : ApiException(httpApiFailure(statusCode, "").kind, statusCode)

class NotificationPreferencesException(
    override val statusCode: Int,
    override val code: String?,
) : ApiException(httpApiFailure(statusCode, "").kind, statusCode, code)
