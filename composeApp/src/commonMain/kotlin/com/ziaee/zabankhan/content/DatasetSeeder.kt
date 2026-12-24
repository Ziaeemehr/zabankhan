package com.ziaee.zabankhan.content

import com.ziaee.zabankhan.data.AppDatabase
import com.ziaee.zabankhan.translate.KeyValueCache
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Crash-resumable first-use seeding for bundled legacy starters and starter-flagged remote packs. */
object DatasetSeeder {
    private val mutex = Mutex()

    suspend fun seedIfNeeded(repository: DatasetRepository, db: AppDatabase, cache: KeyValueCache,
        beforeFreshCheck: suspend () -> Unit = {}) = mutex.withLock {
        db.vocab().removeEmptyOrphanedDatasetLessons()
        repository.renameLegacyDecks()
        val language = repository.language.code
        val versionKey = "dataset:$language:seeded_version"
        val pendingKey = "dataset:$language:seed_pending"
        val pending = cache.get(pendingKey) == "true"
        val manifest = repository.loadManifest()
        repository.organizeInstalledDecks(manifest)
        if (cache.get(versionKey)?.toIntOrNull() == manifest.version && !pending) return@withLock
        if (manifest.version == 0) return@withLock
        suspend fun empty() = db.texts().observeAll(language).first().isEmpty() && db.vocab().observeLists(language).first().isEmpty()
        var fresh = empty()
        // Just signed in: restored decks must arrive before starters are installed, or both copies stay.
        if (fresh) { beforeFreshCheck(); fresh = empty() }
        if (pending || fresh) {
            cache.put(pendingKey, "true")
            repository.installStarter(manifest)
        }
        cache.put(versionKey, manifest.version.toString())
        cache.put(pendingKey, "false")
    }
}
