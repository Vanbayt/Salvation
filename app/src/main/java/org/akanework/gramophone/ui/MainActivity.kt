package org.akanework.gramophone.ui

import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import android.widget.Toast
import android.app.NotificationManager
import android.app.SearchManager
import android.app.assist.AssistContent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentResolver
import android.content.ContentUris
import androidx.activity.compose.BackHandler
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.core.app.ActivityCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.Log
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaController
import androidx.viewpager2.adapter.FragmentStateAdapter // 🔥 Импорт для ViewPager
import androidx.viewpager2.widget.ViewPager2 // 🔥 Импорт для ViewPager
import coil3.imageLoader
import coil3.compose.AsyncImage

// Compose Imports
import androidx.compose.animation.core.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import org.akanework.gramophone.ui.components.motion.ExpressiveFilledTonalIconButton
import org.akanework.gramophone.ui.components.motion.ExpressiveIconButton
import org.akanework.gramophone.ui.components.motion.ProviderRoundedShape
import org.akanework.gramophone.ui.components.motion.expressiveClickable
import org.akanework.gramophone.ui.components.motion.expressivePressScale
import org.akanework.gramophone.ui.components.motion.rememberExpressivePressedState
import org.akanework.gramophone.ui.theme.SalvationMotion
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.lerp
import org.akanework.gramophone.ui.components.library.AudioQualityBadge
import org.akanework.gramophone.ui.components.PillSegmentButton
import org.akanework.gramophone.ui.components.PillPosition
import coil3.request.allowHardware
import coil3.request.SuccessResult
import coil3.BitmapImage

// App Imports
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.transition.MaterialElevationScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.LikeCache
import org.akanework.gramophone.logic.enableEdgeToEdgeProperly
import org.akanework.gramophone.logic.gramophoneApplication
import org.akanework.gramophone.logic.hasAudioPermission
import org.akanework.gramophone.logic.hasScopedStorageV2
import org.akanework.gramophone.logic.hasScopedStorageWithMediaTypes
import org.akanework.gramophone.logic.needsMissingOnDestroyCallWorkarounds
import org.akanework.gramophone.logic.postAtFrontOfQueueAsync
import org.akanework.gramophone.logic.ui.BaseActivity
import org.akanework.gramophone.ui.adapters.PlaylistAdapter
import org.akanework.gramophone.ui.fragments.LibraryFragment
import org.akanework.gramophone.ui.fragments.MainFragment
import org.akanework.gramophone.ui.fragments.OnlineSearchFragment
import org.akanework.gramophone.ui.fragments.SearchFragment
import org.akanework.gramophone.ui.fragments.ViewPagerFragment
import org.akanework.gramophone.ui.components.CookiePlayButton
import org.akanework.gramophone.ui.components.SquigglySlider
import org.akanework.gramophone.ui.fragments.ComposeContainerFragment
import uk.akane.libphonograph.manipulator.ItemManipulator
import java.io.File

enum class AppTab(val title: String, val iconRes: Int) {
    HOME("Главная", R.drawable.ic_home),
    SEARCH("Поиск", R.drawable.ic_search),
    LIBRARY("Медиатека", R.drawable.ic_library)
}

class MainActivity : BaseActivity() {

    companion object {
        private const val PERMISSION_READ_MEDIA_AUDIO = 100
        const val PLAYBACK_AUTO_START_FOR_FGS = "AutoStartFgs"
        const val PLAYBACK_AUTO_PLAY_ID = "AutoStartId"
        const val PLAYBACK_AUTO_PLAY_POSITION = "AutoStartPos"
    }

    val controllerViewModel: MediaControllerViewModel by viewModels()
    val startingActivity = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    private val handler = Handler(Looper.getMainLooper())
    private val reportFullyDrawnRunnable = Runnable { if (!ready) reportFullyDrawn() }
    private var ready = false

    // Стейты плеера
    private var miniPlayerVisible by mutableStateOf(false)
    var isGlobalUiVisible by mutableStateOf(true)
    var isBottomNavVisible by mutableStateOf(true)
    var requestOpenLyrics by mutableStateOf(false)
    private var trackTitle by mutableStateOf("")
    private var trackArtist by mutableStateOf("")
    private var coverUrl by mutableStateOf("")
    private var isPlaying by mutableStateOf(false)
    private var isBuffering by mutableStateOf(false)
    private var currentPosition by mutableFloatStateOf(0f)
    private var trackDuration by mutableFloatStateOf(100f)
    private var isLiked by mutableStateOf(false)
    private var isShuffle by mutableStateOf(false)
    private var isLoop by mutableStateOf(false)
    private var repeatModeState by mutableIntStateOf(Player.REPEAT_MODE_OFF)
    private var currentBottomTab by mutableStateOf(AppTab.HOME)

    // 🔥 Ссылка на пейджер
    private lateinit var mainPager: ViewPager2

    private val tabBackStacks: Map<AppTab, MutableList<String>> = mapOf(
        AppTab.HOME to mutableListOf(),
        AppTab.SEARCH to mutableListOf(),
        AppTab.LIBRARY to mutableListOf()
    )

    fun updateBottomNavVisibility() {
        val stack = tabBackStacks[currentBottomTab]
        if (stack.isNullOrEmpty()) {
            isBottomNavVisible = true
        } else {
            val topTag = stack.lastOrNull()
            val topFrag = topTag?.let { supportFragmentManager.findFragmentByTag(it) }
            val isDetail = topFrag is org.akanework.gramophone.ui.fragments.AlbumFragment ||
                    topFrag is org.akanework.gramophone.ui.fragments.ArtistFragment ||
                    topFrag is org.akanework.gramophone.ui.fragments.DiscographyFragment
            isBottomNavVisible = !isDetail
        }
    }

    fun popCurrentTabBackStack(): Boolean {
        val stack = tabBackStacks[currentBottomTab] ?: return false
        if (stack.isEmpty()) {
            updateBottomNavVisibility()
            return false
        }

        val topTag = stack.removeAt(stack.lastIndex)
        val topFrag = supportFragmentManager.findFragmentByTag(topTag)

        supportFragmentManager.commit(allowStateLoss = true) {
            setReorderingAllowed(true)
            if (topFrag != null) {
                remove(topFrag)
            }
            if (stack.isNotEmpty()) {
                val prevTag = stack.last()
                val prevFrag = supportFragmentManager.findFragmentByTag(prevTag)
                if (prevFrag != null) {
                    show(prevFrag)
                }
            }
        }
        updateBottomNavVisibility()
        return true
    }

    private var collapsePlayerAction: (() -> Unit)? = null
    private var expandPlayerAction: (() -> Unit)? = null

    fun collapsePlayer() {
        runOnUiThread {
            collapsePlayerAction?.invoke()
        }
    }

    fun expandPlayer() {
        runOnUiThread {
            expandPlayerAction?.invoke()
        }
    }

    fun openLyrics() {
        expandPlayer()
        requestOpenLyrics = true
    }

    private var isForeground = false
    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressRunnable = object : Runnable {
        override fun run() {
            if (!isForeground) return
            val player = getPlayer()
            if (player != null) {
                isBuffering = player.playbackState == Player.STATE_BUFFERING
                val isPlaying = player.isPlaying || (player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE)
                if (isPlaying) {
                    val currentId = player.currentMediaItem?.mediaId
                    val dynamicDur = currentId?.let { org.akanework.gramophone.logic.GramophonePlaybackService.getTrackDuration(it) }
                    val rawDur = if (player.duration > 0) player.duration else (player.currentMediaItem?.mediaMetadata?.durationMs ?: dynamicDur)
                    val dur = if (rawDur != null && rawDur > 0) rawDur.toFloat() else 1f
                    trackDuration = dur
                    currentPosition = player.currentPosition.toFloat().coerceIn(0f, dur)
                    progressHandler.postDelayed(this, 32)
                } else {
                    progressHandler.postDelayed(this, 500)
                }
            } else {
                progressHandler.postDelayed(this, 500)
            }
        }
    }

    private lateinit var intentDelete: ActivityResultLauncher<Intent>
    private lateinit var intentSenderDelete: ActivityResultLauncher<IntentSenderRequest>
    private lateinit var addToPlaylistIntentSender: ActivityResultLauncher<IntentSenderRequest>
    private var pendingRequest: Bundle? = null
    private var pendingDeleteRequest: Bundle? = null

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        if (!org.akanework.gramophone.logic.api.AuthManager.isAuthorized(this)) {
            org.akanework.gramophone.logic.api.AuthManager.clearToken(this)
            val intent = Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
            return
        }
        Log.i("MainActivity", "onCreate($intent)")
        installSplashScreen().setKeepOnScreenCondition { !ready }
        super.onCreate(savedInstanceState)
        org.akanework.gramophone.logic.lossless.FlacDownloadManager.init(this)
        org.akanework.gramophone.logic.offline.OfflineDownloadManager.init(this)
        org.akanework.gramophone.logic.utils.AudioFeatureCache.syncInBackground(this)
        lifecycle.addObserver(controllerViewModel)
        enableEdgeToEdgeProperly()

        org.akanework.gramophone.logic.utils.exoplayer.ClientTrackResolver.addCoverListener { trId, newCover ->
            runOnUiThread {
                val currentTrId = getPlayer()?.currentMediaItem?.mediaId
                if (currentTrId == trId) {
                    val better = org.akanework.gramophone.logic.utils.CoverUtils.getBestCover(coverUrl, newCover)
                    if (!better.isNullOrEmpty() && better != coverUrl) {
                        coverUrl = better
                    }
                }
            }
        }

