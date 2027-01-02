package com.yeobaek.data.local

import android.content.Context
import com.russhwolf.settings.SharedPreferencesSettings

fun createAiQuestionRetryStoreFactory(context: Context): (Int, Long) -> AiQuestionRetryStore {
    val preferences = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
    // The registration record must reach disk before the network request starts.
    val settings = SharedPreferencesSettings(preferences, commit = true)
    return { memberId, clubId -> AiQuestionRetryStore(settings, memberId, clubId) }
}
