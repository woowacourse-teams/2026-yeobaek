package com.yeobaek.core.network

import com.yeobaek.data.api.AiParticipantApi
import com.yeobaek.data.api.BookApi
import com.yeobaek.data.api.ClubApi
import com.yeobaek.data.api.CommentApi
import com.yeobaek.data.api.NotificationApi
import com.yeobaek.data.api.PublicRoomApi
import com.yeobaek.data.api.ReaderApi
import com.yeobaek.data.api.SurveyApi
import com.yeobaek.data.api.UserApi
import com.yeobaek.data.api.createAiParticipantApi
import com.yeobaek.data.api.createBookApi
import com.yeobaek.data.api.createClubApi
import com.yeobaek.data.api.createCommentApi
import com.yeobaek.data.api.createNotificationApi
import com.yeobaek.data.api.createPublicRoomApi
import com.yeobaek.data.api.createReaderApi
import com.yeobaek.data.api.createSurveyApi
import com.yeobaek.data.api.createUserApi
import de.jensklingenberg.ktorfit.Ktorfit

class ApiProvider(
    ktorfit: Ktorfit,
) {
    val userApi: UserApi = ktorfit.createUserApi()
    val notificationApi: NotificationApi = ktorfit.createNotificationApi()
    val bookApi: BookApi = ktorfit.createBookApi()
    val clubApi: ClubApi = ktorfit.createClubApi()
    val aiParticipantApi: AiParticipantApi = ktorfit.createAiParticipantApi()
    val commentApi: CommentApi = ktorfit.createCommentApi()
    val publicRoomApi: PublicRoomApi = ktorfit.createPublicRoomApi()
    val readerApi: ReaderApi = ktorfit.createReaderApi()
    val surveyApi: SurveyApi = ktorfit.createSurveyApi()
}
