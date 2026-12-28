package com.nooralhakami.docreader.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        DocumentEntity::class,
        BookmarkEntity::class,
        CollectionEntity::class,
        DocumentCollectionCrossRef::class,
        WatchedFolderEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class ReaderDatabase : RoomDatabase() {
    abstract fun readerDao(): ReaderDao

    companion object {
        private const val DB_NAME = "docreader.db"

        fun create(context: Context): ReaderDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                ReaderDatabase::class.java,
                DB_NAME,
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
