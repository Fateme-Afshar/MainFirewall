package com.amnpardaz.firewall.core.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.amnpardaz.firewall.core.data.database.converter.DateConverter
import com.amnpardaz.firewall.core.data.database.converter.StringListConverter
import com.amnpardaz.firewall.core.data.database.dao.BlockedIpDao
import com.amnpardaz.firewall.core.data.database.dao.PacketLogDao
import com.amnpardaz.firewall.core.data.database.entity.AppRuleEntity
import com.amnpardaz.firewall.core.data.database.entity.BlockedIpEntity
import com.amnpardaz.firewall.core.data.database.entity.PacketLogEntity
import com.amnpardaz.firewall.features.managing_device_apps.data.database.dao.AppInformationDao
import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity

@Database(
    entities = [
        BlockedIpEntity::class,
        AppRuleEntity::class,
        PacketLogEntity::class,
        AppInformationEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(DateConverter::class, StringListConverter::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun blockedIpDao(): BlockedIpDao
    abstract fun packetLogDao(): PacketLogDao
    abstract fun appInformationDao(): AppInformationDao

    companion object {
        private const val DATABASE_NAME = "firewall_database.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
