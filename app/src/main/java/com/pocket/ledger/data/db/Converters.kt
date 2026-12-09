package com.pocket.ledger.data.db

import androidx.room.TypeConverter
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType

class Converters {
    @TypeConverter
    fun fromTxType(value: TxType): String = value.name

    @TypeConverter
    fun toTxType(value: String): TxType = runCatching { TxType.valueOf(value) }.getOrDefault(TxType.EXPENSE)

    @TypeConverter
    fun fromTxStatus(value: TxStatus): String = value.name

    @TypeConverter
    fun toTxStatus(value: String): TxStatus = runCatching { TxStatus.valueOf(value) }.getOrDefault(TxStatus.NORMAL)

    @TypeConverter
    fun fromTxSource(value: TxSource): String = value.name

    @TypeConverter
    fun toTxSource(value: String): TxSource = runCatching { TxSource.valueOf(value) }.getOrDefault(TxSource.MANUAL)
}
