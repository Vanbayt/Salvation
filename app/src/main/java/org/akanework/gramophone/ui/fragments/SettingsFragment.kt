package org.akanework.gramophone.ui.fragments

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.akanework.gramophone.ui.components.motion.expressivePressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import org.akanework.gramophone.BuildConfig
import org.akanework.gramophone.ui.MainActivity
import java.io.File
import org.akanework.gramophone.ui.components.AnimatedListItem
import org.akanework.gramophone.ui.components.ProvideInitialEntranceScope
import org.akanework.gramophone.ui.components.motion.ExpressiveTextButton
import androidx.preference.PreferenceManager

class SettingsFragment : BaseFragment(true) {

    // 🔥 Прячем Compose-навбар и плеер через стейт MainActivity
    override fun onStart() {
        super.onStart()
        (requireActivity() as MainActivity).isGlobalUiVisible = false
    }

    // 🔥 Возвращаем их при закрытии настроек
    override fun onStop() {
        super.onStop()
        (requireActivity() as MainActivity).isGlobalUiVisible = true
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(viewLifecycleOwner))
            setBackgroundColor(android.graphics.Color.TRANSPARENT)

            setContent {
                org.akanework.gramophone.ui.theme.AppTheme {
                    SettingsScreen(
                        onBackClick = { requireActivity().onBackPressed() }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var logsText by remember { mutableStateOf("") }

    // --- ПРОФИЛЬ ---
    val authPrefs = context.getSharedPreferences("auth_prefs", Context.MODE_PRIVATE)
    val username = authPrefs.getString("username", "Гость") ?: "Гость"

    // --- ПОДКЛЮЧАЕМСЯ К ГЛОБАЛЬНЫМ НАСТРОЙКАМ ПЛЕЕРА ---
    val defaultPrefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }

    // ReplayGain (В сервисе "0" = выкл, "3" = smart-режим, включён по умолчанию)
    var isReplayGainEnabled by remember {
        mutableStateOf(defaultPrefs.getString("rg_mode", "3") != "0")
    }

    // Плавные переходы (Crossfade, 0 = выкл, 2..12 сек, default 4)
    var crossfadeSec by remember {
        mutableIntStateOf(
            defaultPrefs.getInt(
                org.akanework.gramophone.logic.utils.SmartTransitionController.PREF_CROSSFADE_SEC,
                org.akanework.gramophone.logic.utils.SmartTransitionController.DEFAULT_CROSSFADE_SEC
            ).coerceIn(0, 12)
        )
    }

    // Подгонка темпа (Auto-Mix BPM ±6% без искажения тональности)
    var isAutoMixBpmEnabled by remember {
        mutableStateOf(
            defaultPrefs.getBoolean(
                org.akanework.gramophone.logic.utils.SmartTransitionController.PREF_AUTOMIX_BPM,
                true
            )
        )
    }

    // Пропуск тишины
    var isSkipSilenceEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("skip_silence", false))
    }

