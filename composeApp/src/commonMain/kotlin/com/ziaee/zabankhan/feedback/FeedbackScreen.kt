package com.ziaee.zabankhan.feedback

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.backup.appVersion
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private enum class FeedbackCategory(val code: String, val label: StringResource) {
    Bug("bug", Res.string.feedback_bug),
    Suggestion("suggestion", Res.string.feedback_suggestion),
    Criticism("criticism", Res.string.feedback_criticism),
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class,
    ExperimentalUuidApi::class)
@Composable
internal fun FeedbackScreen(client: FeedbackClient, onBack: () -> Unit) {
    var categoryName by rememberSaveable { mutableStateOf(FeedbackCategory.Bug.name) }
    var message by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var requestId by rememberSaveable { mutableStateOf<String?>(null) }
    var sent by rememberSaveable { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<FeedbackResult?>(null) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val category = FeedbackCategory.valueOf(categoryName)
    val trimmedEmail = email.trim()
    val trimmedMessage = message.trim()
    val validEmail = isValidFeedbackEmail(trimmedEmail)
    val messageTooLong = trimmedMessage.length > FEEDBACK_MESSAGE_LIMIT

    BackHandler { if (!sending) onBack() }
    Scaffold(topBar = {
        EditorialTopAppBar(
            title = stringResource(Res.string.feedback_title),
            back = onBack.takeUnless { sending },
            backLabel = stringResource(Res.string.accessibility_back),
            windowInsets = TopAppBarDefaults.windowInsets,
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sent) {
                Text(
                    stringResource(Res.string.feedback_sent),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleMedium,
                )
                Button(onClick = onBack) { Text(stringResource(Res.string.feedback_done)) }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FeedbackCategory.entries.forEach { option ->
                        FilterChip(
                            selected = option == category,
                            onClick = {
                                if (option != category) {
                                    categoryName = option.name
                                    requestId = null
                                    result = null
                                }
                            },
                            label = { Text(stringResource(option.label)) },
                            enabled = !sending,
                        )
                    }
                }
                OutlinedTextField(
                    value = message,
                    onValueChange = {
                        message = it
                        requestId = null
                        result = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.feedback_message)) },
                    placeholder = {
                        if (category == FeedbackCategory.Bug) Text(stringResource(Res.string.feedback_bug_hint))
                    },
                    minLines = 4,
                    maxLines = 8,
                    textStyle = contentStyle(message),
                    isError = messageTooLong,
                    supportingText = if (messageTooLong) {
                        { Text(stringResource(Res.string.feedback_message_limit, FEEDBACK_MESSAGE_LIMIT)) }
                    } else null,
                    enabled = !sending,
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        requestId = null
                        result = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(Res.string.feedback_email_optional)) },
                    textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    isError = !validEmail,
                    supportingText = {
                        Text(stringResource(if (validEmail) Res.string.feedback_email_help else Res.string.feedback_email_invalid))
                    },
                    enabled = !sending,
                )
                Text(
                    stringResource(Res.string.feedback_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                result?.let { failure ->
                    Text(
                        stringResource(if (failure == FeedbackResult.RateLimited) Res.string.feedback_rate_limited else Res.string.feedback_failed),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !sending && trimmedMessage.isNotEmpty() && !messageTooLong && validEmail,
                    onClick = {
                        if (sending) return@Button
                        focusManager.clearFocus()
                        val id = requestId ?: Uuid.random().toString().also { requestId = it }
                        val report = FeedbackReport(id, category.code, trimmedMessage, appVersion(), trimmedEmail.ifEmpty { null })
                        sending = true
                        result = null
                        scope.launch {
                            try {
                                when (val response = client.send(report)) {
                                    FeedbackResult.Sent -> {
                                        sent = true
                                        message = ""
                                        email = ""
                                        requestId = null
                                    }
                                    else -> result = response
                                }
                            } finally {
                                sending = false
                            }
                        }
                    },
                ) { Text(stringResource(if (sending) Res.string.feedback_sending else Res.string.feedback_send)) }
            }
        }
    }
}
