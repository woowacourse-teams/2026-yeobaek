package com.yeobaek.data.repositoryImpl.remote

import com.yeobaek.core.network.requestApi
import com.yeobaek.core.network.requestApiBody
import com.yeobaek.data.api.PublicRoomApi
import com.yeobaek.data.dto.UpdatePassageRequest
import com.yeobaek.data.dto.toModel
import com.yeobaek.data.model.MyProgressModel
import com.yeobaek.data.model.PassagesModel
import com.yeobaek.data.model.PublicRoomDetailModel
import com.yeobaek.data.model.PublicRoomModel
import com.yeobaek.data.model.PublicRoomSort
import com.yeobaek.data.model.VisitedPublicRoomModel
import com.yeobaek.data.repository.PublicRoomRepository

class PublicRoomRepositoryImpl(
    private val publicRoomApi: PublicRoomApi,
) : PublicRoomRepository {
    override suspend fun getPublicRooms(sort: PublicRoomSort?): List<PublicRoomModel> =
        requestApiBody { publicRoomApi.getPublicRooms() }.toModel()

    override suspend fun getVisitedPublicRooms(): List<VisitedPublicRoomModel> =
        requestApiBody { publicRoomApi.getVisitedPublicRooms() }.toModel()

    override suspend fun getPublicRoomDetail(publicRoomId: Long): PublicRoomDetailModel =
        requestApiBody { publicRoomApi.getPublicRoomDetail(publicRoomId) }.toModel()

    override suspend fun visitPublicRoom(publicRoomId: Long) {
        requestApi { publicRoomApi.visitPublicRoom(publicRoomId) }
    }

    override suspend fun getPassages(publicRoomId: Long, from: Int, to: Int): PassagesModel =
        requestApiBody { publicRoomApi.getPassages(publicRoomId, from, to) }.toModel()

    override suspend fun updatePassage(publicRoomId: Long, passageId: Long): MyProgressModel =
        requestApiBody {
            publicRoomApi.updatePassage(publicRoomId, UpdatePassageRequest(passageId = passageId))
        }.toModel()
}
