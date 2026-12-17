package com.fourat.masar.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.WorkoutSource

class Converters {
    @TypeConverter fun sportToString(s: Sport) = s.name

    @TypeConverter fun stringToSport(s: String) = Sport.valueOf(s)

    @TypeConverter fun sourceToString(s: WorkoutSource) = s.name

    @TypeConverter fun stringToSource(s: String) = WorkoutSource.valueOf(s)
}

@Database(
    entities = [WorkoutEntity::class, TrackPointEntity::class, ActiveSessionEntity::class, PersonalRecordEntity::class, ChallengeEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class MasarDatabase : RoomDatabase() {
    abstract fun workouts(): WorkoutDao
    abstract fun points(): TrackPointDao
    abstract fun activeSession(): ActiveSessionDao
    abstract fun records(): RecordDao
    abstract fun challenges(): ChallengeDao
}
