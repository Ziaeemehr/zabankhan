package com.ziaee.zabankhan.feedback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

private const val INVITATION_AFTER_DAYS = 3
private val useDaysKey = stringSetPreferencesKey("feedback_use_days")
private val inviteDateKey = stringPreferencesKey("feedback_invite_date")
private val dismissedKey = booleanPreferencesKey("feedback_invite_dismissed")

internal class FeedbackPromptPrefs(private val store: DataStore<Preferences>) {
    fun showOn(day: LocalDate): Flow<Boolean> = store.data.map { prefs ->
        prefs[dismissedKey] != true && prefs[inviteDateKey] == day.toString()
    }.distinctUntilChanged()

    suspend fun recordHomeVisit(day: LocalDate) = updatePrompt {
        store.edit { prefs ->
            if (prefs[dismissedKey] == true || prefs[inviteDateKey] != null) return@edit
            val days = prefs[useDaysKey].orEmpty() + day.toString()
            if (days.size >= INVITATION_AFTER_DAYS) {
                prefs[inviteDateKey] = day.toString()
                prefs.remove(useDaysKey)
            } else {
                prefs[useDaysKey] = days
            }
        }
    }

    suspend fun dismiss() = updatePrompt {
        store.edit { prefs ->
            prefs[dismissedKey] = true
            prefs.remove(useDaysKey)
            prefs.remove(inviteDateKey)
        }
    }

    private suspend fun updatePrompt(action: suspend () -> Unit) {
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Feedback remains accessible if the invitation state cannot be saved.
        }
    }
}
