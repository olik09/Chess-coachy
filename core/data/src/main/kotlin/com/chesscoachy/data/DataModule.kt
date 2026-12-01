package com.chesscoachy.data

import android.content.Context
import androidx.room.Room
import com.chesscoachy.data.db.CoachyDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): CoachyDatabase =
        Room.databaseBuilder(context, CoachyDatabase::class.java, "coachy.db").build()
}