    // Монозвук (Создадим новый ключ)
    var isMonoAudioEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("mono_audio", false))
    }

    // Авто-старт (Создадим новый ключ)
    var isResumeAfterCallEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("resume_after_call", true))
    }

    // Автоперевод текста песен
    var isLyricsAutoTranslateEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("lyrics_auto_translate", true))
    }

    // Режим караоке (синхронизация и автоскролл)
    var isKaraokeModeEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("lyrics_karaoke_mode", true))
    }

    // Подсветка активной строки
    var isHighlightActiveLineEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("lyrics_highlight_active_line", true))
    }

    // Динамический цвет фона под обложку трека
    var isDynamicCoverColorEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("dynamic_cover_color", true))
    }

    var isPureDarkEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("pureDark", false))
    }
    var currentThemeMode by remember {
        mutableStateOf(defaultPrefs.getString("theme_mode", "0") ?: "0")
    }
    var showThemeDialog by remember { mutableStateOf(false) }

    // --- ОФФЛАЙН РЕЖИМ И ПАМЯТЬ ---
    var isOfflineOnlyModeEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("offline_only_mode", false))
    }
    var offlineDownloadsSize by remember { mutableStateOf("0 Б") }
    var offlineTracksCount by remember { mutableIntStateOf(0) }

    // --- КЭШ ---
    var imageCacheSize by remember { mutableStateOf("Вычисление...") }
    var dataCacheSize by remember { mutableStateOf("Вычисление...") }

    fun calculateCacheSizes() {
        coroutineScope.launch(Dispatchers.IO) {
            val coilCacheDir = File(context.cacheDir, "image_cache")
            val imgSize = if (coilCacheDir.exists()) getDirSize(coilCacheDir) else 0L

            val filesDir = context.filesDir
            val dataSize = if (filesDir.exists()) getDirSize(filesDir) else 0L

            val downloadsDir = File(context.filesDir, "salvation_downloads")
            val dlSize = if (downloadsDir.exists()) getDirSize(downloadsDir) else 0L
            val dbTracksCount = org.akanework.gramophone.logic.offline.OfflineMusicDatabase.getInstance(context).getAllDownloadedTrackIds().size

            withContext(Dispatchers.Main) {
                imageCacheSize = formatSize(imgSize)
                dataCacheSize = formatSize(dataSize)
                offlineDownloadsSize = formatSize(dlSize)
                offlineTracksCount = dbTracksCount
            }
        }
    }

    LaunchedEffect(Unit) { calculateCacheSizes() }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                org.akanework.gramophone.ui.components.motion.ExpressiveFilledTonalIconButton(
                    onClick = onBackClick,
                    restingCorner = 22.dp,
                    pressedCorner = 12.dp,
                    pressedScale = 1.08f,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Назад",
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = "Настройки",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.8).sp,
                        fontSize = 32.sp
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        ProvideInitialEntranceScope {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 120.dp, top = 8.dp)
        ) {
            // 1. ПРОФИЛЬ
            item(key = "settings_profile") {
                AnimatedListItem(index = 0, saveKey = "settings_profile") {
                    ProfileCard(
                        username = username, // 🔥 Теперь тут реальный логин
                        onClick = { Toast.makeText(context, "Раздел профиля в разработке", Toast.LENGTH_SHORT).show() }
                    )
                }
            }

            // 2. КАСТОМИЗАЦИЯ
            item(key = "settings_customization") {
                AnimatedListItem(index = 1, saveKey = "settings_customization") {
                    SettingsGroupCard(title = "Кастомизация") {
                        val themeSubtitle = when {
                            currentThemeMode == "3" || (currentThemeMode == "1" && isPureDarkEnabled) -> "Тёмная (OLED Pure Black)"
                            currentThemeMode == "1" -> "Тёмная"
                            currentThemeMode == "2" -> "Светлая"
                            else -> "Системная"
                        }
                        SettingsRow(
                            icon = Icons.Rounded.DarkMode,
                            title = "Тема оформления",
                            subtitle = themeSubtitle,
                            onClick = { showThemeDialog = true }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Palette,
                            title = "Динамический цвет фона",
                            subtitle = "Цвет фона мини-плеера и плеера подстраивается под обложку",
                            checked = isDynamicCoverColorEnabled,
                            onCheckedChange = { isChecked ->
                                isDynamicCoverColorEnabled = isChecked
                                defaultPrefs.edit().putBoolean("dynamic_cover_color", isChecked).apply()
                            }
                        )
                    }
                }
            }

            // 3. ВОСПРОИЗВЕДЕНИЕ
            item(key = "settings_playback") {
                AnimatedListItem(index = 2, saveKey = "settings_playback") {
                    SettingsGroupCard(title = "Воспроизведение") {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = "Выравнивание громкости",
                            subtitle = "Replay Gain (единый уровень -14 dBFS с мягким лимитером)",
                            checked = isReplayGainEnabled,
                            onCheckedChange = { isChecked ->
                                isReplayGainEnabled = isChecked
                                // 🔥 Пишем в настройки, сервис сам подхватит!
                                defaultPrefs.edit().putString("rg_mode", if (isChecked) "3" else "0").apply()
                            }
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Waves,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Плавные переходы (Crossfade)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Equal-power кроссфейд, альбомы остаются gapless",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (crossfadeSec == 0) "Выкл" else "$crossfadeSec сек",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = crossfadeSec.toFloat(),
                                onValueChange = { raw ->
                                    val snapped = raw.toInt().let { if (it == 1) 0 else it.coerceIn(0, 12) }
                                    crossfadeSec = snapped
                                },
                                onValueChangeFinished = {
                                    defaultPrefs.edit().putInt(
                                        org.akanework.gramophone.logic.utils.SmartTransitionController.PREF_CROSSFADE_SEC,
                                        crossfadeSec
                                    ).apply()
                                },
                                valueRange = 0f..12f,
                                steps = 11,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 40.dp, top = 4.dp)
                            )
                        }
                        if (crossfadeSec > 0) {
                            SettingsSwitchRow(
                                icon = Icons.Rounded.Speed,
                                title = "Подгонка темпа (Auto-Mix BPM)",
                                subtitle = "Плавная подгонка темпа (±6%) без искажения тональности",
                                checked = isAutoMixBpmEnabled,
                                onCheckedChange = { isChecked ->
                                    isAutoMixBpmEnabled = isChecked
                                    defaultPrefs.edit().putBoolean(
                                        org.akanework.gramophone.logic.utils.SmartTransitionController.PREF_AUTOMIX_BPM,
                                        isChecked
                                    ).apply()
                                }
                            )
                        }
                        SettingsSwitchRow(
                            icon = Icons.Rounded.FastForward,
                            title = "Пропуск тишины",
                            subtitle = "Обрезать длинные тихие паузы в начале и конце треков",
                            checked = isSkipSilenceEnabled,
                            onCheckedChange = { isChecked ->
                                isSkipSilenceEnabled = isChecked
                                defaultPrefs.edit().putBoolean("skip_silence", isChecked).apply()
                            }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Speaker,
                            title = "Монозвук",
                            subtitle = "Объединить аудиоканалы в один",
                            checked = isMonoAudioEnabled,
                            onCheckedChange = { isChecked ->
                                isMonoAudioEnabled = isChecked
                                defaultPrefs.edit().putBoolean("mono_audio", isChecked).apply()
                                Toast.makeText(context, "Требуется перезапуск трека", Toast.LENGTH_SHORT).show()
                            }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.PhoneCallback,
                            title = "Авто-старт после звонка",
                            subtitle = "Продолжить воспроизведение автоматически",
                            checked = isResumeAfterCallEnabled,
                            onCheckedChange = { isChecked ->
                                isResumeAfterCallEnabled = isChecked
                                defaultPrefs.edit().putBoolean("resume_after_call", isChecked).apply()
                            }
                        )
                        SettingsRow(
                            icon = Icons.Rounded.Tune,
                            title = "Эквалайзер",
                            subtitle = "Системные настройки звука",
                            onClick = {
                                val player = (context as? org.akanework.gramophone.ui.MainActivity)?.getPlayer()
                                val sessionId = player?.audioSessionId ?: 0

                                val intent = android.content.Intent(android.media.audiofx.AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                    putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                                    putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                                    putExtra(android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC)
                                }

                                try {
                                    context.startActivity(intent)
                                } catch (e: android.content.ActivityNotFoundException) {
                                    Toast.makeText(context, "На вашем устройстве нет системного эквалайзера", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        SettingsRow(
                            icon = Icons.Rounded.Timer,
                            title = "Таймер сна",
                            subtitle = "Остановить музыку через время",
                            onClick = { showSleepTimerDialog = true }
                        )
                    }
                }
            }

            // 4. ТЕКСТ ПЕСЕН
            item(key = "settings_lyrics") {
                AnimatedListItem(index = 3, saveKey = "settings_lyrics") {
                    SettingsGroupCard(title = "Текст песен") {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.QueueMusic,
                            title = "Режим караоке",
                            subtitle = "Синхронизация по времени и автопрокрутка текста",
                            checked = isKaraokeModeEnabled,
                            onCheckedChange = { isChecked ->
                                isKaraokeModeEnabled = isChecked
                                defaultPrefs.edit().putBoolean("lyrics_karaoke_mode", isChecked).apply()
                            }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Lightbulb,
                            title = "Подсветка играющей строки",
                            subtitle = "Выделять активную строку ярким акцентным цветом",
                            checked = isHighlightActiveLineEnabled,
                            onCheckedChange = { isChecked ->
                                isHighlightActiveLineEnabled = isChecked
                                defaultPrefs.edit().putBoolean("lyrics_highlight_active_line", isChecked).apply()
                            }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Translate,
                            title = "Автоперевод текста песен",
                            subtitle = "Отображать перевод под оригинальными строками (при наличии)",
                            checked = isLyricsAutoTranslateEnabled,
                            onCheckedChange = { isChecked ->
                                isLyricsAutoTranslateEnabled = isChecked
                                defaultPrefs.edit().putBoolean("lyrics_auto_translate", isChecked).apply()
                            }
                        )
                    }
                }
            }

            // 5. ОФФЛАЙН МУЗЫКА
            item(key = "settings_offline") {
                AnimatedListItem(index = 4, saveKey = "settings_offline") {
                    SettingsGroupCard(title = "Оффлайн музыка") {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.DownloadDone,
                            title = "Режим «Только оффлайн»",
                            subtitle = "Воспроизводить только скачанные треки без обращения к сети",
                            checked = isOfflineOnlyModeEnabled,
                            onCheckedChange = { isChecked ->
                                isOfflineOnlyModeEnabled = isChecked
                                defaultPrefs.edit().putBoolean("offline_only_mode", isChecked).apply()
                                Toast.makeText(
                                    context,
                                    if (isChecked) "Включен режим только оффлайн" else "Оффлайн режим выключен",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                        SettingsRow(
                            icon = Icons.Rounded.Storage,
                            title = "Скачанные треки",
                            subtitle = "$offlineTracksCount треков на устройстве • Занято: $offlineDownloadsSize",
                            onClick = {}
                        )
                        SettingsRow(
                            icon = Icons.Rounded.DeleteSweep,
                            title = "Удалить все скачанные треки",
                            subtitle = "Очистить память от оффлайн музыки",
                            onClick = {
                                coroutineScope.launch(Dispatchers.IO) {
                                    val downloadsDir = File(context.filesDir, "salvation_downloads")
                                    downloadsDir.deleteRecursively()
                                    val allIds = org.akanework.gramophone.logic.offline.OfflineMusicDatabase.getInstance(context).getAllDownloadedTrackIds()
                                    allIds.forEach { id ->
                                        org.akanework.gramophone.logic.offline.OfflineMusicDatabase.getInstance(context).removeTrack(id)
                                    }
                                    org.akanework.gramophone.logic.offline.OfflineStateManager.clearAll()
                                    org.akanework.gramophone.logic.offline.OfflineDownloadManager.refreshStorageStats(context)
                                    calculateCacheSizes()
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(context, "Все скачанные треки удалены", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        )
                    }
                }
            }

            // 6. ДАННЫЕ И КЭШ
            item(key = "settings_cache") {
                AnimatedListItem(index = 5, saveKey = "settings_cache") {
                    SettingsGroupCard(title = "Данные и кэш") {
                        SettingsRow(
                            icon = Icons.Rounded.Image,
                            title = "Очистить кэш изображений",
                            subtitle = "Занято: $imageCacheSize",
                            onClick = {
                                coroutineScope.launch(Dispatchers.IO) {
                                    context.cacheDir.deleteRecursively()
                                    calculateCacheSizes()
                                    withContext(Dispatchers.Main) { Toast.makeText(context, "Кэш картинок очищен", Toast.LENGTH_SHORT).show() }
                                }
                            }
                        )
                        SettingsRow(
                            icon = Icons.Rounded.LibraryMusic,
                            title = "Очистить медиатеку",
                            subtitle = "Сохраненные JSON. Занято: $dataCacheSize",
                            onClick = {
                                coroutineScope.launch(Dispatchers.IO) {
                                    context.filesDir.listFiles()?.forEach { if (it.name.endsWith(".json")) it.delete() }
                                    calculateCacheSizes()
                                    withContext(Dispatchers.Main) { Toast.makeText(context, "Локальная база сброшена", Toast.LENGTH_SHORT).show() }
                                }
                            }
                        )
                    }
                }
            }

            // 5. ОТЛАДКА И ЛОГИ
            item(key = "settings_logs") {
                AnimatedListItem(index = 5, saveKey = "settings_logs") {
                    SettingsGroupCard(title = "Отладка и логи") {
                        SettingsRow(
                            icon = Icons.Rounded.BugReport,
                            title = "Логи и диагностика",
                            subtitle = "Просмотр и копирование логов воспроизведения",
                            onClick = {
                                org.akanework.gramophone.logic.utils.PlaybackLogger.init(context)
                                logsText = org.akanework.gramophone.logic.utils.PlaybackLogger.getLogs()
                                showDiagnosticsDialog = true
                            }
                        )
                    }
                }
            }

            // 6. О ПРИЛОЖЕНИИ
            item(key = "settings_about") {
                AnimatedListItem(index = 6, saveKey = "settings_about") {
                    SettingsGroupCard(title = "О приложении") {
                        SettingsRow(
                            icon = Icons.Rounded.Info,
                            title = "Salvation Music",
                            subtitle = "[BETA] v.${BuildConfig.VERSION_NAME}",
                            onClick = { Toast.makeText(context, "Вы используете новейшую версию", Toast.LENGTH_SHORT).show() }
                        )
                        // 🔥 КНОПКА ВЫХОДА ИЗ АККАУНТА
                        SettingsRow(
                            icon = Icons.Rounded.Logout,
                            title = "Выйти из аккаунта",
                            onClick = {
                                // Стираем токен и логин, перезапускаем приложение
                                authPrefs.edit().clear().apply()
                                org.akanework.gramophone.logic.api.AuthManager.clearToken(context)

                                val intent = android.content.Intent(context, org.akanework.gramophone.ui.LoginActivity::class.java)
                                intent.flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                                context.startActivity(intent)
                            }
                        )
                    }
                }
            }
        }
        }
    }

    // 🔥 ДИАЛОГ ТАЙМЕРА СНА
    if (showSleepTimerDialog) {
        AlertDialog(
            onDismissRequest = { showSleepTimerDialog = false },
            title = { Text("Таймер сна", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    val options = listOf(15, 30, 45, 60)
                    options.forEach { minutes ->
                        ExpressiveTextButton(
                            onClick = {
                                showSleepTimerDialog = false
                                val player = (context as? org.akanework.gramophone.ui.MainActivity)?.getPlayer()
                                org.akanework.gramophone.logic.SleepTimerManager.startTimer(minutes, player) {
                                    Toast.makeText(context, "Время вышло, музыка остановлена", Toast.LENGTH_SHORT).show()
                                }
                                Toast.makeText(context, "Музыка остановится через $minutes мин.", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("$minutes минут", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            },
            confirmButton = {
                ExpressiveTextButton(onClick = { showSleepTimerDialog = false }) { Text("Отмена") }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }

    // 🔥 ДИАЛОГ ЛОГОВ И ДИАГНОСТИКИ
    if (showDiagnosticsDialog) {
        AlertDialog(
            onDismissRequest = { showDiagnosticsDialog = false },
            title = { Text("Логи воспроизведения", fontWeight = FontWeight.Bold) },
            text = {
                val scrollState = rememberScrollState()
                Box(
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(8.dp)
                ) {
                    Text(
                        text = if (logsText.isNotEmpty()) logsText else "Логи пока пусты.",
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                    )
                }
            },
            confirmButton = {
                ExpressiveTextButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val clip = android.content.ClipData.newPlainText("Salvation Logs", logsText)
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(context, "Логи скопированы в буфер", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Скопировать")
                }
            },
            dismissButton = {
                ExpressiveTextButton(onClick = {
                    org.akanework.gramophone.logic.utils.PlaybackLogger.clearLogs()
                    logsText = "Логи очищены."
                    Toast.makeText(context, "Логи очищены", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Очистить")
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }

    if (showThemeDialog) {
        val options = listOf(
            "0" to "Системная",
            "2" to "Светлая",
            "1" to "Тёмная",
            "3" to "Тёмная (OLED Pure Black)"
        )
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = {
                Text(
                    text = "Выбор темы оформления",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { (mode, label) ->
                        val isSelected = currentThemeMode == mode || (mode == "3" && currentThemeMode == "1" && isPureDarkEnabled)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    val isOled = mode == "3"
                                    currentThemeMode = mode
                                    isPureDarkEnabled = isOled
                                    defaultPrefs.edit()
                                        .putString("theme_mode", mode)
                                        .putBoolean("pureDark", isOled)
                                        .apply()
                                    when (mode) {
                                        "1", "3" -> androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES)
                                        "2" -> androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO)
                                        else -> androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                                    }
                                    showThemeDialog = false
                                },
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                ExpressiveTextButton(onClick = { showThemeDialog = false }) {
                    Text("Закрыть")
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(24.dp)
        )
    }
}

fun getDirSize(dir: File): Long {
    var size = 0L
    val files = dir.listFiles()
    if (files != null) {
        for (file in files) {
            size += if (file.isDirectory) getDirSize(file) else file.length()
        }
    }
    return size
}

fun formatSize(sizeBytes: Long): String {
    if (sizeBytes <= 0) return "0 Б"
    val units = arrayOf("Б", "КБ", "МБ", "ГБ")
    val digitGroups = (Math.log10(sizeBytes.toDouble()) / Math.log10(1024.0)).toInt()
    return String.format("%.1f %s", sizeBytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}

@Composable
fun ProfileCard(username: String, onClick: () -> Unit) {
    val cardInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        interactionSource = cardInteraction,
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressScale(cardInteraction, pressedScale = 0.97f)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Person,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = username,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Перейти в профиль",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = "Перейти",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SettingsGroupCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                content()
            }
        }
    }
}

@Composable
fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    val rowInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressScale(rowInteraction, pressedScale = 0.98f)
            .clickable(interactionSource = rowInteraction, indication = androidx.compose.foundation.LocalIndication.current) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val switchInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressScale(switchInteraction, pressedScale = 0.98f)
            .clickable(interactionSource = switchInteraction, indication = androidx.compose.foundation.LocalIndication.current) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        org.akanework.gramophone.ui.components.motion.ExpressiveSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}