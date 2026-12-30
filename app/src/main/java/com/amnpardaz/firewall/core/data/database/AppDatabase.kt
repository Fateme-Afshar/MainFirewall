package com.amnpardaz.firewall.core.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.amnpardaz.firewall.features.managing_device_apps.data.database.dao.AppInformationDao
import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity

@Database(
    entities = [
        AppInformationEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters()
abstract class AppDatabase : RoomDatabase() {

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
