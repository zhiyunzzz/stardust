package com.stardust.app.data.repository

import com.stardust.app.data.local.StardustDatabase
import com.stardust.app.data.local.entity.FocusSessionEntity
import kotlinx.coroutines.flow.Flow

/** Persistence for completed / in-progress focus sessions. */
class FocusRepository(private val db: StardustDatabase) {
    private val focusSessionDao = db.focusSessionDao()

    fun observeAll(): Flow<List<FocusSessionEntity>> = focusSessionDao.observeAll()

    suspend fun getAll(): List<FocusSessionEntity> = focusSessionDao.getAll()

    suspend fun getById(id: String): FocusSessionEntity? = focusSessionDao.getById(id)

    suspend fun insert(session: FocusSessionEntity) = focusSessionDao.insert(session)
}
