package com.ziaee.zabankhan.backup

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SignInCard(busy: Boolean, failed: Boolean, onSignIn: () -> Unit, onLater: () -> Unit) {
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(Icons.Default.Cloud, null, Modifier.padding(8.dp).size(18.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Text(stringResource(Res.string.signin_card_title), style = MaterialTheme.typography.titleSmall)
            }
            Text(stringResource(Res.string.signin_card_body), style = MaterialTheme.typography.bodyMedium)
            if (failed) {
                Text(stringResource(Res.string.signin_card_error),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSignIn, enabled = !busy) {
                    Text(stringResource(Res.string.signin_button))
                }
                TextButton(onClick = onLater, enabled = !busy) {
                    Text(stringResource(Res.string.signin_later))
                }
            }
        }
    }
}
