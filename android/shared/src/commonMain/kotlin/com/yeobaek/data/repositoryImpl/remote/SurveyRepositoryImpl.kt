package com.yeobaek.data.repositoryImpl.remote

import com.yeobaek.core.network.requestApiBody
import com.yeobaek.data.api.SurveyApi
import com.yeobaek.data.repository.SurveyRepository

class SurveyRepositoryImpl(
    private val surveyApi: SurveyApi,
) : SurveyRepository {
    override suspend fun isSurveyRequired(): Boolean =
        requestApiBody { surveyApi.getSurveyRequirement() }.surveyRequired
}
