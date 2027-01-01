package com.example.data.local

import kotlinx.coroutines.flow.Flow

class ConversionRepository(private val dao: ConversionDao) {
    val history: Flow<List<ConversionRecord>> = dao.observeAll()

    suspend fun recordConversion(record: ConversionRecord): Long = dao.insert(record)

    suspend fun deleteRecord(id: Long) = dao.deleteById(id)

    suspend fun clearHistory() = dao.clearAll()
}
