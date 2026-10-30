package com.patreek.drivedash.home.carplay.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [GridSlotEntity::class], version = 1, exportSchema = false)
abstract class GridDatabase : RoomDatabase() {
    abstract fun gridSlotDao(): GridSlotDao

    companion object {
        @Volatile private var instance: GridDatabase? = null

        fun getInstance(context: Context): GridDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GridDatabase::class.java,
                    "grid_config.db"
                ).build().also { instance = it }
            }
    }
}
