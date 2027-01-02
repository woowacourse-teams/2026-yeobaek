package com.yeobaek.data.api

import com.yeobaek.data.dto.CommentLikeResponse
import com.yeobaek.data.dto.CommentRequest
import com.yeobaek.data.dto.CommentResponse
import com.yeobaek.data.dto.CommentedSentencesResponse
import com.yeobaek.data.dto.CommentsResponse
import com.yeobaek.data.dto.NewCommentCountResponse
import de.jensklingenberg.ktorfit.Response
import de.jensklingenberg.ktorfit.http.Body
import de.jensklingenberg.ktorfit.http.DELETE
import de.jensklingenberg.ktorfit.http.GET
import de.jensklingenberg.ktorfit.http.Headers
import de.jensklingenberg.ktorfit.http.POST
import de.jensklingenberg.ktorfit.http.PUT
import de.jensklingenberg.ktorfit.http.Path
import de.jensklingenberg.ktorfit.http.Query

interface CommentApi {
    @POST("api/v2/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views")
    suspend fun getGroupComments(
        @Path("clubId") clubId: Long,
        @Path("sentenceId") sentenceId: Long,
    ): Response<CommentsResponse>

    @Headers("Content-Type: application/json")
    @POST("api/v2/clubs/{clubId}/sentences/{sentenceId}/comments")
    suspend fun createGroupComment(
        @Path("clubId") clubId: Long,
        @Path("sentenceId") sentenceId: Long,
        @Body request: CommentRequest,
    ): Response<CommentResponse>

    @GET("api/clubs/{clubId}/comments/{questionCommentId}/ai-reply")
    suspend fun getAiReply(
        @Path("clubId") clubId: Long,
        @Path("questionCommentId") questionCommentId: Long,
    ): Response<CommentResponse>

    @Headers("Content-Type: application/json")
    @PUT("api/comments/{commentId}")
    suspend fun updateComment(
        @Path("commentId") commentId: Long,
        @Body request: CommentRequest,
    ): Response<CommentResponse>

    @DELETE("api/comments/{commentId}")
    suspend fun deleteComment(
        @Path("commentId") commentId: Long,
    ): Response<Unit>

    @PUT("api/comments/{commentId}/likes")
    suspend fun likeComment(
        @Path("commentId") commentId: Long,
    ): Response<CommentLikeResponse>

    @DELETE("api/comments/{commentId}/likes")
    suspend fun likeCancelComment(
        @Path("commentId") commentId: Long,
    ): Response<CommentLikeResponse>

    @POST("api/comments/{commentId}/reports")
    suspend fun reportComment(
        @Path("commentId") commentId: Long,
    ): Response<Unit>

    @GET("api/v2/clubs/{clubId}/comments/new-count")
    suspend fun getGroupNewCommentCount(
        @Path("clubId") clubId: Long,
        @Query("currentPassageId") currentPassageId: Long,
    ): Response<NewCommentCountResponse>

    @GET("api/v3/clubs/{clubId}/commented-sentences")
    suspend fun getGroupCommentedSentences(
        @Path("clubId") clubId: Long,
        @Query("currentPassageId") currentPassageId: Long,
        @Query("filter") filter: String,
    ): Response<CommentedSentencesResponse>

    @POST("api/public-rooms/{publicRoomId}/sentences/{sentenceId}/comment-detail-views")
    suspend fun getPublicRoomComments(
        @Path("publicRoomId") publicRoomId: Long,
        @Path("sentenceId") sentenceId: Long,
    ): Response<CommentsResponse>

    @Headers("Content-Type: application/json")
    @POST("api/public-rooms/{publicRoomId}/sentences/{sentenceId}/comments")
    suspend fun createPublicRoomComment(
        @Path("publicRoomId") publicRoomId: Long,
        @Path("sentenceId") sentenceId: Long,
        @Body request: CommentRequest,
    ): Response<CommentResponse>

    @GET("api/public-rooms/{publicRoomId}/comments/new-count")
    suspend fun getPublicRoomNewCommentCount(
        @Path("publicRoomId") publicRoomId: Long,
        @Query("currentPassageId") currentPassageId: Long,
    ): Response<NewCommentCountResponse>

    @GET("api/v2/public-rooms/{publicRoomId}/commented-sentences")
    suspend fun getPublicRoomCommentedSentences(
        @Path("publicRoomId") publicRoomId: Long,
        @Query("currentPassageId") currentPassageId: Long,
        @Query("filter") filter: String,
    ): Response<CommentedSentencesResponse>
}
