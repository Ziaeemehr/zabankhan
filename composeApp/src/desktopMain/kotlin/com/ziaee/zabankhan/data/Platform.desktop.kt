package com.ziaee.zabankhan.data

import androidx.room.Room

internal fun desktopDatabase(path: String = DesktopDirs.data.resolve(DB_NAME).absolutePath): AppDatabase =
    buildDatabase(Room.databaseBuilder<AppDatabase>(name = path))

internal fun desktopPrefsPath(): String = DesktopDirs.data.resolve(PREFS_FILE).absolutePath
