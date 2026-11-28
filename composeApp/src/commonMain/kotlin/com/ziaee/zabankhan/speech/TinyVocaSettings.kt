package com.ziaee.zabankhan.speech

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.tinyvoca.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class, ExperimentalResourceApi::class)
@Composable
fun TinyVocaSettings(container:AppContainer, language:LanguageSpec) {
    val manager=remember { TinyVocaModelManager() }; val scope= rememberCoroutineScope(); var installed by remember { mutableStateOf(manager.isInstalled()) }; var loading by remember { mutableStateOf(false) }; var amount by remember { mutableFloatStateOf(0f) }; var message by remember { mutableStateOf<String?>(null) }; var preview by remember { mutableStateOf<AudioPlayer?>(null) }
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.tinyvoca_description),style=MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            listOf("f.m4a" to Res.string.tinyvoca_preview_woman,"m.m4a" to Res.string.tinyvoca_preview_man).forEach { (file,label) ->
                OutlinedButton(onClick={ scope.launch { runCatching { preview?.stop(); val player=createAudioPlayer(); preview=player; val bytes=Res.readBytes("files/tinyvoca/$file"); val dest="${AppFiles.cacheDir}/tinyvoca-preview-$file".toPath(); FileSystem.SYSTEM.createDirectories(requireNotNull(dest.parent)); FileSystem.SYSTEM.write(dest){write(bytes)}; player.play(dest.toString()) }.onFailure { message=it.message } } }) { Text(stringResource(label)) }
            }
        }
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            FilterChip(selected=false,onClick={ if(loading)return@FilterChip; loading=true; message=null; scope.launch { runCatching { if(installed) withContext(Dispatchers.IO) { manager.delete() } else withContext(Dispatchers.IO) { manager.download(container.http) { amount=it } }; installed=manager.isInstalled() }.onFailure { message=it.message }; loading=false } },label={ Text(stringResource(if(installed) Res.string.tinyvoca_delete_model else Res.string.tinyvoca_download_model)) },enabled=!loading)
            Text(stringResource(Res.string.tinyvoca_model_size),modifier=Modifier.padding(10.dp))
        }
        if(loading) LinearProgressIndicator(progress={amount},modifier=Modifier.fillMaxWidth())
        if(installed) {
            Text(stringResource(Res.string.tinyvoca_voice_label),style=MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                val current=container.settings.settings.collectAsState(initial=com.ziaee.zabankhan.data.AppSettings()).value.ttsVoices["tinyvoca"] ?: "0"
                listOf("0" to Res.string.tinyvoca_woman,"1" to Res.string.tinyvoca_man).forEach { (id,label)->FilterChip(selected=current==id,onClick={scope.launch { container.settings.setTtsVoice("tinyvoca",id) }},label={Text(stringResource(label))}) }
            }
        }
        message?.let { Text(it,color=MaterialTheme.colorScheme.error) }
    }
    DisposableEffect(Unit) { onDispose { preview?.stop() } }
}