        if (savedInstanceState?.containsKey("AddToPlaylistPendingRequest") == true) pendingRequest = savedInstanceState.getBundle("AddToPlaylistPendingRequest")
        if (savedInstanceState?.containsKey("DeletePendingRequest") == true) pendingDeleteRequest = savedInstanceState.getBundle("DeletePendingRequest")
        intentDelete = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val req = pendingDeleteRequest ?: return@registerForActivityResult
            pendingDeleteRequest = null
            CoroutineScope(Dispatchers.Default).launch { ItemManipulator.continueDeleteFromIntent(this@MainActivity, it.resultCode, it.data, req) }
        }
        intentSenderDelete = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            val req = pendingDeleteRequest ?: return@registerForActivityResult
            pendingDeleteRequest = null
            CoroutineScope(Dispatchers.Default).launch { ItemManipulator.continueDeleteFromPendingIntent(this@MainActivity, it.resultCode, req) }
        }
        addToPlaylistIntentSender = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            val req = pendingRequest ?: return@registerForActivityResult
            pendingRequest = null
            CoroutineScope(Dispatchers.Default).launch { doAddToPlaylist(it.resultCode, req) }
        }

        setContentView(R.layout.activity_main)

        // 🔥 ИНИЦИАЛИЗАЦИЯ VIEWPAGER
        mainPager = findViewById(R.id.main_pager)
        mainPager.isUserInputEnabled = false // Отключаем свайп между корневыми экранами навбара
        mainPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = 3
            override fun createFragment(position: Int): Fragment {
                return when (position) {
                    0 -> MainFragment()
                    1 -> OnlineSearchFragment()
                    2 -> LibraryFragment()
                    else -> throw IllegalStateException("Invalid position")
                }
            }
        }
        mainPager.offscreenPageLimit = 2 // Держим в памяти, чтобы было плавно
        // 🔥 M3 EXPRESSIVE SMOOTHSTEP SHARED-AXIS & DEPTH TRANSITION
        mainPager.setPageTransformer { page, position ->
            val absPos = kotlin.math.abs(position)
            page.apply {
                if (absPos >= 1f) {
                    alpha = 0f
                    visibility = View.INVISIBLE
                } else {
                    visibility = View.VISIBLE
                    val t = SalvationMotion.smoothstep(1f - absPos)
                    val alphaT = SalvationMotion.smoothstep(1f - absPos * 1.15f)
                    // Smooth parallax glide (20% shift)
                    translationX = -position * width * 0.20f
                    alpha = alphaT
                    // Subtle depth zoom (0.94 -> 1.0)
                    val scale = 0.94f + 0.06f * t
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
        mainPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                // Синхронизируем Compose-стейт с пейджером
                currentBottomTab = AppTab.values()[position]
                updateBottomNavVisibility()
            }
        })

        supportFragmentManager.registerFragmentLifecycleCallbacks(object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentResumed(fm: androidx.fragment.app.FragmentManager, f: Fragment) {
                updateBottomNavVisibility()
            }
            override fun onFragmentDestroyed(fm: androidx.fragment.app.FragmentManager, f: Fragment) {
                updateBottomNavVisibility()
            }
        }, false)

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (popCurrentTabBackStack()) {
                    return
                }
                if (currentBottomTab != AppTab.HOME) {
                    switchTab(AppTab.HOME)
                    return
                }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })

        val composeOverlay = findViewById<ComposeView>(R.id.compose_overlay)
        composeOverlay.setViewCompositionStrategy(androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)

        composeOverlay.setContent {
            val context = LocalContext.current
            val isDarkTheme = org.akanework.gramophone.ui.theme.AppThemeHelper.isDarkTheme(context)
            val isPureDark = org.akanework.gramophone.ui.theme.AppThemeHelper.isPureDark(context)

            org.akanework.gramophone.ui.theme.AppTheme {
                val coroutineScope = rememberCoroutineScope()
                val density = LocalDensity.current
                val configuration = LocalConfiguration.current
                val isExpandedScreen = configuration.screenWidthDp >= 840

                val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                val navBarHeight = 80.dp
                val navBarOffset = 16.dp
                val gap = 4.dp
                val miniPlayerHeight = 72.dp

                val collapsedBottomSpace = if (isExpandedScreen) {
                    navBarBottom + 16.dp
                } else if (!isBottomNavVisible) {
                    navBarBottom + 10.dp
                } else {
                    navBarBottom + navBarOffset + navBarHeight + gap
                }
                val staticPeekHeight = collapsedBottomSpace + miniPlayerHeight

                var isDesktopLyricsOpen by remember { mutableStateOf(false) }
                var isDesktopQueueOpen by remember { mutableStateOf(false) }
                var desktopRightTab by remember { mutableStateOf(org.akanework.gramophone.ui.components.desktop.DesktopRightPanelTab.LYRICS) }

                LaunchedEffect(configuration.screenWidthDp, isDesktopLyricsOpen, isDesktopQueueOpen, miniPlayerVisible) {
                    val railWidthPx = if (isExpandedScreen) (84 * density.density).toInt() else 0
                    val rightPanelWidthPx = if (isExpandedScreen && (isDesktopLyricsOpen || isDesktopQueueOpen)) (380 * density.density).toInt() else 0
                    val bottomBarHeightPx = if (isExpandedScreen && miniPlayerVisible) (86 * density.density).toInt() + with(density) { navBarBottom.roundToPx() } else 0
                    findViewById<View>(R.id.main_pager)?.setPadding(railWidthPx, 0, rightPanelWidthPx, bottomBarHeightPx)
                    findViewById<View>(R.id.container)?.setPadding(railWidthPx, 0, rightPanelWidthPx, bottomBarHeightPx)
                }

                val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
                val peekPx = with(density) { staticPeekHeight.toPx() }
                val maxTravel = (screenHeightPx - peekPx).coerceAtLeast(1f)

                val scaffoldState = rememberBottomSheetScaffoldState(
                    bottomSheetState = rememberStandardBottomSheetState(
                        initialValue = SheetValue.PartiallyExpanded,
                        skipHiddenState = true
                    )
                )

                DisposableEffect(scaffoldState) {
                    collapsePlayerAction = {
                        coroutineScope.launch {
                            try {
                                scaffoldState.bottomSheetState.partialExpand()
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }
                    expandPlayerAction = {
                        coroutineScope.launch {
                            try {
                                scaffoldState.bottomSheetState.expand()
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }
                    onDispose {
                        collapsePlayerAction = null
                        expandPlayerAction = null
                    }
                }

                val defaultPrefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
                var isDynamicCoverColorEnabled by remember {
                    mutableStateOf(defaultPrefs.getBoolean("dynamic_cover_color", true))
                }

                DisposableEffect(Unit) {
                    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                        if (key == "dynamic_cover_color") {
                            isDynamicCoverColorEnabled = defaultPrefs.getBoolean("dynamic_cover_color", true)
                        }
                    }
                    defaultPrefs.registerOnSharedPreferenceChangeListener(listener)
                    onDispose {
                        defaultPrefs.unregisterOnSharedPreferenceChangeListener(listener)
                    }
                }

                var dynamicColors by remember { mutableStateOf<org.akanework.gramophone.ui.theme.DynamicArtworkTheme.ArtworkColors?>(null) }
                var isLyricsOpenState by remember { mutableStateOf(false) }

                val baseMiniColor = MaterialTheme.colorScheme.surfaceVariant
                val fullColor = MaterialTheme.colorScheme.surface

                LaunchedEffect(coverUrl, isDarkTheme) {
                    if (coverUrl.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            try {
                                val request = coil3.request.ImageRequest.Builder(context)
                                    .data(coverUrl)
                                    .allowHardware(false)
                                    .build()
                                val result = context.imageLoader.execute(request)

                                val bitmap = (result as? SuccessResult)?.image?.let { it as? BitmapImage }?.bitmap

                                bitmap?.let { bmp ->
                                    androidx.palette.graphics.Palette.from(bmp).generate { palette ->
                                        dynamicColors = org.akanework.gramophone.ui.theme.DynamicArtworkTheme.calculateFromPalette(
                                            palette = palette,
                                            isDarkTheme = isDarkTheme,
                                            defaultSurface = fullColor,
                                            defaultSurfaceContainer = baseMiniColor,
                                            isPureDark = isPureDark
                                        )
                                    }
                                }
                            } catch (e: Exception) { dynamicColors = null }
                        }
                    } else {
                        dynamicColors = null
                    }
                }

                val targetMiniColor = if (isDynamicCoverColorEnabled && dynamicColors != null) {
                    dynamicColors!!.miniPlayerContainer
                } else baseMiniColor

                val targetFullColor = if (isDynamicCoverColorEnabled && dynamicColors != null) {
                    dynamicColors!!.fullPlayerGradientTop
                } else fullColor

                val targetGlowColor = if (isDynamicCoverColorEnabled && dynamicColors != null) {
                    dynamicColors!!.fullPlayerSecondaryGlow
                } else fullColor

                val targetBottomColor = if (isDynamicCoverColorEnabled && dynamicColors != null) {
                    dynamicColors!!.fullPlayerGradientBottom
                } else fullColor

                val animatedMiniColor by androidx.compose.animation.animateColorAsState(
                    targetValue = targetMiniColor,
                    animationSpec = SalvationMotion.slowEffectsColor(),
                    label = "miniPlayerColorAnim"
                )

                val animatedFullColor by androidx.compose.animation.animateColorAsState(
                    targetValue = targetFullColor,
                    animationSpec = SalvationMotion.slowEffectsColor(),
                    label = "fullPlayerColorAnim"
                )

                val animatedGlowColor by androidx.compose.animation.animateColorAsState(
                    targetValue = targetGlowColor,
                    animationSpec = SalvationMotion.slowEffectsColor(),
                    label = "fullPlayerGlowAnim"
                )

                val animatedBottomColor by androidx.compose.animation.animateColorAsState(
                    targetValue = targetBottomColor,
                    animationSpec = SalvationMotion.slowEffectsColor(),
                    label = "fullPlayerBottomAnim"
                )

                val sheetGradientBrush = remember(animatedFullColor, animatedGlowColor, animatedBottomColor) {
                    Brush.verticalGradient(
                        colors = listOf(animatedFullColor, animatedGlowColor, animatedBottomColor)
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    val fractionState = remember(maxTravel) {
                        derivedStateOf {
                            val state = scaffoldState.bottomSheetState
                            val offset = try { state.requireOffset() } catch (e: Exception) { Float.NaN }
                            if (offset.isNaN()) {
                                if (state.targetValue == SheetValue.Expanded) 1f else 0f
                            } else {
                                val raw = (1f - (offset / maxTravel)).coerceIn(0f, 1f)
                                if (raw < 0.002f) 0f else if (raw > 0.998f) 1f else raw
                            }
                        }
                    }

                    val morphingSheetShape = remember(miniPlayerHeight) {
                        object : androidx.compose.ui.graphics.Shape {
                            override fun createOutline(
                                size: androidx.compose.ui.geometry.Size,
                                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                density: androidx.compose.ui.unit.Density
                            ): androidx.compose.ui.graphics.Outline {
                                val p = fractionState.value
                                val isWide = with(density) { size.width > 600.dp.toPx() }
                                val pad32 = with(density) { 32.dp.toPx() }
                                val miniWidth = if (isWide) minOf(size.width - pad32, with(density) { 520.dp.toPx() }) else size.width - pad32
                                val miniStart = (size.width - miniWidth) / 2f

                                val curLeft = androidx.compose.ui.util.lerp(miniStart, 0f, p)
                                val curRight = androidx.compose.ui.util.lerp(miniStart + miniWidth, size.width, p)
                                val topRadius = with(density) { 32.dp.toPx() } * (1f - p)
                                val bottomRadius = with(density) { 16.dp.toPx() } * (1f - p)
                                val collapsedHeight = with(density) { miniPlayerHeight.toPx() }
                                val currentHeight = collapsedHeight + (size.height - collapsedHeight) * p

                                return androidx.compose.ui.graphics.Outline.Rounded(
                                    androidx.compose.ui.geometry.RoundRect(
                                        left = curLeft,
                                        top = 0f,
                                        right = curRight,
                                        bottom = currentHeight,
                                        topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(topRadius),
                                        topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(topRadius),
                                        bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(bottomRadius),
                                        bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(bottomRadius)
                                    )
                                )
                            }
                        }
                    }

                    val isPlayerExpanded = fractionState.value > 0.05f || scaffoldState.bottomSheetState.targetValue == SheetValue.Expanded
                    BackHandler(enabled = isPlayerExpanded && !isLyricsOpenState) {
                        coroutineScope.launch {
                            try {
                                scaffoldState.bottomSheetState.partialExpand()
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }

                    BottomSheetScaffold(
                        scaffoldState = scaffoldState,
                        sheetSwipeEnabled = !isLyricsOpenState,
                        sheetPeekHeight = if (!isExpandedScreen && miniPlayerVisible && isGlobalUiVisible) staticPeekHeight else 0.dp,
                        sheetMaxWidth = androidx.compose.ui.unit.Dp.Unspecified,
                        sheetShape = androidx.compose.ui.graphics.RectangleShape,
                        sheetContainerColor = Color.Transparent,
                        sheetTonalElevation = 0.dp,
                        sheetShadowElevation = 0.dp,
                        sheetDragHandle = {},
                        containerColor = Color.Transparent,
                        content = {},
                        sheetContent = {
                            val fraction = fractionState.value

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        shape = morphingSheetShape
                                        clip = true
                                    }
                                    .drawBehind {
                                        val p = fractionState.value
                                        drawRect(fullColor)
                                        if (isDynamicCoverColorEnabled) {
                                            drawRect(
                                                brush = sheetGradientBrush,
                                                alpha = p.coerceIn(0f, 1f)
                                            )
                                        }
                                        drawRect(animatedMiniColor.copy(alpha = (1f - p).coerceIn(0f, 1f)))
                                    }
                            ) {
                                if (miniPlayerVisible) {
                                    MorphingPlayerComposeBlock(
                                        fraction = fraction,
                                        staticPeekHeight = staticPeekHeight,
                                        auraColor = animatedMiniColor,
                                        dynamicArtworkColors = if (isDynamicCoverColorEnabled) dynamicColors else null,
                                        onLyricsStateChange = { isLyricsOpenState = it },
                                        onClose = { coroutineScope.launch { scaffoldState.bottomSheetState.partialExpand() } },
                                        onExpand = { coroutineScope.launch { scaffoldState.bottomSheetState.expand() } }
                                    )
                                }
                            }
                        }
                    )

                    if (isExpandedScreen) {
                        // 1. Сайдбар слева
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isGlobalUiVisible && fractionState.value <= 0.05f,
                            modifier = Modifier.align(Alignment.CenterStart),
                            enter = androidx.compose.animation.slideInHorizontally(SalvationMotion.defaultSpatialIntOffset()) { -it } + fadeIn(SalvationMotion.fastEffectsFloat()),
                            exit = androidx.compose.animation.slideOutHorizontally(SalvationMotion.defaultSpatialIntOffset()) { -it } + fadeOut(SalvationMotion.fastEffectsFloat())
                        ) {
                            DesktopNavigationRail(
                                onSettingsClick = {
                                    startFragment(org.akanework.gramophone.ui.fragments.SettingsFragment())
                                }
                            )
                        }

                        // 2. Десктопный нижний плеер во всю ширину
                        if (miniPlayerVisible) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = isGlobalUiVisible && fractionState.value <= 0.05f,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding(),
                                enter = slideInVertically(SalvationMotion.defaultSpatialIntOffset()) { it } + fadeIn(SalvationMotion.fastEffectsFloat()),
                                exit = slideOutVertically(SalvationMotion.defaultSpatialIntOffset()) { it } + fadeOut(SalvationMotion.fastEffectsFloat())
                            ) {
                                val player = getPlayer()
                                val currentMediaItem = player?.currentMediaItem
                                val trackTitle = currentMediaItem?.mediaMetadata?.title?.toString() ?: ""
                                val trackArtist = currentMediaItem?.mediaMetadata?.artist?.toString() ?: ""
                                val rawCoverUri = currentMediaItem?.mediaMetadata?.artworkUri
                                val trackId = currentMediaItem?.mediaId
                                val coverUri = remember(rawCoverUri, trackId, coverUrl) {
                                    val best = org.akanework.gramophone.logic.utils.CoverUtils.getBestCover(
                                        rawCoverUri?.toString(),
                                        coverUrl.ifEmpty { org.akanework.gramophone.logic.utils.exoplayer.ClientTrackResolver.getTrackCover(trackId) }
                                    )
                                    best?.let { android.net.Uri.parse(org.akanework.gramophone.logic.utils.CoverUtils.upgradeCoverQuality(it)) } ?: rawCoverUri
                                }

                                var isPlaying by remember { mutableStateOf(player?.isPlaying == true) }
                                var currentPositionMs by remember { mutableLongStateOf(player?.currentPosition ?: 0L) }
                                var durationMs by remember { mutableLongStateOf(player?.duration?.coerceAtLeast(0L) ?: 0L) }
                                var repeatMode by remember { mutableIntStateOf(player?.repeatMode ?: androidx.media3.common.Player.REPEAT_MODE_OFF) }

                                LaunchedEffect(player) {
                                    if (player == null) return@LaunchedEffect
                                    while (true) {
                                        isPlaying = player.isPlaying
                                        currentPositionMs = player.currentPosition
                                        durationMs = player.duration.coerceAtLeast(0L)
                                        repeatMode = player.repeatMode
                                        kotlinx.coroutines.delay(250)
                                    }
                                }

                                org.akanework.gramophone.ui.components.desktop.DesktopBottomPlayerBar(
                                    mainActivity = this@MainActivity,
                                    trackTitle = trackTitle,
                                    trackArtist = trackArtist,
                                    coverUri = coverUri,
                                    trackId = trackId,
                                    isPlaying = isPlaying,
                                    positionMs = currentPositionMs,
                                    durationMs = durationMs,
                                    repeatMode = repeatMode,
                                    isLyricsOpen = isDesktopLyricsOpen,
                                    isQueueOpen = isDesktopQueueOpen,
                                    onToggleLyrics = {
                                        if (isDesktopLyricsOpen) {
                                            isDesktopLyricsOpen = false
                                        } else {
                                            isDesktopLyricsOpen = true
                                            isDesktopQueueOpen = false
                                            desktopRightTab = org.akanework.gramophone.ui.components.desktop.DesktopRightPanelTab.LYRICS
                                        }
                                    },
                                    onToggleQueue = {
                                        if (isDesktopQueueOpen) {
                                            isDesktopQueueOpen = false
                                        } else {
                                            isDesktopQueueOpen = true
                                            isDesktopLyricsOpen = false
                                            desktopRightTab = org.akanework.gramophone.ui.components.desktop.DesktopRightPanelTab.QUEUE
                                        }
                                    },
                                    onOpenFullPlayer = {
                                        coroutineScope.launch { scaffoldState.bottomSheetState.expand() }
                                    },
                                    onOpenMenu = {
                                        org.akanework.gramophone.ui.fragments.PlayerMenuBottomSheet().show(supportFragmentManager, "PLAYER_MENU_SHEET")
                                    }
                                )
                            }
                        }

                        // 3. Правый сайдбар (Текст караоке / Очередь)
                        if (isDesktopLyricsOpen || isDesktopQueueOpen) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = isGlobalUiVisible && fractionState.value <= 0.05f,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .navigationBarsPadding(),
                                enter = androidx.compose.animation.slideInHorizontally(SalvationMotion.defaultSpatialIntOffset()) { it } + fadeIn(SalvationMotion.fastEffectsFloat()),
                                exit = androidx.compose.animation.slideOutHorizontally(SalvationMotion.defaultSpatialIntOffset()) { it } + fadeOut(SalvationMotion.fastEffectsFloat())
                            ) {
                                org.akanework.gramophone.ui.components.desktop.DesktopRightSidePanel(
                                    mainActivity = this@MainActivity,
                                    selectedTab = desktopRightTab,
                                    onTabSelected = { tab ->
                                        desktopRightTab = tab
                                        if (tab == org.akanework.gramophone.ui.components.desktop.DesktopRightPanelTab.LYRICS) {
                                            isDesktopLyricsOpen = true
                                            isDesktopQueueOpen = false
                                        } else {
                                            isDesktopQueueOpen = true
                                            isDesktopLyricsOpen = false
                                        }
                                    },
                                    onClose = {
                                        isDesktopLyricsOpen = false
                                        isDesktopQueueOpen = false
                                    }
                                )
                            }
                        }
                    } else {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isGlobalUiVisible && isBottomNavVisible,
                            modifier = Modifier.align(Alignment.BottomCenter),
                            enter = slideInVertically(SalvationMotion.defaultSpatialIntOffset()) { it } + fadeIn(SalvationMotion.fastEffectsFloat()),
                            exit = slideOutVertically(SalvationMotion.defaultSpatialIntOffset()) { it } + fadeOut(SalvationMotion.fastEffectsFloat())
                        ) {
                            BottomNavComposeBlock(
                                modifier = Modifier
                                    .padding(bottom = navBarBottom + navBarOffset)
                                    .graphicsLayer {
                                        val fraction = fractionState.value
                                        alpha = (1f - fraction * 2.2f).coerceIn(0f, 1f)
                                        translationY = fraction * 200f
                                    }
                            )
                        }
                    }
                }
            }
        }

        controllerViewModel.addControllerCallback(lifecycle) { controller, _ -> setupMiniPlayer(controller) }
        if (!hasAudioPermission()) {
            ActivityCompat.requestPermissions(this,
                if (hasScopedStorageWithMediaTypes()) arrayOf(android.Manifest.permission.READ_MEDIA_AUDIO)
                else if (hasScopedStorageV2()) arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                else arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
                PERMISSION_READ_MEDIA_AUDIO,
            )
        } else {
            if (!this@MainActivity.reader.hadFirstRefresh) updateLibrary() else onLibraryLoaded()
        }
        if (supportFragmentManager.findFragmentById(R.id.container) !is ViewPagerFragment) handler.post { maybeReportFullyDrawn() }

        syncLikedTracksCache()
        handleDeepLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (ready) doPlayFromIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val action = intent?.action
        val data = intent?.data

        if (Intent.ACTION_VIEW == action && data != null) {
            if (data.path?.startsWith("/playlist/") == true) {
                val playlistId = data.lastPathSegment?.toIntOrNull()
                if (playlistId != null) {
                    openPlaylistFromLink(playlistId)
                }
            }
        }
    }

    private fun openPlaylistFromLink(id: Int) {
        Toast.makeText(this, "Загрузка плейлиста...", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response = org.akanework.gramophone.logic.api.NetworkClient.getApi(this@MainActivity).getPlaylist(id).execute()

                withContext(Dispatchers.Main) {
                    if (response.isSuccessful && response.body() != null) {
                        val fragment = ComposeContainerFragment.newInstance(response.body()!!)
                        startFragment(fragment)
                    } else {
                        Toast.makeText(this@MainActivity, "Плейлист недоступен или удален", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Ошибка сети при открытии ссылки", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    @Composable
    private fun DesktopNavigationRail(
        modifier: Modifier = Modifier,
        onSettingsClick: () -> Unit
    ) {
        val haptic = LocalHapticFeedback.current
        val colors = MaterialTheme.colorScheme

        Surface(
            modifier = modifier
                .width(84.dp)
                .fillMaxHeight(),
            color = colors.surfaceContainerLow,
            tonalElevation = 3.dp,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top: Brand / App Logo
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(colors.primaryContainer, colors.tertiaryContainer)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_gramophone_monochrome),
                        contentDescription = "Salvation",
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Middle: Nav Items
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AppTab.values().forEach { tab ->
                        val isSelected = currentBottomTab == tab
                        val pillColor by animateColorAsState(
                            targetValue = if (isSelected) colors.primary else Color.Transparent,
                            animationSpec = SalvationMotion.buttonEffectsColor(),
                            label = "railPillColor"
                        )
                        val pillScaleX = animateFloatAsState(
                            targetValue = if (isSelected) 1f else 0.55f,
                            animationSpec = SalvationMotion.buttonSpatialFloat(),
                            label = "railPillScaleX"
                        )
                        val iconTint by animateColorAsState(
                            targetValue = if (isSelected) colors.onPrimary else colors.onSurfaceVariant,
                            animationSpec = SalvationMotion.buttonEffectsColor(),
                            label = "railIconTint"
                        )
                        val iconScale = animateFloatAsState(
                            targetValue = if (isSelected) 1.1f else 1f,
                            animationSpec = SalvationMotion.playfulSpatialFloat(),
                            label = "railIconScale"
                        )
                        val labelColor by animateColorAsState(
                            targetValue = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                            animationSpec = SalvationMotion.buttonEffectsColor(),
                            label = "railLabelColor"
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .expressiveClickable(
                                    pressedScale = 0.90f,
                                    enableHaptic = false
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    switchTab(tab)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = pillScaleX.value
                                        }
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(pillColor)
                                )
                                Icon(
                                    painter = painterResource(id = tab.iconRes),
                                    contentDescription = tab.title,
                                    tint = iconTint,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .graphicsLayer {
                                            val s = iconScale.value
                                            scaleX = s
                                            scaleY = s
                                        }
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp
                                ),
                                color = labelColor
                            )
                        }
                    }
                }

                // Bottom: Settings
                ExpressiveIconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSettingsClick()
                    },
                    pressedScale = 1.12f,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Настройки",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun BottomNavComposeBlock(modifier: Modifier = Modifier) {
        val isDarkTheme = isSystemInDarkTheme()
        val haptic = LocalHapticFeedback.current // 🔥 Haptic
        val configuration = LocalConfiguration.current
        val miniContainerWidth = minOf(configuration.screenWidthDp.dp - 32.dp, 520.dp)

        Box(
            modifier = modifier
                .width(miniContainerWidth)
                .height(76.dp)
                .graphicsLayer {
                    shadowElevation = 24.dp.toPx()
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 32.dp, bottomEnd = 32.dp)
                    clip = true
                }
                .background(if (isDarkTheme) Color(0xFF1E1E1E) else Color(0xFFF0F0F0))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTab.values().forEach { tab ->
                    val isSelected = currentBottomTab == tab
                    val interactionSource = remember { MutableInteractionSource() }
                    val pillBg by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        animationSpec = SalvationMotion.buttonEffectsColor(),
                        label = "navPillBg"
                    )
                    val pillScaleX = animateFloatAsState(
                        targetValue = if (isSelected) 1f else 0.45f,
                        animationSpec = SalvationMotion.buttonSpatialFloat(),
                        label = "navPillScale"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = SalvationMotion.buttonEffectsColor(),
                        label = "navIconTint"
                    )
                    val iconScale = animateFloatAsState(
                        targetValue = if (isSelected) 1.12f else 1f,
                        animationSpec = SalvationMotion.playfulSpatialFloat(),
                        label = "navIconScale"
                    )
                    val labelColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = SalvationMotion.buttonEffectsColor(),
                        label = "navLabelColor"
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .expressivePressScale(
                                interactionSource = interactionSource,
                                pressedScale = 0.89f
                            )
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                switchTab(tab)
                            }
                            .padding(vertical = 4.dp)
                            .width(76.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(56.dp)
                                .height(30.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = pillScaleX.value
                                    }
                                    .background(
                                        color = pillBg,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                            )
                            Icon(
                                painterResource(id = tab.iconRes),
                                contentDescription = tab.title,
                                tint = iconTint,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        val s = iconScale.value
                                        scaleX = s
                                        scaleY = s
                                    }
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.title,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = labelColor,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }



    @Composable
    fun AnimatedPlayingIndicator(isPlaying: Boolean) {
        val shouldAnimate = isPlaying && isForeground
        val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "eq_transition")

        val bar1 by infiniteTransition.animateFloat(
            initialValue = 0.3f, targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(400, easing = androidx.compose.animation.core.LinearEasing),
                androidx.compose.animation.core.RepeatMode.Reverse
            ),
            label = "bar1"
        )
        val bar2 by infiniteTransition.animateFloat(
            initialValue = 0.5f, targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(300, easing = androidx.compose.animation.core.LinearEasing),
                androidx.compose.animation.core.RepeatMode.Reverse
            ),
            label = "bar2"
        )
        val bar3 by infiniteTransition.animateFloat(
            initialValue = 0.4f, targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(500, easing = androidx.compose.animation.core.LinearEasing),
                androidx.compose.animation.core.RepeatMode.Reverse
            ),
            label = "bar3"
        )

        val h1 = if (shouldAnimate) bar1 else 0.3f
        val h2 = if (shouldAnimate) bar2 else 0.5f
        val h3 = if (shouldAnimate) bar3 else 0.4f

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.height(16.dp)
        ) {
            Box(modifier = Modifier.width(3.dp).fillMaxHeight(h1).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            Box(modifier = Modifier.width(3.dp).fillMaxHeight(h2).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            Box(modifier = Modifier.width(3.dp).fillMaxHeight(h3).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        }
    }

    @Composable
    private fun MorphingPlayerComposeBlock(
        fraction: Float,
        staticPeekHeight: androidx.compose.ui.unit.Dp,
        auraColor: Color?,
        dynamicArtworkColors: org.akanework.gramophone.ui.theme.DynamicArtworkTheme.ArtworkColors? = null,
        onLyricsStateChange: (Boolean) -> Unit,
        onClose: () -> Unit,
        onExpand: () -> Unit
    ) {
        val coroutineScope = rememberCoroutineScope()
        val haptic = LocalHapticFeedback.current

        var showLyricsScreen by remember { mutableStateOf(false) }
        LaunchedEffect(showLyricsScreen) {
            onLyricsStateChange(showLyricsScreen)
        }
        LaunchedEffect(requestOpenLyrics) {
            if (requestOpenLyrics) {
                showLyricsScreen = true
                requestOpenLyrics = false
            }
        }

        var showAudioFidelitySheet by remember { mutableStateOf(false) }
        if (showAudioFidelitySheet) {
            val currentItem = getPlayer()?.currentMediaItem
            val isLosslessExtra = currentItem?.mediaMetadata?.extras?.getBoolean("IS_LOSSLESS", false) ?: false
            val isLossless = org.akanework.gramophone.logic.lossless.LosslessStateManager.rememberIsTrackLossless(currentItem?.mediaId, isLosslessExtra)

            org.akanework.gramophone.ui.components.player.AudioFidelityBottomSheet(
                trackTitle = trackTitle,
                artistName = trackArtist,
                isLossless = isLossless,
                onDismiss = { showAudioFidelitySheet = false }
            )
        }

        BackHandler(enabled = showLyricsScreen || showAudioFidelitySheet) {
            if (showAudioFidelitySheet) {
                showAudioFidelitySheet = false
            } else if (showLyricsScreen) {
                showLyricsScreen = false
            }
        }

        var currentLyricsResult by remember { mutableStateOf<org.akanework.gramophone.logic.utils.LyricsResult?>(null) }
        var isLyricsLoading by remember { mutableStateOf(false) }
        var isLyricsTranslating by remember { mutableStateOf(false) }
        var selectedLyricsSource by remember { mutableStateOf(org.akanework.gramophone.logic.utils.LyricsSource.ALL) }
        var lyricsLoadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        var lyricsRequestId by remember { mutableIntStateOf(0) }
        val lyricsScope = rememberCoroutineScope()

        fun loadLyrics(
            source: org.akanework.gramophone.logic.utils.LyricsSource = selectedLyricsSource,
            forceRefresh: Boolean = false
        ) {
            val player = getPlayer() ?: return
            val mediaItem = player.currentMediaItem ?: return
            val title = mediaItem.mediaMetadata.title?.toString()?.trim().orEmpty()
            val artist = mediaItem.mediaMetadata.artist?.toString()?.trim().orEmpty()
            if (title.isEmpty() && artist.isEmpty()) return

            val dynamicDur = mediaItem.mediaId.let { org.akanework.gramophone.logic.GramophonePlaybackService.getTrackDuration(it) }
            val durationMs = player.duration.takeIf { it > 0L }
                ?: mediaItem.mediaMetadata.durationMs?.takeIf { it > 0L }
                ?: dynamicDur?.takeIf { it > 0L }
                ?: 0L
            val options = org.akanework.gramophone.logic.utils.LrcUtils.LrcParserOptions(
                trim = true, multiLine = false,
                errorText = "Не удалось распарсить текст"
            )

            val myReqId = ++lyricsRequestId
            lyricsLoadJob?.cancel()
            isLyricsLoading = true
            isLyricsTranslating = false

            lyricsLoadJob = lyricsScope.launch {
                try {
                    // Stage 1: Fetch lyrics immediately without waiting for translation
                    val res = org.akanework.gramophone.logic.utils.LyricsRepository.fetchLyrics(
                        context = this@MainActivity,
                        file = null,
                        mimeType = null,
                        sampleRate = 0,
                        metadata = null,
                        artist = artist,
                        title = title,
                        durationMs = durationMs,
                        preferredSource = source,
                        options = options,
                        includeTranslation = false,
                        forceRefresh = forceRefresh
                    )
                    if (myReqId != lyricsRequestId) return@launch

                    currentLyricsResult = res
                    isLyricsLoading = false

                    // Stage 2: Translate to Russian in parallel using 1-to-1 batch NMT
                    if (res != null && org.akanework.gramophone.logic.utils.LyricsRepository.needsRussianTranslation(res)) {
                        isLyricsTranslating = true
                        val translated = org.akanework.gramophone.logic.utils.LyricsRepository.translateLyricsToRussian(
                            context = this@MainActivity,
                            result = res,
                            artist = artist,
                            title = title,
                            durationMs = durationMs,
                            preferredSource = source
                        )
                        if (myReqId == lyricsRequestId) {
                            currentLyricsResult = translated
                        }
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    if (myReqId == lyricsRequestId) {
                        isLyricsLoading = false
                    }
                } finally {
                    if (myReqId == lyricsRequestId) {
                        isLyricsTranslating = false
                    }
                }
            }
        }

        LaunchedEffect(showLyricsScreen) {
            if (showLyricsScreen) {
                val cur = currentLyricsResult
                if (cur == null && !isLyricsLoading) {
                    loadLyrics()
                } else if (cur != null && !isLyricsTranslating && org.akanework.gramophone.logic.utils.LyricsRepository.needsRussianTranslation(cur)) {
                    val myReqId = ++lyricsRequestId
                    val player = getPlayer()
                    val mediaItem = player?.currentMediaItem
                    val title = mediaItem?.mediaMetadata?.title?.toString()?.trim().orEmpty()
                    val artist = mediaItem?.mediaMetadata?.artist?.toString()?.trim().orEmpty()
                    val dynamicDur = mediaItem?.mediaId?.let { org.akanework.gramophone.logic.GramophonePlaybackService.getTrackDuration(it) }
                    val dur = player?.duration?.takeIf { it > 0L }
                        ?: mediaItem?.mediaMetadata?.durationMs?.takeIf { it > 0L }
                        ?: dynamicDur?.takeIf { it > 0L }
                        ?: 0L
                    isLyricsTranslating = true
                    lyricsLoadJob?.cancel()
                    lyricsLoadJob = lyricsScope.launch {
                        try {
                            val translated = org.akanework.gramophone.logic.utils.LyricsRepository.translateLyricsToRussian(
                                context = this@MainActivity,
                                result = cur,
                                artist = artist,
                                title = title,
                                durationMs = dur,
                                preferredSource = selectedLyricsSource
                            )
                            if (myReqId == lyricsRequestId) {
                                currentLyricsResult = translated
                            }
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            // keep original lyrics visible
                        } finally {
                            if (myReqId == lyricsRequestId) {
                                isLyricsTranslating = false
                            }
                        }
                    }
                }
            }
        }

        LaunchedEffect(trackTitle, trackArtist) {
            lyricsRequestId++
            lyricsLoadJob?.cancel()
            currentLyricsResult = null
            isLyricsTranslating = false
            if (showLyricsScreen) {
                loadLyrics()
            } else if (trackTitle.isNotBlank()) {
                kotlinx.coroutines.delay(450L)
                val p = getPlayer()
                val dynamicDur = p?.currentMediaItem?.mediaId?.let {
                    org.akanework.gramophone.logic.GramophonePlaybackService.getTrackDuration(it)
                }
                val dur = p?.duration?.takeIf { it > 0L }
                    ?: p?.currentMediaItem?.mediaMetadata?.durationMs?.takeIf { it > 0L }
                    ?: dynamicDur?.takeIf { it > 0L }
                    ?: 0L
                val options = org.akanework.gramophone.logic.utils.LrcUtils.LrcParserOptions(
                    trim = true, multiLine = false,
                    errorText = "Не удалось распарсить текст"
                )
                try {
                    org.akanework.gramophone.logic.utils.LyricsRepository.prefetchLyrics(
                        context = this@MainActivity,
                        artist = trackArtist,
                        title = trackTitle,
                        durationMs = dur,
                        options = options
                    )
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    // ignore background prefetch failures
                }
            }
        }

        val dragOffset = remember { androidx.compose.animation.core.Animatable(0f) }
        var isDragging by remember { mutableStateOf(false) }

        var visuallyPlaying by remember { mutableStateOf(isPlaying) }
        LaunchedEffect(isPlaying) {
            if (isPlaying) {
                visuallyPlaying = true
            } else {
                kotlinx.coroutines.delay(200)
                visuallyPlaying = isPlaying
            }
        }

        val finalCoverScale by animateFloatAsState(
            targetValue = if (visuallyPlaying) 1f else 0.88f,
            animationSpec = SalvationMotion.playfulSpatialFloat(),
            label = "playScale"
        )

        LaunchedEffect(coverUrl) {
            dragOffset.snapTo(0f)
        }

        var nextTrackName by remember { mutableStateOf("") }
        var prevCoverUrl by remember { mutableStateOf("") }
        var nextCoverUrl by remember { mutableStateOf("") }

        LaunchedEffect(trackTitle, isShuffle, isLoop) {
            val player = getPlayer() ?: return@LaunchedEffect

            fun getCoverUrl(index: Int): String {
                if (index == androidx.media3.common.C.INDEX_UNSET || index < 0 || index >= player.mediaItemCount) return ""
                val item = player.getMediaItemAt(index)
                val uri = item.mediaMetadata.artworkUri?.toString() ?: ""
                val best = org.akanework.gramophone.logic.utils.CoverUtils.getBestCover(
                    uri,
                    org.akanework.gramophone.logic.utils.exoplayer.ClientTrackResolver.getTrackCover(item.mediaId)
                ) ?: ""
                return org.akanework.gramophone.logic.utils.CoverUtils.upgradeCoverQuality(best) ?: ""
            }

            val nextIdx = player.nextMediaItemIndex
            nextCoverUrl = getCoverUrl(nextIdx)
            if (nextIdx != androidx.media3.common.C.INDEX_UNSET) {
                val nextItem = player.getMediaItemAt(nextIdx)
                val title = nextItem.mediaMetadata.title?.toString()
                val artist = nextItem.mediaMetadata.artist?.toString()
                nextTrackName = if (!artist.isNullOrEmpty() && !title.isNullOrEmpty()) "$artist — $title" else title ?: "Неизвестный трек"
            } else {
                nextTrackName = ""
            }

            val prevIdx = player.previousMediaItemIndex
            prevCoverUrl = getCoverUrl(prevIdx)
        }

        val showNextTrack by remember(currentPosition, trackDuration) {
            derivedStateOf {
                val timeLeft = trackDuration - currentPosition
                timeLeft in 0f..15000f && trackDuration > 20000f
            }
        }

        val context = androidx.compose.ui.platform.LocalContext.current
        val currentImageRequest = remember(coverUrl) {
            coil3.request.ImageRequest.Builder(context)
                .data(coverUrl.ifEmpty { R.drawable.ic_library })
                .size(coil3.size.Size.ORIGINAL)
                .build()
        }

        val prevImageRequest = remember(prevCoverUrl) {
            if (prevCoverUrl.isNotEmpty()) {
                coil3.request.ImageRequest.Builder(context)
                    .data(prevCoverUrl)
                    .size(coil3.size.Size.ORIGINAL)
                    .build()
            } else null
        }

        val nextImageRequest = remember(nextCoverUrl) {
            if (nextCoverUrl.isNotEmpty()) {
                coil3.request.ImageRequest.Builder(context)
                    .data(nextCoverUrl)
                    .size(coil3.size.Size.ORIGINAL)
                    .build()
            } else null
        }

        val configuration = LocalConfiguration.current
        val density = LocalDensity.current
        val screenWidthDp = configuration.screenWidthDp.dp
        val screenHeightDp = configuration.screenHeightDp.dp

        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        // 1. Full Player Geometry (Anchored to screen bottom & top)
        val fullHeaderTop = statusBarTop + 8.dp
        val fullHeaderHeight = 48.dp
        val fullHeaderBottom = fullHeaderTop + fullHeaderHeight

        val fullBottomPadding = maxOf(16.dp, navBarBottom + 12.dp)

        val bottomActionsHeight = 56.dp
        val actionsToControlsGap = 16.dp
        val mainControlsHeight = 76.dp
        val controlsToTimeGap = 12.dp
        val timeHeight = 16.dp
        val sliderHeight = 38.dp
        val symmetricGap = 18.dp
        val textBlockHeight = 58.dp

        val totalBottomStackHeight = bottomActionsHeight + actionsToControlsGap + mainControlsHeight + controlsToTimeGap + timeHeight + sliderHeight + symmetricGap + textBlockHeight

        val fullTextY = screenHeightDp - fullBottomPadding - totalBottomStackHeight
        val fullControlsY = fullTextY + textBlockHeight + symmetricGap

        val availableCoverHeight = fullTextY - fullHeaderBottom - symmetricGap
        val maxFullCoverSize = minOf(screenWidthDp - 44.dp, maxOf(200.dp, availableCoverHeight))
        val targetFullCoverSize = maxFullCoverSize * finalCoverScale
        val targetFullCoverX = (screenWidthDp - targetFullCoverSize) / 2
        val targetFullCoverY = (fullHeaderBottom + (availableCoverHeight - targetFullCoverSize) / 2).coerceAtLeast(fullHeaderBottom + 4.dp)
        val fullCoverRadius = 28.dp

        val fullTextX = 24.dp
        val fullTextWidth = screenWidthDp - 48.dp

        // 2. Mini Player Geometry (Centered on wide screens)
        val isWideScreen = screenWidthDp > 600.dp
        val miniContainerWidth = if (isWideScreen) minOf(screenWidthDp - 32.dp, 520.dp) else screenWidthDp - 32.dp
        val miniStartX = (screenWidthDp - miniContainerWidth) / 2

        val miniCoverSize = 48.dp
        val miniCoverX = miniStartX + 12.dp
        val miniCoverY = 12.dp

        val miniTextX = miniCoverX + miniCoverSize + 12.dp
        val miniTextY = 16.dp
        val miniTextWidth = maxOf(0.dp, miniContainerWidth - miniCoverSize - 120.dp)

        // 3. Smooth Physical Motion Curve
        val motionProgress = androidx.compose.animation.core.FastOutSlowInEasing.transform(fraction)

        // Interpolated local positions:
        val curCoverX = androidx.compose.ui.unit.lerp(miniCoverX, targetFullCoverX, motionProgress)
        val curCoverY = androidx.compose.ui.unit.lerp(miniCoverY, targetFullCoverY, motionProgress)
        val curCoverSize = androidx.compose.ui.unit.lerp(miniCoverSize, targetFullCoverSize, motionProgress)
        
        // Exact Circle (curCoverSize / 2f = 24.dp) in miniplayer -> Rounded rectangle (28.dp) in full player
        val curCoverRadius = androidx.compose.ui.unit.lerp(curCoverSize / 2f, fullCoverRadius, motionProgress)

        val curTextX = androidx.compose.ui.unit.lerp(miniTextX, fullTextX, motionProgress)
        val curTextY = androidx.compose.ui.unit.lerp(miniTextY, fullTextY, motionProgress)
        val curTextWidth = androidx.compose.ui.unit.lerp(miniTextWidth, fullTextWidth, motionProgress)

        // Gate ambient aura infinite transition strictly when playing, foreground, and visible
        val shouldAnimateAura = isPlaying && isForeground && fraction > 0.05f
        val auraPulseState: State<Float>?
        val auraRotationState: State<Float>?
        if (shouldAnimateAura) {
            val infiniteTransition = rememberInfiniteTransition(label = "aura")
            auraPulseState = infiniteTransition.animateFloat(
                initialValue = 1f,
                targetValue = 1.18f,
                animationSpec = infiniteRepeatable(tween(3000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "pulse"
            )
            auraRotationState = infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(10000, easing = LinearEasing)),
                label = "rotation"
            )
        } else {
            auraPulseState = null
            auraRotationState = null
        }

        val widthPx = with(density) { (screenWidthDp - 32.dp).toPx() }
        val spacingPx = with(density) { 32.dp.toPx() }
        val totalOffsetPx = widthPx + spacingPx
        val miniTapInteraction = remember { MutableInteractionSource() }
        val coverRadiusPxState = rememberUpdatedState(with(density) { curCoverRadius.toPx() })
        val dynamicCoverShape = remember { ProviderRoundedShape { coverRadiusPxState.value } }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (fraction < 0.2f) {
                        Modifier
                            .expressivePressScale(miniTapInteraction, pressedScale = 0.97f)
                            .clickable(
                                interactionSource = miniTapInteraction,
                                indication = null,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onExpand()
                                }
                            )
                    } else Modifier
                )
        ) {
            val isLandscapeLayout = (configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE || configuration.screenWidthDp >= 600) && fraction > 0.5f

            if (isLandscapeLayout) {
                val (sourceIcon, playingFrom) = remember(trackTitle, trackArtist) {
                    val meta = getPlayer()?.currentMediaItem?.mediaMetadata
                    val fromExtra = meta?.extras?.getString("PLAYING_FROM")
                    val album = meta?.albumTitle?.toString()?.takeIf { it.isNotBlank() }

                    val raw = when {
                        !fromExtra.isNullOrBlank() && fromExtra != "Очередь" -> fromExtra
                        fromExtra == "Очередь" && album != null -> "Очередь ($album)"
                        !fromExtra.isNullOrBlank() -> fromExtra
                        album != null -> "Альбом: $album"
                        else -> "Медиатека"
                    }

                    val icon = when {
                        raw.startsWith("Альбом") || raw.contains("Альбом") -> R.drawable.ic_album
                        raw.startsWith("Артист") || raw.contains("Артист") -> R.drawable.ic_person
                        raw.startsWith("Плейлист") || raw.contains("Плейлист") -> R.drawable.ic_playlist_play
                        raw.startsWith("Волна") || raw.contains("Радио") -> R.drawable.ic_widget_wave
                        raw.startsWith("Избранное") -> R.drawable.ic_favorite
                        raw.startsWith("Поиск") -> R.drawable.ic_search
                        raw.startsWith("Статистика") -> R.drawable.ic_equalizer
                        raw.startsWith("Очередь") -> R.drawable.ic_playlist_play
                        else -> R.drawable.ic_library
                    }

                    Pair(icon, raw)
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 1050.dp)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 28.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(36.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    // ЛЕВАЯ ПАНЕЛЬ: Close button + Обложка
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Верхняя строка левой панели: Кнопка закрытия
                        Row(
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExpressiveFilledTonalIconButton(
                                onClick = onClose,
                                restingCorner = 21.dp,
                                pressedCorner = 12.dp,
                                pressedScale = 1.08f,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Close", modifier = Modifier.size(26.dp))
                            }
                        }

                        // Обложка альбома (по центру)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (auraColor != null && isPlaying) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight(0.92f)
                                        .aspectRatio(1f)
                                        .scale(1.15f)
                                        .drawBehind {
                                            val brush = Brush.radialGradient(
                                                colors = listOf(
                                                    auraColor.copy(alpha = 0.35f),
                                                    auraColor.copy(alpha = 0.10f),
                                                    Color.Transparent
                                                ),
                                                center = Offset(size.width * 0.5f, size.height * 0.5f),
                                                radius = size.width / 1.5f
                                            )
                                            drawCircle(brush)
                                        }
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxHeight(0.92f)
                                    .aspectRatio(1f)
                                    .pointerInput(widthPx, prevCoverUrl, nextCoverUrl) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { isDragging = true },
                                            onDragEnd = {
                                                isDragging = false
                                                val threshold = widthPx * 0.2f
                                                coroutineScope.launch {
                                                    if (dragOffset.value > threshold && prevCoverUrl.isNotEmpty()) {
                                                        dragOffset.animateTo(totalOffsetPx, SalvationMotion.fastSpatialFloat())
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        getPlayer()?.seekToPrevious()
                                                    } else if (dragOffset.value < -threshold && nextCoverUrl.isNotEmpty()) {
                                                        dragOffset.animateTo(-totalOffsetPx, SalvationMotion.fastSpatialFloat())
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        getPlayer()?.seekToNext()
                                                    } else {
                                                        dragOffset.animateTo(0f, SalvationMotion.playfulSpatialFloat())
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                isDragging = false
                                                coroutineScope.launch { dragOffset.animateTo(0f, SalvationMotion.playfulSpatialFloat()) }
                                            }
                                        ) { change, dragAmount ->
                                            change.consume()
                                            coroutineScope.launch { dragOffset.snapTo(dragOffset.value + dragAmount) }
                                        }
                                    }
                                    .graphicsLayer {
                                        val dx = dragOffset.value
                                        val dragFrac = (kotlin.math.abs(dx) / widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                        val s = finalCoverScale * (1f - dragFrac * 0.08f)
                                        translationX = dx * 0.65f
                                        rotationZ = (dx / widthPx.coerceAtLeast(1f)) * 5f
                                        scaleX = s
                                        scaleY = s
                                        shadowElevation = if (visuallyPlaying) 16.dp.toPx() else 4.dp.toPx()
                                        shape = RoundedCornerShape(24.dp)
                                        clip = true
                                    },
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                AsyncImage(
                                    model = currentImageRequest,
                                    contentDescription = "Cover",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    // ПРАВАЯ ПАНЕЛЬ: Header (Chip + 3 dots) + Управление (или Текст Караоке)
                    if (showLyricsScreen) {
                        Surface(
                            modifier = Modifier
                                .weight(1.2f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(24.dp)),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            org.akanework.gramophone.ui.components.LyricsScreen(
                                trackTitle = trackTitle,
                                artistName = trackArtist,
                                coverUrl = coverUrl,
                                isPlaying = isPlaying,
                                lyricsResult = currentLyricsResult,
                                isLoading = isLyricsLoading,
                                isTranslating = isLyricsTranslating,
                                currentPositionMs = currentPosition.toLong(),
                                selectedSource = selectedLyricsSource,
                                dynamicArtworkColors = dynamicArtworkColors,
                                onSourceSelected = { newSource ->
                                    val shouldForce = newSource == selectedLyricsSource
                                    selectedLyricsSource = newSource
                                    loadLyrics(newSource, forceRefresh = shouldForce)
                                },
                                onPlayPauseToggle = {
                                    getPlayer()?.let { if (it.isPlaying) it.pause() else it.play() }
                                },
                                onSkipNext = { getPlayer()?.seekToNext() },
                                onSeekTo = { pos -> getPlayer()?.seekTo(pos) },
                                onDismiss = { showLyricsScreen = false },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1.2f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Верхняя строка правой панели: Чип источника + 3-точки меню (на одном уровне с Close)
                            Row(
                                modifier = Modifier.fillMaxWidth().height(42.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .expressiveClickable(pressedScale = 0.94f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            org.akanework.gramophone.ui.fragments.QueueBottomSheetFragment().show(this@MainActivity.supportFragmentManager, "QUEUE_SHEET")
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(sourceIcon),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = playingFrom,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 11.5.sp
                                            ),
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                ExpressiveFilledTonalIconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        org.akanework.gramophone.ui.fragments.PlayerMenuBottomSheet().show(this@MainActivity.supportFragmentManager, "PLAYER_MENU_SHEET")
                                    },
                                    restingCorner = 21.dp,
                                    pressedCorner = 12.dp,
                                    pressedScale = 1.08f,
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Icon(Icons.Rounded.MoreVert, "Menu", modifier = Modifier.size(20.dp))
                                }
                            }

                            // 1. Название и Артист
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                horizontalAlignment = Alignment.Start
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = trackTitle.ifEmpty { "Загрузка..." },
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = (-0.3).sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f, fill = false).basicMarquee()
                                    )

                                    val currentTrackId = getPlayer()?.currentMediaItem?.mediaId
                                    val isLosslessExtra = getPlayer()?.currentMediaItem?.mediaMetadata?.extras?.getBoolean("IS_LOSSLESS", false) ?: false
                                    val isLossless = org.akanework.gramophone.logic.lossless.LosslessStateManager.rememberIsTrackLossless(currentTrackId, isLosslessExtra)

                                    if (isLossless) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .expressiveClickable(pressedScale = 0.92f) { showAudioFidelitySheet = true }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_check_circle),
                                                    contentDescription = "Hi-Res FLAC",
                                                    modifier = Modifier.size(10.dp),
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Text(
                                                    text = "FLAC",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Black),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(2.dp))

                                Text(
                                    text = trackArtist.ifEmpty { "Ожидание" },
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // 2. Слайдер (изолирован от перекомпозиции всего плеера)
                            PlayerProgressSection(
                                positionProvider = { currentPosition },
                                durationProvider = { trackDuration },
                                isPlaying = isPlaying,
                                activeColor = dynamicArtworkColors?.accentColor ?: MaterialTheme.colorScheme.primary,
                                horizontalTimePadding = 6.dp,
                                onValueChange = { newValue ->
                                    currentPosition = newValue
                                    progressHandler.removeCallbacks(progressRunnable)
                                },
                                onValueChangeFinished = {
                                    getPlayer()?.seekTo(currentPosition.toLong())
                                    if (isPlaying) progressHandler.post(progressRunnable)
                                }
                            )

                            // 3. Экспрессивные соединенные кнопки воспроизведения (Landscape)
                            ExpressiveConnectedPlaybackRow(
                                isPlaying = isPlaying,
                                isLoading = (org.akanework.gramophone.logic.utils.SmartPlaybackManager.isResolving || getPlayer()?.playbackState == androidx.media3.common.Player.STATE_BUFFERING) && !isPlaying,
                                rowHeight = 60.dp,
                                basePlayWeight = 1.38f,
                                restingSideCorner = 24.dp,
                                pausedPlayCorner = 30.dp,
                                playingPlayCorner = 18.dp,
                                pressedPlayCorner = 14.dp,
                                sideContainerColor = dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f),
                                sideContentColor = dynamicArtworkColors?.playerOnContainer ?: MaterialTheme.colorScheme.onSurface,
                                playContainerColor = dynamicArtworkColors?.accentColor ?: MaterialTheme.colorScheme.primary,
                                playContentColor = dynamicArtworkColors?.playerOnPrimary ?: MaterialTheme.colorScheme.onPrimary,
                                sideIconSize = 28.dp,
                                playIconSize = 30.dp,
                                onPrev = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    getPlayer()?.seekToPrevious()
                                },
                                onPlayPause = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    getPlayer()?.let { if (it.isPlaying) it.pause() else it.play() }
                                },
                                onNext = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    getPlayer()?.seekToNext()
                                }
                            )

                            // 4. Сегментированная капсула
                            Surface(
                                shape = CircleShape,
                                color = dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SegmentedCapsuleBtn(
                                        icon = Icons.Rounded.Shuffle,
                                        isActive = isShuffle,
                                        activeBg = dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.primaryContainer,
                                        activeFg = dynamicArtworkColors?.playerOnActiveContainer ?: MaterialTheme.colorScheme.onPrimaryContainer,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            getPlayer()?.let { p ->
                                                val next = org.akanework.gramophone.logic.utils.ShuffleUtils.toggleShuffle(p, this@MainActivity)
                                                isShuffle = next
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )

                                    SegmentedCapsuleBtn(
                                        icon = if (repeatModeState == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                        isActive = repeatModeState != Player.REPEAT_MODE_OFF,
                                        activeBg = dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.primaryContainer,
                                        activeFg = dynamicArtworkColors?.playerOnActiveContainer ?: MaterialTheme.colorScheme.onPrimaryContainer,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            getPlayer()?.let { p ->
                                                val next = when (p.repeatMode) {
                                                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                                    Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
                                                    else -> Player.REPEAT_MODE_OFF
                                                }
                                                p.repeatMode = next
                                                repeatModeState = next
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )

                                    SegmentedCapsuleBtn(
                                        icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        isActive = isLiked,
                                        activeBg = dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.primaryContainer,
                                        activeFg = dynamicArtworkColors?.playerOnActiveContainer ?: MaterialTheme.colorScheme.onPrimaryContainer,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val curId = getPlayer()?.currentMediaItem?.mediaId
                                            if (!curId.isNullOrBlank()) {
                                                val newLiked = !isLiked
                                                isLiked = newLiked
                                                val api = org.akanework.gramophone.logic.api.NetworkClient.getApi(this@MainActivity)
                                                if (newLiked) {
                                                    LikeCache.add(curId, title = trackTitle, artist = trackArtist)
                                                    api.likeTrack(curId).enqueue(object : retrofit2.Callback<okhttp3.ResponseBody> {
                                                        override fun onResponse(call: retrofit2.Call<okhttp3.ResponseBody>, response: retrofit2.Response<okhttp3.ResponseBody>) {}
                                                        override fun onFailure(call: retrofit2.Call<okhttp3.ResponseBody>, t: Throwable) {
                                                            LikeCache.remove(curId, title = trackTitle, artist = trackArtist)
                                                            isLiked = false
                                                        }
                                                    })
                                                } else {
                                                    LikeCache.remove(curId, title = trackTitle, artist = trackArtist)
                                                    api.unlikeTrack(curId).enqueue(object : retrofit2.Callback<okhttp3.ResponseBody> {
                                                        override fun onResponse(call: retrofit2.Call<okhttp3.ResponseBody>, response: retrofit2.Response<okhttp3.ResponseBody>) {}
                                                        override fun onFailure(call: retrofit2.Call<okhttp3.ResponseBody>, t: Throwable) {
                                                            LikeCache.add(curId, title = trackTitle, artist = trackArtist)
                                                            isLiked = true
                                                        }
                                                    })
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )

                                    SegmentedCapsuleBtn(
                                        icon = Icons.Rounded.Lyrics,
                                        isActive = showLyricsScreen,
                                        activeBg = dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.primaryContainer,
                                        activeFg = dynamicArtworkColors?.playerOnActiveContainer ?: MaterialTheme.colorScheme.onPrimaryContainer,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val targetState = !showLyricsScreen
                                            showLyricsScreen = targetState
                                            if (targetState && currentLyricsResult == null && !isLyricsLoading) {
                                                loadLyrics()
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )

                                    SegmentedCapsuleBtn(
                                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                        isActive = false,
                                        activeBg = dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.primaryContainer,
                                        activeFg = dynamicArtworkColors?.playerOnActiveContainer ?: MaterialTheme.colorScheme.onPrimaryContainer,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            org.akanework.gramophone.ui.fragments.QueueBottomSheetFragment().show(this@MainActivity.supportFragmentManager, "QUEUE_SHEET")
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            } else {
                // 1. FULL HEADER (Portrait)
                val headerAlpha = ((fraction - 0.2f) / 0.8f).coerceIn(0f, 1f)
                if (headerAlpha > 0f) {
                    val (sourceIcon, playingFrom) = remember(trackTitle, trackArtist) {
                        val meta = getPlayer()?.currentMediaItem?.mediaMetadata
                        val fromExtra = meta?.extras?.getString("PLAYING_FROM")
                        val album = meta?.albumTitle?.toString()?.takeIf { it.isNotBlank() }

                        val raw = when {
                            !fromExtra.isNullOrBlank() && fromExtra != "Очередь" -> fromExtra
                            fromExtra == "Очередь" && album != null -> "Очередь ($album)"
                            !fromExtra.isNullOrBlank() -> fromExtra
                            album != null -> "Альбом: $album"
                            else -> "Медиатека"
                        }

                        val icon = when {
                            raw.startsWith("Альбом") || raw.contains("Альбом") -> R.drawable.ic_album
                            raw.startsWith("Артист") || raw.contains("Артист") -> R.drawable.ic_person
                            raw.startsWith("Плейлист") || raw.contains("Плейлист") -> R.drawable.ic_playlist_play
                            raw.startsWith("Волна") || raw.contains("Радио") -> R.drawable.ic_widget_wave
                            raw.startsWith("Избранное") -> R.drawable.ic_favorite
                            raw.startsWith("Поиск") -> R.drawable.ic_search
                            raw.startsWith("Статистика") -> R.drawable.ic_equalizer
                            raw.startsWith("Очередь") -> R.drawable.ic_playlist_play
                            else -> R.drawable.ic_library
                        }

                        Pair(icon, raw)
                    }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = fullHeaderTop, start = 16.dp, end = 16.dp)
                        .graphicsLayer {
                            alpha = headerAlpha
                            translationY = -24f * (1f - headerAlpha)
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Слева: "СЕЙЧАС ИГРАЕТ" и источник в гармоничной капсуле единой высоты (42dp)
                    Surface(
                        shape = CircleShape,
                        color = dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(end = 12.dp)
                            .height(42.dp)
                            .clip(CircleShape)
                            .expressiveClickable(pressedScale = 0.95f) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                org.akanework.gramophone.ui.fragments.QueueBottomSheetFragment().show(this@MainActivity.supportFragmentManager, "QUEUE_SHEET")
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Text(
                                text = "СЕЙЧАС ИГРАЕТ",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp,
                                    fontSize = 10.5.sp
                                ),
                                color = dynamicArtworkColors?.playerOnContainer?.copy(alpha = 0.7f) ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = dynamicArtworkColors?.playerOnContainer?.copy(alpha = 0.45f) ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                painter = painterResource(sourceIcon),
                                contentDescription = null,
                                tint = dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = playingFrom,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                ),
                                color = dynamicArtworkColors?.playerOnContainer ?: MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }

                    // Справа: Segmented Pill Group (Текст + 3 точки) в стиле референса
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        // 1. Кнопка текста (Lyrics)
                        PillSegmentButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val targetState = !showLyricsScreen
                                showLyricsScreen = targetState
                                if (targetState && currentLyricsResult == null && !isLyricsLoading) {
                                    loadLyrics()
                                }
                            },
                            position = PillPosition.START,
                            containerColor = if (showLyricsScreen) {
                                dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.primaryContainer
                            } else {
                                dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)
                            },
                            contentColor = if (showLyricsScreen) {
                                dynamicArtworkColors?.playerOnActiveContainer ?: MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                dynamicArtworkColors?.playerOnContainer ?: MaterialTheme.colorScheme.onSurface
                            },
                            width = 46.dp,
                            height = 42.dp,
                            cornerRadius = 21.dp,
                            innerRadius = 5.dp
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = "Текст песни",
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // 2. Кнопка опций (3 точки)
                        PillSegmentButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                org.akanework.gramophone.ui.fragments.PlayerMenuBottomSheet().show(this@MainActivity.supportFragmentManager, "PLAYER_MENU_SHEET")
                            },
                            position = PillPosition.END,
                            containerColor = dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f),
                            contentColor = dynamicArtworkColors?.playerOnContainer ?: MaterialTheme.colorScheme.onSurface,
                            width = 46.dp,
                            height = 42.dp,
                            cornerRadius = 21.dp,
                            innerRadius = 5.dp
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Меню",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // 2. MINI CONTROLS (Play/Pause, Next) - Segmented Pill
            val miniControlsAlpha = (1f - fraction * 2.8f).coerceIn(0f, 1f)
            if (miniControlsAlpha > 0f) {
                val miniEndPadding = miniStartX + 12.dp
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = miniTextY - 3.dp, end = miniEndPadding)
                        .graphicsLayer {
                            alpha = miniControlsAlpha
                            translationX = fraction * 20f
                        }
                ) {
                    val isLoading = (org.akanework.gramophone.logic.utils.SmartPlaybackManager.isResolving || getPlayer()?.playbackState == androidx.media3.common.Player.STATE_BUFFERING) && !isPlaying

                    // 1. Кнопка воспроизведения / паузы (START сегмент)
                    PillSegmentButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            getPlayer()?.let { if (it.isPlaying) it.pause() else it.play() }
                        },
                        position = PillPosition.START,
                        width = 46.dp,
                        height = 40.dp,
                        cornerRadius = 20.dp,
                        innerRadius = 5.dp,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        if (isLoading) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                strokeWidth = 2.2.dp
                            )
                        } else {
                            AnimatedContent(
                                targetState = isPlaying,
                                transitionSpec = {
                                    (scaleIn(SalvationMotion.buttonSpatialFloat(), initialScale = 0.65f) +
                                        fadeIn(SalvationMotion.buttonEffectsFloat())) togetherWith
                                        (scaleOut(SalvationMotion.buttonSpatialFloat(), targetScale = 0.65f) +
                                            fadeOut(SalvationMotion.buttonEffectsFloat()))
                                },
                                label = "miniPlayIcon"
                            ) { playing ->
                                Icon(
                                    painterResource(id = if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                                    contentDescription = "Play/Pause",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // 2. Кнопка следующего трека (END сегмент)
                    PillSegmentButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            getPlayer()?.seekToNext()
                        },
                        position = PillPosition.END,
                        width = 42.dp,
                        height = 40.dp,
                        cornerRadius = 20.dp,
                        innerRadius = 5.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Icon(
                            painterResource(id = R.drawable.ic_skip_next),
                            contentDescription = "Next",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // 3. SHARED COVER ARTWORK (Continuous Morphing size, position, radius)
            Box(
                modifier = Modifier
                    .offset(x = curCoverX, y = curCoverY)
                    .size(curCoverSize)
                    .then(
                        if (fraction > 0.85f) {
                            Modifier.pointerInput(widthPx, prevCoverUrl, nextCoverUrl) {
                                detectHorizontalDragGestures(
                                    onDragStart = { isDragging = true },
                                    onDragEnd = {
                                        isDragging = false
                                        val threshold = widthPx * 0.22f
                                        coroutineScope.launch {
                                            if (dragOffset.value > threshold && prevCoverUrl.isNotEmpty()) {
                                                dragOffset.animateTo(totalOffsetPx, SalvationMotion.fastSpatialFloat())
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                getPlayer()?.seekToPrevious()
                                            } else if (dragOffset.value < -threshold && nextCoverUrl.isNotEmpty()) {
                                                dragOffset.animateTo(-totalOffsetPx, SalvationMotion.fastSpatialFloat())
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                getPlayer()?.seekToNext()
                                            } else {
                                                dragOffset.animateTo(0f, SalvationMotion.playfulSpatialFloat())
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        isDragging = false
                                        coroutineScope.launch { dragOffset.animateTo(0f, SalvationMotion.playfulSpatialFloat()) }
                                    }
                                ) { change, dragAmount ->
                                    change.consume()
                                    coroutineScope.launch { dragOffset.snapTo(dragOffset.value + dragAmount) }
                                }
                            }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Aura (visible in mini state)
                if (auraColor != null && fraction < 0.4f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val pulse = auraPulseState?.value ?: 1f
                                scaleX = pulse
                                scaleY = pulse
                                rotationZ = auraRotationState?.value ?: 0f
                                alpha = (1f - fraction * 2.5f).coerceIn(0f, 1f)
                            }
                            .drawBehind {
                                val brush = Brush.radialGradient(
                                    colors = listOf(
                                        auraColor.copy(alpha = 0.25f),
                                        auraColor.copy(alpha = 0.08f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                                    radius = size.width / 1.8f
                                )
                                drawCircle(brush)
                            }
                    )
                }

                // Full Player Ambient Album Glow (PixelPlayer style)
                if (auraColor != null && fraction > 0.5f && isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val pulse = auraPulseState?.value ?: 1f
                                val s = 1.12f * (0.94f + 0.06f * pulse)
                                scaleX = s
                                scaleY = s
                                alpha = ((fraction - 0.5f) / 0.5f) * 0.42f
                            }
                            .drawBehind {
                                val brush = Brush.radialGradient(
                                    colors = listOf(
                                        auraColor.copy(alpha = 0.35f),
                                        auraColor.copy(alpha = 0.10f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                                    radius = size.width / 1.5f
                                )
                                drawCircle(brush)
                            }
                    )
                }

                val leftProgress = (-dragOffset.value / widthPx).coerceIn(0f, 1f)
                val rightProgress = (dragOffset.value / widthPx).coerceIn(0f, 1f)
                val maxProgress = maxOf(leftProgress, rightProgress)

                val dragScaleFactor = if (fraction > 0.85f) (1f - (maxProgress * 0.10f)) else 1f
                val dragAlphaFactor = if (fraction > 0.85f) (1f - (maxProgress * 0.42f)) else 1f

                if (fraction > 0.85f && prevCoverUrl.isNotEmpty() && prevImageRequest != null) {
                    val prevScale = 0.86f + (rightProgress * 0.14f)
                    val prevAlpha = 0.45f + (rightProgress * 0.55f)
                    AsyncImage(
                        model = prevImageRequest,
                        contentDescription = "Prev Cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = dragOffset.value - totalOffsetPx
                                scaleX = prevScale
                                scaleY = prevScale
                                alpha = prevAlpha
                                rotationZ = -3f * (1f - rightProgress)
                                shape = dynamicCoverShape
                                clip = true
                            }
                    )
                }

                AsyncImage(
                    model = currentImageRequest,
                    contentDescription = "Cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = if (fraction > 0.85f) dragOffset.value else 0f
                            val s = dragScaleFactor * (if (fraction > 0.85f) finalCoverScale else 1f)
                            scaleX = s
                            scaleY = s
                            rotationZ = if (fraction > 0.85f) (dragOffset.value / widthPx.coerceAtLeast(1f)) * 5f else 0f
                            alpha = dragAlphaFactor
                            shadowElevation = if (visuallyPlaying && fraction > 0.8f) (20.dp.toPx() * fraction) else 0f
                            shape = dynamicCoverShape
                            clip = true
                        }
                )

                if (fraction > 0.85f && nextCoverUrl.isNotEmpty() && nextImageRequest != null) {
                    val nextScale = 0.86f + (leftProgress * 0.14f)
                    val nextAlpha = 0.45f + (leftProgress * 0.55f)
                    AsyncImage(
                        model = nextImageRequest,
                        contentDescription = "Next Cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = dragOffset.value + totalOffsetPx
                                scaleX = nextScale
                                scaleY = nextScale
                                alpha = nextAlpha
                                rotationZ = 3f * (1f - leftProgress)
                                shape = dynamicCoverShape
                                clip = true
                            }
                    )
                }
            }

            // 4. SHARED TRACK TITLE & ARTIST (Continuous morphing position, typography, width)
            Column(
                modifier = Modifier
                    .offset(x = curTextX, y = curTextY)
                    .width(curTextWidth)
            ) {
                val titleFontSize = androidx.compose.ui.unit.lerp(15.sp, 24.sp, motionProgress)
                val titleLineHeight = androidx.compose.ui.unit.lerp(20.sp, 28.sp, motionProgress)
                val artistFontSize = androidx.compose.ui.unit.lerp(13.sp, 16.sp, motionProgress)
                val artistLineHeight = androidx.compose.ui.unit.lerp(16.sp, 22.sp, motionProgress)
                val textSpacing = androidx.compose.ui.unit.lerp(2.dp, 6.dp, motionProgress)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = trackTitle.ifEmpty { "Загрузка..." },
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = titleFontSize,
                            lineHeight = titleLineHeight,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.3).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false).basicMarquee(),
                        textAlign = TextAlign.Start
                    )

                    val currentTrackId = getPlayer()?.currentMediaItem?.mediaId
                    val isLosslessExtra = getPlayer()?.currentMediaItem?.mediaMetadata?.extras?.getBoolean("IS_LOSSLESS", false) ?: false
                    val isLossless = org.akanework.gramophone.logic.lossless.LosslessStateManager.rememberIsTrackLossless(currentTrackId, isLosslessExtra)

                    if (isLossless && fraction > 0.4f) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .graphicsLayer { alpha = ((fraction - 0.4f) / 0.6f).coerceIn(0f, 1f) }
                                .clip(RoundedCornerShape(6.dp))
                                .expressiveClickable(pressedScale = 0.92f) { showAudioFidelitySheet = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check_circle),
                                    contentDescription = "Hi-Res FLAC",
                                    modifier = Modifier.size(10.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "FLAC",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = 0.6.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(textSpacing))

                Text(
                    text = trackArtist.ifEmpty { "Ожидание" },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = artistFontSize,
                        lineHeight = artistLineHeight,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (fraction > 0.5f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.expressiveClickable(pressedScale = 0.96f) {
                        val artistId = getPlayer()?.currentMediaItem?.mediaMetadata?.extras?.getString("ARTIST_ID")
                        if (!artistId.isNullOrBlank()) {
                            startFragment(org.akanework.gramophone.ui.fragments.ArtistFragment.newInstance(artistId))
                            collapsePlayer()
                        }
                    }
                )
            }

            // 5. FULL PLAYER CONTROLS (Slider, Play/Pause, Shuffle, Loop, Like, Lyrics)
            val controlsProgress = ((fraction - 0.12f) / 0.88f).coerceIn(0f, 1f)
            if (controlsProgress > 0f) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = fullControlsY)
                        .padding(horizontal = 16.dp)
                        .graphicsLayer {
                            alpha = controlsProgress
                            translationY = 28f * (1f - controlsProgress)
                        }
                ) {
                    // Интерактивный баннер следующего трека (Next Track Pill с M3 Expressive пружиной)
                    AnimatedVisibility(
                        visible = showNextTrack && nextTrackName.isNotEmpty(),
                        enter = fadeIn(SalvationMotion.defaultEffectsFloat()) +
                            slideInVertically(SalvationMotion.defaultSpatialIntOffset()) { it / 2 } +
                            androidx.compose.animation.scaleIn(SalvationMotion.fastSpatialFloat(), initialScale = 0.90f),
                        exit = fadeOut(SalvationMotion.fastEffectsFloat()) +
                            slideOutVertically(SalvationMotion.defaultSpatialIntOffset()) { it / 2 } +
                            androidx.compose.animation.scaleOut(SalvationMotion.fastSpatialFloat(), targetScale = 0.90f)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .clip(CircleShape)
                                .expressiveClickable(pressedScale = 0.95f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    getPlayer()?.seekToNext()
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = null,
                                    tint = dynamicArtworkColors?.accentColor ?: MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "Далее: ",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                                    color = dynamicArtworkColors?.accentColor ?: MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = nextTrackName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = dynamicArtworkColors?.playerOnContainer ?: MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    PlayerProgressSection(
                        positionProvider = { currentPosition },
                        durationProvider = { trackDuration },
                        isPlaying = isPlaying,
                        activeColor = dynamicArtworkColors?.accentColor ?: MaterialTheme.colorScheme.primary,
                        sliderHeight = sliderHeight,
                        horizontalSliderPadding = 8.dp,
                        horizontalTimePadding = 24.dp,
                        onValueChange = { newValue ->
                            currentPosition = newValue
                            progressHandler.removeCallbacks(progressRunnable)
                        },
                        onValueChangeFinished = {
                            getPlayer()?.seekTo(currentPosition.toLong())
                            if (isPlaying) progressHandler.post(progressRunnable)
                        }
                    )

                    Spacer(modifier = Modifier.height(controlsToTimeGap))

                    // Экспрессивные соединенные кнопки Prev / Play-Pause / Next (M3 Expressive Connected Group)
                    ExpressiveConnectedPlaybackRow(
                        isPlaying = isPlaying,
                        isLoading = (org.akanework.gramophone.logic.utils.SmartPlaybackManager.isResolving || getPlayer()?.playbackState == androidx.media3.common.Player.STATE_BUFFERING) && !isPlaying,
                        rowHeight = 76.dp,
                        basePlayWeight = 1.55f,
                        restingSideCorner = 32.dp,
                        pausedPlayCorner = 38.dp,
                        playingPlayCorner = 22.dp,
                        pressedPlayCorner = 16.dp,
                        sideContainerColor = dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f),
                        sideContentColor = dynamicArtworkColors?.playerOnContainer ?: MaterialTheme.colorScheme.onSurface,
                        playContainerColor = dynamicArtworkColors?.accentColor ?: MaterialTheme.colorScheme.primary,
                        playContentColor = dynamicArtworkColors?.playerOnPrimary ?: MaterialTheme.colorScheme.onPrimary,
                        sideIconSize = 32.dp,
                        playIconSize = 38.dp,
                        modifier = Modifier.padding(horizontal = 4.dp),
                        onPrev = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            getPlayer()?.seekToPrevious()
                        },
                        onPlayPause = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            getPlayer()?.let { if (it.isPlaying) it.pause() else it.play() }
                        },
                        onNext = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            getPlayer()?.seekToNext()
                        }
                    )

                    Spacer(modifier = Modifier.height(actionsToControlsGap))

                    // Нижняя сегментированная группа 3 переключателей (PillSegmentButton)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Shuffle
                        val shuffleActiveBg = dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.primaryContainer
                        val shuffleInactiveBg = dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)
                        val shuffleBg by animateColorAsState(if (isShuffle) shuffleActiveBg else shuffleInactiveBg, SalvationMotion.buttonEffectsColor(), label = "shufBg")
                        val shuffleFg by animateColorAsState(
                            if (isShuffle) (dynamicArtworkColors?.playerOnActiveContainer ?: MaterialTheme.colorScheme.onPrimaryContainer)
                            else (dynamicArtworkColors?.playerOnContainer ?: MaterialTheme.colorScheme.onSurfaceVariant),
                            SalvationMotion.buttonEffectsColor(), label = "shufFg"
                        )
                        PillSegmentButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val p = getPlayer() ?: return@PillSegmentButton
                                val next = org.akanework.gramophone.logic.utils.ShuffleUtils.toggleShuffle(p, this@MainActivity)
                                isShuffle = next
                            },
                            position = PillPosition.START,
                            containerColor = shuffleBg,
                            contentColor = shuffleFg,
                            modifier = Modifier.weight(1f),
                            width = null,
                            height = 52.dp,
                            cornerRadius = 26.dp,
                            innerRadius = 6.dp
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = "Shuffle",
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        // 2. Loop (reactive repeatModeState!)
                        val loopActiveBg = dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.secondaryContainer
                        val loopInactiveBg = dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)
                        val isLoopActive = repeatModeState != androidx.media3.common.Player.REPEAT_MODE_OFF
                        val loopBg by animateColorAsState(if (isLoopActive) loopActiveBg else loopInactiveBg, SalvationMotion.buttonEffectsColor(), label = "loopBg")
                        val loopFg by animateColorAsState(
                            if (isLoopActive) (dynamicArtworkColors?.playerOnActiveContainer ?: MaterialTheme.colorScheme.onSecondaryContainer)
                            else (dynamicArtworkColors?.playerOnContainer ?: MaterialTheme.colorScheme.onSurfaceVariant),
                            SalvationMotion.buttonEffectsColor(), label = "loopFg"
                        )
                        PillSegmentButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val p = getPlayer() ?: return@PillSegmentButton
                                val newMode = when (p.repeatMode) {
                                    androidx.media3.common.Player.REPEAT_MODE_OFF -> androidx.media3.common.Player.REPEAT_MODE_ALL
                                    androidx.media3.common.Player.REPEAT_MODE_ALL -> androidx.media3.common.Player.REPEAT_MODE_ONE
                                    else -> androidx.media3.common.Player.REPEAT_MODE_OFF
                                }
                                p.repeatMode = newMode
                                repeatModeState = newMode
                                isLoop = newMode != androidx.media3.common.Player.REPEAT_MODE_OFF
                            },
                            position = PillPosition.MIDDLE,
                            containerColor = loopBg,
                            contentColor = loopFg,
                            modifier = Modifier.weight(1f),
                            width = null,
                            height = 52.dp,
                            cornerRadius = 26.dp,
                            innerRadius = 6.dp
                        ) {
                            AnimatedContent(
                                targetState = repeatModeState == androidx.media3.common.Player.REPEAT_MODE_ONE,
                                transitionSpec = {
                                    (scaleIn(SalvationMotion.fastSpatialFloat(), initialScale = 0.65f) + fadeIn(SalvationMotion.fastEffectsFloat())) togetherWith
                                        (scaleOut(SalvationMotion.fastSpatialFloat(), targetScale = 0.65f) + fadeOut(SalvationMotion.fastEffectsFloat()))
                                },
                                label = "repeatIcon"
                            ) { isOne ->
                                Icon(
                                    imageVector = if (isOne) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                    contentDescription = "Repeat",
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        // 3. Favorite with playful burst pop
                        val likeActiveBg = dynamicArtworkColors?.playerActiveContainer ?: MaterialTheme.colorScheme.tertiaryContainer
                        val likeInactiveBg = dynamicArtworkColors?.playerContainer ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)
                        val likeBg by animateColorAsState(if (isLiked) likeActiveBg else likeInactiveBg, SalvationMotion.fastEffectsColor(), label = "likeBg")
                        val likeFg by animateColorAsState(
                            if (isLiked) (dynamicArtworkColors?.playerOnActiveContainer ?: MaterialTheme.colorScheme.onTertiaryContainer)
                            else (dynamicArtworkColors?.playerOnContainer ?: MaterialTheme.colorScheme.onSurfaceVariant),
                            SalvationMotion.fastEffectsColor(), label = "likeFg"
                        )
                        val heartBurst = remember { Animatable(1f) }
                        LaunchedEffect(isLiked) {
                            if (isLiked) {
                                heartBurst.snapTo(0.76f)
                                heartBurst.animateTo(1.26f, SalvationMotion.fastSpatialFloat())
                                heartBurst.animateTo(1f, SalvationMotion.playfulSpatialFloat())
                            }
                        }
                        PillSegmentButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val currentTrackId = getPlayer()?.currentMediaItem?.mediaId ?: return@PillSegmentButton
                                if (currentTrackId.isEmpty()) return@PillSegmentButton
                                val newLikeState = !isLiked
                                isLiked = newLikeState
                                if (newLikeState) LikeCache.add(currentTrackId, title = trackTitle, artist = trackArtist) else LikeCache.remove(currentTrackId, title = trackTitle, artist = trackArtist)
                                coroutineScope.launch(Dispatchers.IO) {
                                    try {
                                        val api = org.akanework.gramophone.logic.api.NetworkClient.getApi(this@MainActivity)
                                        if (newLikeState) api.likeTrack(currentTrackId).execute() else api.unlikeTrack(currentTrackId).execute()
                                    } catch (_: Exception) {}
                                }
                            },
                            position = PillPosition.END,
                            containerColor = likeBg,
                            contentColor = likeFg,
                            modifier = Modifier.weight(1f),
                            width = null,
                            height = 52.dp,
                            cornerRadius = 26.dp,
                            innerRadius = 6.dp
                        ) {
                            AnimatedContent(
                                targetState = isLiked,
                                transitionSpec = {
                                    (scaleIn(SalvationMotion.fastSpatialFloat(), initialScale = 0.65f) + fadeIn(SalvationMotion.fastEffectsFloat())) togetherWith
                                        (scaleOut(SalvationMotion.fastSpatialFloat(), targetScale = 0.65f) + fadeOut(SalvationMotion.fastEffectsFloat()))
                                },
                                label = "playerLikeIcon"
                            ) { liked ->
                                Icon(
                                    imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    modifier = Modifier
                                        .size(24.dp)
                                        .graphicsLayer {
                                            val b = heartBurst.value
                                            scaleX = b
                                            scaleY = b
                                        }
                                )
                            }
                        }
                    }
                }
            }

            // 6. LYRICS FULLSCREEN OVERLAY
            androidx.compose.animation.AnimatedVisibility(
                visible = showLyricsScreen,
                enter = androidx.compose.animation.fadeIn(SalvationMotion.fastEffectsFloat()) +
                        androidx.compose.animation.slideInVertically(
                            animationSpec = SalvationMotion.defaultSpatialIntOffset(),
                            initialOffsetY = { it }
                        ) +
                        androidx.compose.animation.scaleIn(
                            animationSpec = SalvationMotion.defaultSpatialFloat(),
                            initialScale = 0.93f
                        ),
                exit = androidx.compose.animation.fadeOut(SalvationMotion.fastEffectsFloat()) +
                       androidx.compose.animation.slideOutVertically(
                           animationSpec = SalvationMotion.defaultSpatialIntOffset(),
                           targetOffsetY = { it }
                       ) +
                       androidx.compose.animation.scaleOut(
                           animationSpec = SalvationMotion.defaultSpatialFloat(),
                           targetScale = 0.93f
                       )
            ) {
                org.akanework.gramophone.ui.components.LyricsScreen(
                    trackTitle = trackTitle,
                    artistName = trackArtist,
                    coverUrl = coverUrl,
                    isPlaying = isPlaying,
                    lyricsResult = currentLyricsResult,
                    isLoading = isLyricsLoading,
                    isTranslating = isLyricsTranslating,
                    currentPositionMs = currentPosition.toLong(),
                    selectedSource = selectedLyricsSource,
                    dynamicArtworkColors = dynamicArtworkColors,
                    onSourceSelected = { newSource ->
                        val shouldForce = newSource == selectedLyricsSource
                        selectedLyricsSource = newSource
                        loadLyrics(newSource, forceRefresh = shouldForce)
                    },
                    onPlayPauseToggle = {
                        getPlayer()?.let { if (it.isPlaying) it.pause() else it.play() }
                    },
                    onSkipNext = {
                        getPlayer()?.seekToNext()
                    },
                    onSeekTo = { pos ->
                        getPlayer()?.seekTo(pos)
                    },
                    onDismiss = {
                        showLyricsScreen = false
                    }
                )
            }
            }
        }
    }

    @Composable
    private fun SegmentedCapsuleBtn(
        icon: androidx.compose.ui.graphics.vector.ImageVector,
        isActive: Boolean,
        activeBg: Color,
        activeFg: Color,
        onClick: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val containerColor by animateColorAsState(
            targetValue = if (isActive) activeBg else Color.Transparent,
            animationSpec = SalvationMotion.buttonEffectsColor(),
            label = "segContainer"
        )
        val contentColor by animateColorAsState(
            targetValue = if (isActive) activeFg else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = SalvationMotion.buttonEffectsColor(),
            label = "segContent"
        )

        Surface(
            shape = CircleShape,
            color = containerColor,
            modifier = modifier
                .fillMaxHeight()
                .clip(CircleShape)
                .expressiveClickable(pressedScale = 0.92f, onClick = onClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }

    @Composable
    private fun PlayerProgressSection(
        positionProvider: () -> Float,
        durationProvider: () -> Float,
        isPlaying: Boolean,
        activeColor: Color,
        sliderHeight: androidx.compose.ui.unit.Dp? = null,
        horizontalSliderPadding: androidx.compose.ui.unit.Dp = 0.dp,
        horizontalTimePadding: androidx.compose.ui.unit.Dp = 6.dp,
        onValueChange: (Float) -> Unit,
        onValueChangeFinished: () -> Unit
    ) {
        val pos = positionProvider()
        val dur = durationProvider()
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (sliderHeight != null) Modifier.height(sliderHeight) else Modifier)
                    .padding(horizontal = horizontalSliderPadding)
            ) {
                SquigglySlider(
                    position = pos,
                    duration = dur,
                    isPlaying = isPlaying,
                    activeColor = activeColor,
                    onValueChange = onValueChange,
                    onValueChangeFinished = onValueChangeFinished
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalTimePadding),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    formatTime(pos.toLong()),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    formatTime(dur.toLong()),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    @Composable
    private fun ExpressiveConnectedPlaybackRow(
        isPlaying: Boolean,
        isLoading: Boolean,
        rowHeight: androidx.compose.ui.unit.Dp,
        basePlayWeight: Float,
        restingSideCorner: androidx.compose.ui.unit.Dp,
        pausedPlayCorner: androidx.compose.ui.unit.Dp,
        playingPlayCorner: androidx.compose.ui.unit.Dp,
        pressedPlayCorner: androidx.compose.ui.unit.Dp,
        sideContainerColor: Color,
        sideContentColor: Color,
        playContainerColor: Color,
        playContentColor: Color,
        sideIconSize: androidx.compose.ui.unit.Dp,
        playIconSize: androidx.compose.ui.unit.Dp,
        modifier: Modifier = Modifier,
        onPrev: () -> Unit,
        onPlayPause: () -> Unit,
        onNext: () -> Unit
    ) {
        val prevInteraction = remember { MutableInteractionSource() }
        val playInteraction = remember { MutableInteractionSource() }
        val nextInteraction = remember { MutableInteractionSource() }

        val prevPressed by rememberExpressivePressedState(prevInteraction, minPressDurationMs = 165L)
        val playPressed by rememberExpressivePressedState(playInteraction, minPressDurationMs = 165L)
        val nextPressed by rememberExpressivePressedState(nextInteraction, minPressDurationMs = 165L)

        // Neighbor-push M3 Expressive button group physics
        val prevWeight by animateFloatAsState(
            targetValue = when {
                prevPressed -> 1.24f
                playPressed || nextPressed -> 0.90f
                else -> 1f
            },
            animationSpec = SalvationMotion.buttonSpatialFloat(),
            label = "prevWeight"
        )
        val playWeight by animateFloatAsState(
            targetValue = when {
                playPressed -> basePlayWeight + 0.28f
                prevPressed || nextPressed -> (basePlayWeight - 0.14f).coerceAtLeast(1.1f)
                else -> basePlayWeight
            },
            animationSpec = SalvationMotion.buttonSpatialFloat(),
            label = "playWeight"
        )
        val nextWeight by animateFloatAsState(
            targetValue = when {
                nextPressed -> 1.24f
                playPressed || prevPressed -> 0.90f
                else -> 1f
            },
            animationSpec = SalvationMotion.buttonSpatialFloat(),
            label = "nextWeight"
        )

        // True Play/Pause superellipse shape morphing (circle paused -> squircle playing -> compact pressed)
        val playCornerState = animateDpAsState(
            targetValue = when {
                playPressed -> pressedPlayCorner
                isPlaying -> playingPlayCorner
                else -> pausedPlayCorner
            },
            animationSpec = SalvationMotion.playfulSpatialDp(),
            label = "playMorphCorner"
        )
        val sideCornerPrevState = animateDpAsState(
            targetValue = if (prevPressed) 16.dp else restingSideCorner,
            animationSpec = SalvationMotion.buttonSpatialDp(),
            label = "prevCorner"
        )
        val sideCornerNextState = animateDpAsState(
            targetValue = if (nextPressed) 16.dp else restingSideCorner,
            animationSpec = SalvationMotion.buttonSpatialDp(),
            label = "nextCorner"
        )

        val playShape = remember(playCornerState) {
            org.akanework.gramophone.ui.components.motion.DynamicUniformRoundedShape(playCornerState)
        }
        val prevShape = remember(sideCornerPrevState) {
            org.akanework.gramophone.ui.components.motion.DynamicUniformRoundedShape(sideCornerPrevState)
        }
        val nextShape = remember(sideCornerNextState) {
            org.akanework.gramophone.ui.components.motion.DynamicUniformRoundedShape(sideCornerNextState)
        }

        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(rowHeight),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onPrev,
                shape = prevShape,
                color = sideContainerColor,
                contentColor = sideContentColor,
                interactionSource = prevInteraction,
                modifier = Modifier
                    .weight(prevWeight)
                    .fillMaxHeight()
                    .expressivePressScale(prevInteraction, pressedScale = 0.93f)
                    .clip(prevShape)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        "Prev",
                        modifier = Modifier.size(sideIconSize),
                        tint = sideContentColor
                    )
                }
            }

            Surface(
                onClick = onPlayPause,
                shape = playShape,
                color = playContainerColor,
                contentColor = playContentColor,
                interactionSource = playInteraction,
                modifier = Modifier
                    .weight(playWeight)
                    .fillMaxHeight()
                    .expressivePressScale(playInteraction, pressedScale = 1.05f)
                    .clip(playShape)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = when {
                            isLoading -> 0
                            isPlaying -> 1
                            else -> 2
                        },
                        transitionSpec = {
                            (scaleIn(SalvationMotion.buttonSpatialFloat(), initialScale = 0.65f) +
                                fadeIn(SalvationMotion.buttonEffectsFloat())) togetherWith
                                (scaleOut(SalvationMotion.buttonSpatialFloat(), targetScale = 0.65f) +
                                    fadeOut(SalvationMotion.buttonEffectsFloat()))
                        },
                        label = "heroPlayIcon"
                    ) { state ->
                        when (state) {
                            0 -> CircularProgressIndicator(
                                modifier = Modifier.size(playIconSize * 0.88f),
                                color = playContentColor,
                                strokeWidth = 3.5.dp
                            )
                            1 -> Icon(
                                painterResource(id = R.drawable.ic_pause),
                                contentDescription = "Pause",
                                tint = playContentColor,
                                modifier = Modifier.size(playIconSize)
                            )
                            else -> Icon(
                                painterResource(id = R.drawable.ic_play),
                                contentDescription = "Play",
                                tint = playContentColor,
                                modifier = Modifier.size(playIconSize)
                            )
                        }
                    }
                }
            }

            Surface(
                onClick = onNext,
                shape = nextShape,
                color = sideContainerColor,
                contentColor = sideContentColor,
                interactionSource = nextInteraction,
                modifier = Modifier
                    .weight(nextWeight)
                    .fillMaxHeight()
                    .expressivePressScale(nextInteraction, pressedScale = 0.93f)
                    .clip(nextShape)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        "Next",
                        modifier = Modifier.size(sideIconSize),
                        tint = sideContentColor
                    )
                }
            }
        }
    }

    private fun formatTime(ms: Long): String {
        if (ms < 0) return "0:00"
        val seconds = (ms / 1000) % 60
        val minutes = (ms / 1000) / 60
        return String.format("%d:%02d", minutes, seconds)
    }

    // 🔥 НАВИГАЦИЯ МЕЖДУ ВКЛАДКАМИ С СОХРАНЕНИЕМ НЕЗАВИСИМЫХ СТЕКОВ
    fun switchTab(tab: AppTab) {
        if (currentBottomTab == tab) {
            // Если повторно нажали на ту же вкладку — возвращаемся к корню этой вкладки
            val stack = tabBackStacks[tab]
            if (!stack.isNullOrEmpty()) {
                supportFragmentManager.commit(allowStateLoss = true) {
                    setReorderingAllowed(true)
                    stack.forEach { tag ->
                        supportFragmentManager.findFragmentByTag(tag)?.let { remove(it) }
                    }
                }
                stack.clear()
            }
            return
        }

        val nextStack = tabBackStacks[tab]

        supportFragmentManager.commit(allowStateLoss = true) {
            setReorderingAllowed(true)
            // Прячем все фрагменты оверлей-контейнера, чтобы не перекрывать экран
            supportFragmentManager.fragments.forEach { frag ->
                if (frag.id == R.id.container && frag.isVisible) {
                    frag.exitTransition = com.google.android.material.transition.MaterialFadeThrough().apply {
                        duration = 240L
                    }
                    hide(frag)
                }
            }
            // Показываем верхний экран целевой вкладки (если он был открыт)
            if (!nextStack.isNullOrEmpty()) {
                supportFragmentManager.findFragmentByTag(nextStack.last())?.let {
                    it.enterTransition = com.google.android.material.transition.MaterialFadeThrough().apply {
                        duration = 260L
                    }
                    show(it)
                }
            }
        }

        currentBottomTab = tab
        updateBottomNavVisibility()

        if (mainPager.currentItem != tab.ordinal) {
            mainPager.setCurrentItem(tab.ordinal, true)
        }
    }

    // 🔥 ФУНКЦИЯ startFragment КЛАДЕТ ФРАГМЕНТ В СТЕК ТЕКУЩЕЙ ВКЛАДКИ
    fun startFragment(frag: Fragment, sharedView: View? = null, transName: String? = null, args: (Bundle.() -> Unit)? = null) {
        val currentTab = currentBottomTab
        val stack = tabBackStacks[currentTab] ?: mutableListOf()
        val tag = "tab_${currentTab.name}_${System.currentTimeMillis()}_${stack.size}"

        supportFragmentManager.commit(allowStateLoss = true) {
            setReorderingAllowed(true)
            frag.enterTransition = SalvationMotion.createExpressiveSharedAxis(com.google.android.material.transition.MaterialSharedAxis.Z, true)
            frag.returnTransition = SalvationMotion.createExpressiveSharedAxis(com.google.android.material.transition.MaterialSharedAxis.Z, false)

            if (stack.isNotEmpty()) {
                val prevTag = stack.last()
                val prevFrag = supportFragmentManager.findFragmentByTag(prevTag)
                if (prevFrag != null) {
                    prevFrag.exitTransition = SalvationMotion.createExpressiveSharedAxis(com.google.android.material.transition.MaterialSharedAxis.Z, true)
                    prevFrag.reenterTransition = SalvationMotion.createExpressiveSharedAxis(com.google.android.material.transition.MaterialSharedAxis.Z, false)
                    hide(prevFrag)
                }
            }

            add(R.id.container, frag.apply { args?.let { arguments = Bundle().apply(it) } }, tag)
        }
        stack.add(tag)
        updateBottomNavVisibility()
    }

    @OptIn(FlowPreview::class)
    fun addToPlaylistDialog(song: File?) {
        if (song == null) {
            Toast.makeText(this@MainActivity, getString(R.string.edit_playlist_failed, "song == null"), Toast.LENGTH_LONG).show()
            return
        }
        val playlists = runBlocking { reader.playlistListFlow.first().filter { it.id != null } }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.add_to_playlist)
            .setIcon(R.drawable.ic_playlist_play)
            .setItems((playlists.map { it.title ?: it.path?.absolutePath ?: it.id.toString() } + getString(R.string.create_playlist)).toTypedArray()) { _, item ->
                if (playlists.size == item) {
                    PlaylistAdapter.playlistNameDialog(this, R.string.create_playlist, "") { name ->
                        CoroutineScope(Dispatchers.Default).launch {
                            val f = try { ItemManipulator.createPlaylist(this@MainActivity, name) } catch (e: Exception) { return@launch }
                            try { ItemManipulator.setPlaylistContent(this@MainActivity, f, listOf(song)) } catch (e: Exception) {}
                        }
                    }
                    return@setItems
                }
                val pl = playlists[item]
                setPlaylist(pl.path!!, ContentUris.withAppendedId(@Suppress("deprecation") MediaStore.Audio.Playlists.getContentUri("external"), pl.id!!), true, listOf(song))
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> }
            .show()
    }

    fun setPlaylist(playlist: File, uri: Uri, addToEnd: Boolean, songs: List<File>) {
        setPlaylist(playlist, uri, addToEnd, ArrayList(songs.map { it.absolutePath }))
    }

    fun setPlaylist(playlist: File, uri: Uri, addToEnd: Boolean, songs: ArrayList<String>) {
        val data = Bundle().apply {
            putBoolean("AddToEnd", addToEnd)
            putStringArrayList("Songs", songs)
            putString("PlaylistPath", playlist.absolutePath)
        }
        CoroutineScope(Dispatchers.Default).launch {
            if (ItemManipulator.needRequestWrite(this@MainActivity, uri)) {
                pendingRequest = data
                val pendingIntent = MediaStore.createWriteRequest(contentResolver, listOf(uri))
                addToPlaylistIntentSender.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            } else doAddToPlaylist(RESULT_OK, data)
        }
    }

    fun runIntentForDelete(intent: Intent, bundle: Bundle) {
        try {
            intentDelete.launch(intent)
            pendingDeleteRequest = bundle
        } catch (e: ActivityNotFoundException) {
            CoroutineScope(Dispatchers.Default).launch { ItemManipulator.continueDeleteFromIntent(this@MainActivity, RESULT_CANCELED, Intent(), bundle) }
        }
    }

    fun runIntentForDelete(intent: IntentSender, bundle: Bundle) {
        try {
            intentSenderDelete.launch(IntentSenderRequest.Builder(intent).build())
            pendingDeleteRequest = bundle
        } catch (e: ActivityNotFoundException) {
            CoroutineScope(Dispatchers.Default).launch { ItemManipulator.continueDeleteFromPendingIntent(this@MainActivity, RESULT_CANCELED, bundle) }
        }
    }

    private suspend fun doAddToPlaylist(resultCode: Int, data: Bundle) {
        if (resultCode == RESULT_OK) {
            val add = data.getBoolean("AddToEnd")
            val path = File(data.getString("PlaylistPath")!!)
            val songs = data.getStringArrayList("Songs")!!.map { File(it) }
            try {
                if (add) ItemManipulator.addToPlaylist(this@MainActivity, path, songs)
                else ItemManipulator.setPlaylistContent(this@MainActivity, path, songs)
            } catch (e: Exception) {}
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (pendingRequest != null) outState.putBundle("AddToPlaylistPendingRequest", pendingRequest)
        if (pendingDeleteRequest != null) outState.putBundle("DeletePendingRequest", pendingDeleteRequest)
    }

    private fun doPlayFromIntent(intent: Intent) {
        intent.extras?.getString(PLAYBACK_AUTO_PLAY_ID)?.let { id ->
            val pos = intent.extras?.getLong(PLAYBACK_AUTO_PLAY_POSITION, C.TIME_UNSET) ?: C.TIME_UNSET
            controllerViewModel.addControllerCallback(lifecycle) { controller, _ ->
                CoroutineScope(Dispatchers.Main).launch {
                    withContext(Dispatchers.Default) {
                        val col = reader.idMapFlow.firstOrNull()
                        id.toLongOrNull()?.let { col?.get(it) }
                    }.let { mediaItem ->
                        if (mediaItem != null) {
                            controller.setMediaItem(mediaItem, pos)
                            controller.prepare()
                            controller.play()
                        }
                    }
                }
                dispose()
            }
        }
        if (intent.action == Intent.ACTION_SEARCH || intent.action == "com.google.android.gms.actions.SEARCH_ACTION") {
            startFragment(SearchFragment()) { Bundle().apply { putString("query", intent.getStringExtra(SearchManager.QUERY)) } }
        }
    }

    fun updateLibrary(then: (() -> Unit)? = null) {
        if (!ready) handler.postDelayed(reportFullyDrawnRunnable, 2000)
        CoroutineScope(Dispatchers.Default).launch {
            this@MainActivity.gramophoneApplication.reader.refresh()
            withContext(Dispatchers.Main) { onLibraryLoaded(); then?.let { it() } }
        }
    }

    override fun reportFullyDrawn() {
        handler.removeCallbacks(reportFullyDrawnRunnable)
        ready = true
        Choreographer.getInstance().postFrameCallback {
            handler.postAtFrontOfQueueAsync { try { super.reportFullyDrawn() } catch (e: Exception) {} }
        }
    }

    @RequiresApi(23)
    override fun onProvideAssistContent(outContent: AssistContent?) {
        super.onProvideAssistContent(outContent)
        val instance = getPlayer()
        if (instance != null && outContent != null) {
            try {
                val item = instance.currentMediaItem
                val uri = item?.requestMetadata?.mediaUri ?: item?.localConfiguration?.uri
                val contentUri = if (uri?.scheme == "file") FileProvider.getUriForFile(this, "$packageName.fileProvider", File(uri.path!!)) else uri
                if (contentUri != null) outContent.clipData = ClipData.newUri(contentResolver, item?.mediaMetadata?.title ?: "", contentUri)
            } catch (e: Exception) {}
        }
    }

    fun onLibraryLoaded() { doPlayFromIntent(intent) }
    fun maybeReportFullyDrawn() { if (!ready) reportFullyDrawn() }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_READ_MEDIA_AUDIO) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) updateLibrary()
            else {
                maybeReportFullyDrawn()
                Toast.makeText(this, getString(R.string.grant_audio), Toast.LENGTH_LONG).show()
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { setData("package:$packageName".toUri()) }
                startActivity(intent)
                finish()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isForeground = true
        getPlayer()?.let { player -> updatePlayerUI(player) }
        progressHandler.removeCallbacks(progressRunnable)
        progressHandler.post(progressRunnable)
    }

    override fun onResume() {
        super.onResume()
        if (!org.akanework.gramophone.logic.api.AuthManager.isAuthorized(this)) {
            org.akanework.gramophone.logic.api.AuthManager.clearToken(this)
            val intent = Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
            return
        }
        isForeground = true
        getPlayer()?.let { player -> updatePlayerUI(player) }
        progressHandler.removeCallbacks(progressRunnable)
        progressHandler.post(progressRunnable)
    }

    override fun onPause() {
        super.onPause()
        isForeground = false
        progressHandler.removeCallbacks(progressRunnable)
    }

    override fun onStop() {
        super.onStop()
        isForeground = false
        progressHandler.removeCallbacks(progressRunnable)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            imageLoader.memoryCache?.clear()
        }
    }

    override fun onDestroy() {
        isForeground = false
        if (needsMissingOnDestroyCallWorkarounds() && (getPlayer()?.playWhenReady != true || getPlayer()?.mediaItemCount == 0)) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        }
        super.onDestroy()
        imageLoader.memoryCache?.clear()
        progressHandler.removeCallbacks(progressRunnable)
    }

    fun getPlayer() = controllerViewModel.get()
    inline val reader get() = gramophoneApplication.reader

    private fun setupMiniPlayer(controller: MediaController) {
        updatePlayerUI(controller)
        controller.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = updatePlayerUI(controller)
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = updatePlayerUI(controller)
            override fun onIsPlayingChanged(isPlayingChanged: Boolean) {
                updatePlayerUI(controller)
                if (isPlayingChanged) progressHandler.post(progressRunnable) else progressHandler.removeCallbacks(progressRunnable)
            }
            override fun onPlaybackStateChanged(playbackState: Int) = updatePlayerUI(controller)
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { isShuffle = shuffleModeEnabled }
            override fun onRepeatModeChanged(repeatMode: Int) {
                repeatModeState = repeatMode
                isLoop = repeatMode != Player.REPEAT_MODE_OFF
            }
        })
    }

    private fun updatePlayerUI(controller: MediaController) {
        if (controller.currentMediaItem == null) {
            miniPlayerVisible = false
            return
        }
        miniPlayerVisible = true
        val metadata = controller.mediaMetadata
        trackTitle = metadata.title?.toString() ?: "Неизвестный трек"
        trackArtist = metadata.artist?.toString() ?: "Неизвестный артист"
        isPlaying = controller.isPlaying
        isBuffering = controller.playbackState == Player.STATE_BUFFERING

        val trackId = controller.currentMediaItem?.mediaId ?: ""
        isLiked = LikeCache.isLiked(trackId, title = trackTitle, artist = trackArtist)

        android.util.Log.d("SalvationLike", "Cache keys: ${LikeCache.likedTracks.take(10)}, type is ${LikeCache.likedTracks.firstOrNull()?.let { it::class.simpleName }}")
        android.util.Log.d("SalvationLike", "updatePlayerUI: trackId='$trackId', isLiked_state=$isLiked, isPlaying=$isPlaying")

        isShuffle = controller.shuffleModeEnabled
        repeatModeState = controller.repeatMode
        isLoop = controller.repeatMode != Player.REPEAT_MODE_OFF

        val originalUri = metadata.artworkUri?.toString() ?: ""
        val resolvedCover = org.akanework.gramophone.logic.utils.CoverUtils.getBestCover(
            originalUri,
            org.akanework.gramophone.logic.utils.exoplayer.ClientTrackResolver.getTrackCover(trackId)
        ) ?: ""
        coverUrl = org.akanework.gramophone.logic.utils.CoverUtils.upgradeCoverQuality(resolvedCover) ?: ""

        val currentId = controller.currentMediaItem?.mediaId
        val dynamicDur = currentId?.let { org.akanework.gramophone.logic.GramophonePlaybackService.getTrackDuration(it) }
        val rawDur = if (controller.duration > 0) controller.duration else (controller.currentMediaItem?.mediaMetadata?.durationMs ?: dynamicDur)
        val dur = if (rawDur != null && rawDur > 0) rawDur.toFloat() else 1f
        trackDuration = dur
        currentPosition = controller.currentPosition.toFloat().coerceIn(0f, dur)
    }

    private fun applyPhysicalShuffle(player: MediaController) {
        org.akanework.gramophone.logic.utils.ShuffleUtils.applyPhysicalShuffle(player, this)
    }

    private fun syncLikedTracksCache() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                android.util.Log.d("SalvationLike", "Начинаем фоновую синхронизацию лайков...")
                val tracks = org.akanework.gramophone.logic.api.NetworkClient.fetchAllFavorites(this@MainActivity)

                LikeCache.clear()
                tracks.forEach { track ->
                    LikeCache.add(track.id, track.sourceId, track.title, track.artist)
                }

                android.util.Log.d("SalvationLike", "Синхронизация успешна! В кэш загружено ${LikeCache.likedTracks.size} ключей и ${LikeCache.likedSignatures.size} сигнатур для ${tracks.size} треков.")

                withContext(Dispatchers.Main) {
                    getPlayer()?.let { updatePlayerUI(it) }
                }
            } catch (e: Exception) {
                android.util.Log.e("SalvationLike", "Эксепшен при загрузке кэша лайков: ${e.message}", e)
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        val player = getPlayer()
        if (player != null) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_SPACE -> {
                    if (currentFocus !is android.widget.EditText) {
                        if (player.isPlaying) player.pause() else player.play()
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    player.seekToNext()
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    player.seekToPrevious()
                    return true
                }
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (event?.isCtrlPressed == true) {
                        player.seekToNext()
                        return true
                    } else if (currentFocus !is android.widget.EditText) {
                        val newPos = (player.currentPosition + 5000L).coerceAtMost(player.duration.coerceAtLeast(0L))
                        player.seekTo(newPos)
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (event?.isCtrlPressed == true) {
                        player.seekToPrevious()
                        return true
                    } else if (currentFocus !is android.widget.EditText) {
                        val newPos = (player.currentPosition - 5000L).coerceAtLeast(0L)
                        player.seekTo(newPos)
                        return true
                    }
                }
                android.view.KeyEvent.KEYCODE_ESCAPE -> {
                    collapsePlayer()
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}