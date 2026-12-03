package com.domenota.arcanum.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [MediaEntity::class, CategoryEntity::class, TagEntity::class, MediaTagEntity::class],
    version = 1, exportSchema = true)
abstract class CatalogDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun organizationDao(): OrganizationDao

    companion object {
        fun open(context: Context): CatalogDatabase =
            Room.databaseBuilder(context.applicationContext, CatalogDatabase::class.java, "arcanum-catalog.db")
                .build() // Never add fallbackToDestructiveMigration: user data must survive upgrades.
    }
}
