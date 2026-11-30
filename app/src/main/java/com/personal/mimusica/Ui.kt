package com.personal.mimusica

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.ui.graphics.toArgb
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import android.view.View
import android.net.Uri
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.produceState
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import coil.request.ImageRequest

// ======================= Estilo =======================

/** Color principal: lo elige el usuario en Personalizar (se redibuja al instante). */
private val Accent: Color get() = Look.accent
private val TextMain = Color(0xFFF5F3FF)
private val TextDim = Color(0xB3E6E1FF)
private val TextFaint = Color(0x73E6E1FF)

private val AppColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF14102B),
    background = Color(0xFF0B0A14),
    surface = Color(0xFF15131F),
    onSurface = TextMain,
    onBackground = TextMain,
    surfaceVariant = Color(0x22FFFFFF),
    onSurfaceVariant = TextDim,
)

/** Efecto vidrio: relleno translúcido + borde de luz. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(22.dp), strength0: Float = 1f): Modifier {
    val strength = strength0 * Look.glass
    return this
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.13f * strength), Color.White.copy(alpha = 0.05f * strength))
            )
        )
        .border(
            1.dp,
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = (0.32f * strength).coerceAtMost(0.7f)), Color.White.copy(alpha = 0.04f))
            ),
            shape,
        )
}

private enum class Screen { HOME, SEARCH, PLAYLISTS, PLAYLIST, REMOTE, LIBRARY, SETTINGS, QUEUE, EQ, LOOK, ARTIST }
private val TOP_LEVEL = setOf(Screen.HOME, Screen.SEARCH, Screen.PLAYLISTS, Screen.SETTINGS)

// ======================= App =======================

@Composable
fun MiMusicaApp(vm: MusicViewModel, scWebView: WebView, spWebView: WebView, initialExpanded: Boolean = false) {
    MaterialTheme(colorScheme = AppColors.copy(primary = Accent)) {
        val stack = remember { mutableStateListOf(Screen.HOME) }
        val screen = stack.last()
        var openPlaylist by remember { mutableStateOf<String?>(null) }
        var expanded by remember { mutableStateOf(initialExpanded) }
        val videoSlot = vm.videoSlot
        val snackbar = remember { SnackbarHostState() }
        val current = vm.current

        fun go(s: Screen) {
            if (s in TOP_LEVEL) { stack.clear(); stack.add(Screen.HOME); if (s != Screen.HOME) stack.add(s) }
            else if (stack.last() != s) stack.add(s)
        }
        fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

        // Si se busca desde otro lado (historial, enlace compartido…), se abre la pestaña Buscar
        var seenTick by remember { mutableIntStateOf(vm.searchTick) }
        LaunchedEffect(vm.searchTick) {
            if (vm.searchTick != seenTick) { seenTick = vm.searchTick; if (stack.last() != Screen.SEARCH) go(Screen.SEARCH) }
        }
        LaunchedEffect(vm.message) {
            vm.message?.let { snackbar.showSnackbar(it); vm.message = null }
        }
        BackHandler(enabled = expanded || stack.size > 1 || vm.addToPlaylistTrack != null || vm.scBrowse != null) {
            when {
                vm.addToPlaylistTrack != null -> vm.addToPlaylistTrack = null
                vm.scBrowse != null -> vm.scBrowse = null
                expanded -> expanded = false
                else -> back()
            }
        }
        // Con el panel de "Añadir a playlist" abierto, lo de atrás se difumina
        val behindBlur by animateDpAsState(if (vm.addToPlaylistTrack != null) 16.dp else 0.dp, tween(300), label = "blur")
        val blurMod = if (behindBlur > 0.dp) Modifier.blur(behindBlur) else Modifier
        LaunchedEffect(current) { if (current == null) expanded = false }

        Box(Modifier.fillMaxSize()) {
            GlassBackground(current?.artwork, current?.source?.color, effects = !expanded)

            // WebView invisible del widget de SoundCloud
            AndroidView(factory = { scWebView.also { (it.parent as? ViewGroup)?.removeView(it) } },
                modifier = Modifier.size(1.dp).alpha(0f))
            // Reproductor oficial de Spotify dentro de la app (invisible)
            AndroidView(factory = { spWebView.also { (it.parent as? ViewGroup)?.removeView(it) } },
                modifier = Modifier.size(1.dp).alpha(0f))

            Column(Modifier.fillMaxSize().then(blurMod).systemBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    Crossfade(screen, label = "screen") { s ->
                        when (s) {
                            Screen.HOME -> HomeScreen(vm, onQueue = { go(Screen.QUEUE) }, onSettings = { go(Screen.SETTINGS) })
                            Screen.SEARCH -> SearchScreen(vm, onQueue = { go(Screen.QUEUE) }, onSettings = { go(Screen.SETTINGS) })
                            Screen.PLAYLISTS -> PlaylistsScreen(vm, onOpen = { id -> openPlaylist = id; go(Screen.PLAYLIST) },
                                onOpenRemote = { p -> vm.openRemotePlaylist(p); go(Screen.REMOTE) }, onSettings = { go(Screen.SETTINGS) },
                                onDownloads = { go(Screen.LIBRARY) })
                            Screen.PLAYLIST -> PlaylistDetailScreen(vm, openPlaylist, onBack = { back() })
                            Screen.REMOTE -> RemotePlaylistScreen(vm, onBack = { back() })
                            Screen.LIBRARY -> LibraryScreen(vm, onBack = { back() })
                            Screen.QUEUE -> QueueScreen(vm, onBack = { back() })
                            Screen.SETTINGS -> SettingsScreen(vm, onBack = { back() }, onEq = { go(Screen.EQ) }, onLook = { go(Screen.LOOK) })
                            Screen.LOOK -> LookScreen(vm, onBack = { back() })
                            Screen.EQ -> EqualizerScreen(vm, onBack = { back() })
                            Screen.ARTIST -> ArtistScreen(vm, onBack = { back() })
                        }
                    }
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
                        Snackbar(it, containerColor = Color(0xEE231F38), contentColor = TextMain, shape = RoundedCornerShape(16.dp))
                    }
                }
                if (current != null && !expanded) {
                    MiniPlayer(vm, current, onOpen = { expanded = true })
                }
                BottomNav(screen, onSelect = { go(it) })
            }

            vm.update?.let { u ->
                var later by remember(u.versionCode) { mutableStateOf(false) }
                if (!later) UpdateDialog(vm, u, onLater = { later = true })
            }
            AnimatedVisibility(
                visible = expanded && current != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = blurMod,
            ) {
                current?.let {
                    NowPlayingScreen(vm, it, videoSlot, onClose = { expanded = false },
                        onArtist = { name -> vm.openArtist(name); expanded = false; go(Screen.ARTIST) },
                        onQueue = { expanded = false; go(Screen.QUEUE) },
                        onEq = { expanded = false; go(Screen.EQ) })
                }
            }

            // Buscador de SoundCloud dentro de la app (sin claves)
            AnimatedVisibility(vm.scBrowse != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                SoundCloudBrowser(vm, vm.scBrowse.orEmpty(), onClose = { vm.scBrowse = null })
            }

            // Panel "Añadir a playlist" (encima de todo)
            AddSheet(vm)

            // Menú para elegir el avatar (incluye subir tu propio GIF)
            val gifPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importAvatarGif(it) } }
            if (vm.avatarSheetOpen) AvatarSelectorSheet(
                choice = vm.avatarChoice, autoResolved = vm.avatarAuto, always = vm.avatarAlways,
                onPick = { vm.setAvatar(it); vm.avatarSheetOpen = false }, onAlways = vm::setAvatarAlwaysOn,
                onDismiss = { vm.avatarSheetOpen = false },
                importing = vm.avatarImport,
                onPickGif = { gifPicker.launch(arrayOf("image/gif", "image/webp", "image/png", "video/*")) },
                onCustomBg = { vm.reprocessAvatar(it) },
            )
        }
    }
}

/** Barra de navegación inferior (Inicio · Buscar · Biblioteca · Ajustes). */
@Composable
private fun BottomNav(screen: Screen, onSelect: (Screen) -> Unit) {
    val sel = when (screen) { Screen.PLAYLIST, Screen.REMOTE, Screen.LIBRARY -> Screen.PLAYLISTS; Screen.EQ, Screen.LOOK -> Screen.SETTINGS; Screen.QUEUE -> Screen.HOME; else -> screen }
    Row(
        Modifier.padding(horizontal = 10.dp).padding(bottom = 6.dp).fillMaxWidth().height(62.dp)
            .glass(RoundedCornerShape(22.dp)).background(Color(0x40120F22)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            Triple(Screen.HOME, Icons.Rounded.Home, "Inicio"),
            Triple(Screen.SEARCH, Icons.Rounded.Search, "Buscar"),
            Triple(Screen.PLAYLISTS, Icons.Rounded.LibraryMusic, "Biblioteca"),
            Triple(Screen.SETTINGS, Icons.Rounded.Settings, "Ajustes"),
        ).forEach { (s, icon, label) ->
            val on = sel == s
            val color by animateColorAsState(if (on) TextMain else TextFaint, label = "nav")
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).clickable { onSelect(s) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, label, tint = if (on) Accent else color, modifier = Modifier.size(24.dp))
                Text(label, color = color, fontSize = 11.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

// ======================= Fondo =======================

@Composable
private fun GlassBackground(artwork: String?, tint: Color?, forceArtwork: Boolean = false, effects: Boolean = true) {
    val ctx = LocalContext.current
    val mode = if (forceArtwork && artwork != null) BgMode.ARTWORK else Look.bgMode
    val grad = Look.gradients.getOrElse(if (mode == BgMode.GRADIENT) Look.gradient else 0) { Look.gradients[0] }.second
    // Desenfoque = imagen pequeña estirada (no se recalcula en cada cuadro; el scroll va fluido)
    val px = (24 + (1f - Look.blur) * 700).toInt()
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(grad))) {
        if (mode != BgMode.PHOTO) Canvas(Modifier.fillMaxSize()) {
            fun orb(c: Color, x: Float, y: Float, r: Float) = drawCircle(
                Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(size.width * x, size.height * y), radius = size.minDimension * r),
                radius = size.minDimension * r, center = Offset(size.width * x, size.height * y),
            )
            orb(Look.accent.copy(alpha = 0.40f), 0.1f, 0.08f, 0.9f)
            orb((tint ?: Color(0xFFFF5500)).copy(alpha = 0.30f), 0.95f, 0.45f, 0.8f)
            orb(Color(0x4400C2FF), 0.2f, 0.95f, 0.8f)
        }
        when (mode) {
            BgMode.ARTWORK -> Crossfade(artwork, label = "bg") { art ->
                if (art != null) {
                    val req = remember(art, px) { ImageRequest.Builder(ctx).data(art).size(px).allowHardware(true).build() }
                    AsyncImage(req, null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize().alpha(0.55f))
                }
            }
            BgMode.PHOTO -> Look.photo?.let { path ->
                // Foto o GIF animado (los GIF también se pueden difuminar)
                val req = remember(path, px) { ImageRequest.Builder(ctx).data(java.io.File(path)).size(px).build() }
                AsyncImage(req, null, imageLoader = AnimatedImages.loader(ctx), contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize())
            }
            BgMode.GRADIENT -> {}
        }
        // Oscurecer (para que el texto se lea bien)
        val d = Look.dim
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
            Color(0xFF0B0A14).copy(alpha = d * 0.7f), Color(0xFF0B0A14).copy(alpha = (d * 1.1f).coerceAtMost(1f)),
            Color(0xFF07070C).copy(alpha = (d * 1.5f).coerceAtMost(1f)),
        ))))
        // Lluvia, nieve, pétalos… (encima del fondo, debajo de los botones)
        EffectsLayer(active = effects)
    }
}

// ======================= Inicio / búsqueda =======================

@Composable
private fun SearchScreen(vm: MusicViewModel, onQueue: () -> Unit, onSettings: () -> Unit) {
    val focus = LocalFocusManager.current
    val focusReq = remember { FocusRequester() }
    // Al abrir Buscar sin nada escrito, el teclado sale solo
    LaunchedEffect(Unit) { if (vm.query.isBlank()) runCatching { focusReq.requestFocus() } }
    val density = LocalDensity.current
    var focused by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue(vm.query, TextRange(vm.query.length))) }
    // Si la búsqueda cambia desde fuera (historial, enlace compartido…), la barra lo refleja
    LaunchedEffect(vm.query) { if (vm.query != field.text) field = TextFieldValue(vm.query, TextRange(vm.query.length)) }

    // Encabezado que se esconde al bajar y reaparece al subir
    var headerH by remember { mutableIntStateOf(0) }
    var headerOffset by remember { mutableFloatStateOf(0f) } // 0 = visible · -headerH = escondido
    val scrollConn = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                headerOffset = (headerOffset + available.y).coerceIn(-headerH.toFloat(), 0f)
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(focused) { if (focused) headerOffset = 0f }
    LaunchedEffect(vm.lastSearched) { headerOffset = 0f }
    val topPad = with(density) { headerH.toDp() }

    Box(Modifier.fillMaxSize().clipToBounds().nestedScroll(scrollConn)) {
        if (!vm.searchedOnce || vm.query.isBlank()) SearchIdle(vm, onSettings, topPad) else Results(vm, topPad)

        // ---- Encabezado: título + barra de búsqueda (+ filtros) ----
        Column(
            Modifier.fillMaxWidth()
                .onSizeChanged { headerH = it.height }
                .offset { IntOffset(0, headerOffset.roundToInt()) }
                .background(Brush.verticalGradient(0f to Color(0xF20D0B18), 0.75f to Color(0xD90D0B18), 1f to Color.Transparent))
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Buscar", color = TextMain, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("En Spotify, SoundCloud y YouTube a la vez", color = TextFaint, fontSize = 13.sp)
                }
                GlassIconButton(Icons.AutoMirrored.Rounded.QueueMusic, "Cola", onQueue, badge = vm.queue.size)
            }
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp).fillMaxWidth().height(54.dp).glass(RoundedCornerShape(27.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = TextDim, modifier = Modifier.padding(start = 18.dp, end = 10.dp))
                Box(Modifier.weight(1f)) {
                    if (vm.query.isEmpty()) Text("Canción, artista o enlace…", color = TextFaint, fontSize = 16.sp)
                    BasicTextField(
                        value = field, onValueChange = { field = it; if (it.text != vm.query) vm.onQueryChange(it.text) }, singleLine = true,
                        textStyle = LocalTextStyle.current.copy(color = TextMain, fontSize = 16.sp),
                        cursorBrush = SolidColor(Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.search(field.text) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusReq).onFocusChanged { focused = it.isFocused },
                    )
                }
                if (vm.query.isNotEmpty()) {
                    IconButton(onClick = { vm.onQueryChange("") }) { Icon(Icons.Rounded.Close, "Borrar", tint = TextDim) }
                }
                val hasResults = vm.searchedOnce && vm.query.isNotBlank() && vm.results.values.any { it.isNotEmpty() }
                if (hasResults && !focused) FilterButton(vm) else if (vm.query.isEmpty()) Spacer(Modifier.width(14.dp))
            }
            if (vm.searching) LinearProgressIndicator(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp).height(2.dp).clip(CircleShape),
                color = Accent, trackColor = Color.Transparent,
            ) else Spacer(Modifier.height(2.dp))
        }

        // ---- Autocompletado (debajo de la barra mientras escribes) ----
        val showSuggest = focused && vm.query.isNotBlank() && vm.query.trim() != vm.lastSearched && vm.suggestions.isNotEmpty()
        androidx.compose.animation.AnimatedVisibility(
            visible = showSuggest, enter = fadeIn() + slideInVertically { -it / 6 }, exit = fadeOut(),
            modifier = Modifier.padding(top = topPad),
        ) {
            SuggestionsPanel(
                vm,
                onPick = { s ->
                    focus.clearFocus()
                    if (s.kind == Suggestion.Kind.TRACK && s.track != null) vm.playNow(s.track) else vm.search(s.text)
                },
                onFill = { s ->
                    val t = s.text + " "
                    field = TextFieldValue(t, TextRange(t.length)); vm.onQueryChange(t)
                },
            )
        }
    }
}

/** Botón de filtros dentro de la barra: Todo / cada app con resultados. */
@Composable
private fun FilterButton(vm: MusicViewModel) {
    var open by remember { mutableStateOf(false) }
    val f = vm.filter
    Box(Modifier.padding(end = 6.dp)) {
        Row(
            Modifier.height(40.dp).clip(CircleShape)
                .background(if (f != null) TextMain else Color.White.copy(alpha = 0.10f))
                .clickable { open = true }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (f != null) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(f.color)); Spacer(Modifier.width(6.dp))
                Text(f.label, color = Color(0xFF14102B), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            } else {
                Icon(Icons.Rounded.Tune, "Filtros", tint = TextMain, modifier = Modifier.size(20.dp))
            }
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Color(0xF21C1930), shape = RoundedCornerShape(16.dp)) {
            val total = vm.results.values.sumOf { it.size }
            val options = listOf<Source?>(null) + Source.entries.filter { vm.results[it].orEmpty().isNotEmpty() }
            options.forEach { s ->
                val count = if (s == null) total else vm.results[s]?.size ?: 0
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s?.label ?: "Todo", fontWeight = if (f == s) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(10.dp))
                            Text("$count", color = TextFaint, fontSize = 13.sp)
                        }
                    },
                    leadingIcon = { if (s != null) SourceDot(s, Modifier.size(10.dp)) else Icon(Icons.Rounded.AllInclusive, null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = { if (f == s) Icon(Icons.Rounded.Check, null, tint = Accent) },
                    onClick = { vm.filter = s; open = false },
                )
            }
        }
    }
}

@Composable
private fun SuggestionsPanel(vm: MusicViewModel, onPick: (Suggestion) -> Unit, onFill: (Suggestion) -> Unit) {
    val q = vm.query.trim()
    LazyColumn(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(max = 460.dp)
            .shadow(24.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp)).background(Color(0xF2171327))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp)),
        contentPadding = PaddingValues(vertical = 6.dp),
    ) {
        items(vm.suggestions, key = { it.kind.name + it.text + (it.subtitle ?: "") }) { s ->
            Row(
                Modifier.fillMaxWidth().clickable { onPick(s) }.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (s.kind) {
                    Suggestion.Kind.HISTORY -> SuggestIcon(Icons.Rounded.History)
                    Suggestion.Kind.QUERY -> SuggestIcon(Icons.Rounded.Search)
                    Suggestion.Kind.ARTIST -> Box(Modifier.size(40.dp).clip(CircleShape).background(Source.SPOTIFY.color.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Person, null, tint = TextDim)
                        if (s.image != null) AsyncImage(s.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Suggestion.Kind.TRACK -> s.track?.let { Artwork(it, Modifier.size(40.dp), RoundedCornerShape(8.dp)) }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(highlight(s.text, q), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (s.subtitle != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        SourceDot(Source.SPOTIFY); Spacer(Modifier.width(6.dp))
                        Text(if (s.kind == Suggestion.Kind.TRACK) "Canción · ${s.subtitle}" else s.subtitle,
                            color = TextFaint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (s.kind == Suggestion.Kind.TRACK) {
                    Icon(Icons.Rounded.PlayArrow, "Reproducir", tint = TextDim, modifier = Modifier.padding(12.dp))
                } else {
                    IconButton(onClick = { onFill(s) }) { Icon(Icons.Rounded.NorthWest, "Completar", tint = TextFaint, modifier = Modifier.size(20.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SuggestIcon(icon: ImageVector) {
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(icon, null, tint = TextFaint, modifier = Modifier.size(22.dp)) }
}

/** Lo que ya escribiste en gris y lo que falta resaltado (como en Google/YouTube). */
private fun highlight(text: String, typed: String) = buildAnnotatedString {
    if (typed.isNotEmpty() && text.startsWith(typed, ignoreCase = true)) {
        withStyle(SpanStyle(color = TextDim)) { append(text.substring(0, typed.length)) }
        withStyle(SpanStyle(color = TextMain, fontWeight = FontWeight.SemiBold)) { append(text.substring(typed.length)) }
    } else withStyle(SpanStyle(color = TextMain)) { append(text) }
}

/** Aviso: Android está limitando a Mi Música por batería (corta la música en segundo plano). */
@Composable
private fun BatteryCard(vm: MusicViewModel, modifier: Modifier = Modifier) {
    if (!vm.batteryLimited) return
    val ctx = LocalContext.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFFFB4A8).copy(alpha = 0.16f))
            .border(1.dp, Color(0xFFFFB4A8).copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .clickable { (ctx as? MainActivity)?.askBattery() }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.BatteryAlert, null, tint = Color(0xFFFFB4A8))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Android está pausando Mi Música", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                if (vm.batteryRestricted) "Toca aquí → «Batería» → «Sin restricciones» para que la música no se corte con la pantalla apagada"
                else "Toca aquí y elige «Permitir» para que la música no se corte con la pantalla apagada",
                color = TextDim, fontSize = 12.5.sp,
            )
        }
    }
}

@Composable
private fun SearchIdle(vm: MusicViewModel, onSettings: () -> Unit, top: Dp) {
    LazyColumn(contentPadding = PaddingValues(top = top + 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (vm.history.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Búsquedas recientes", color = TextMain, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("Borrar", color = TextFaint, fontSize = 13.sp, modifier = Modifier.clickable { vm.clearHistory() })
                }
                Spacer(Modifier.height(10.dp))
                FlowRowSimple(vm.history) { h ->
                    Text(h, color = TextMain, fontSize = 14.sp,
                        modifier = Modifier.glass(CircleShape, 0.8f).clickable { vm.search(h) }.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
        item { ServicesCard(vm, onSettings) }
        item {
            Text("Un solo buscador para las 3 apps: si una canción no está en una, aparece desde las otras. " +
                "Aunque escribas con faltas, también busca lo corregido.\n" +
                "También puedes pegar o compartir un enlace de Spotify, SoundCloud o YouTube.",
                color = TextFaint, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 22.dp))
        }
    }
}

@Composable
private fun ServicesCard(vm: MusicViewModel, onSettings: () -> Unit) {
    key(vm.settingsVersion, vm.spotifyLoggedIn) {
        Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass().clickable(onClick = onSettings).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tus servicios", color = TextMain, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("Conectar ›", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            StatusRow(Source.SPOTIFY, vm.spotify.isConfigured && vm.spotifyLoggedIn,
                if (vm.spotifyLoggedIn) "Conectado" else "Falta iniciar sesión en Ajustes")
            StatusRow(Source.SOUNDCLOUD, true, "Sin claves · busca dentro de SoundCloud")
            StatusRow(Source.YOUTUBE, vm.youtube.isConfigured,
                if (vm.youtube.isConfigured) "Búsqueda activa" else "Falta la clave en Ajustes")
        }
    }
}

// ======================= Inicio =======================

@Composable
private fun HomeScreen(vm: MusicViewModel, onQueue: () -> Unit, onSettings: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) } // null = Todo
    val src = filter?.let { Source.valueOf(it) }
    fun ok(t: Track) = src == null || t.source == src
    val recent = remember(vm.current?.ref, filter) { vm.recentTracks(12).filter(::ok).take(6) }
    val sections = vm.recs.filter { it.id != "recent" }
        .map { if (src == null) it else it.copy(tracks = it.tracks.filter(::ok)) }
        .filter { it.tracks.size >= 3 }
    val missing = !vm.spotifyLoggedIn || !vm.youtube.isConfigured

    LazyColumn(contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // ---- Encabezado: tu nombre de app (Personalizar) + cola ----
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Look.title, color = TextMain, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                GlassIconButton(Icons.AutoMirrored.Rounded.QueueMusic, "Cola", onQueue, badge = vm.queue.size)
            }
        }
        // ---- Filtros: Todo · Spotify · SoundCloud · YouTube ----
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { HomeChip("Todo", null, filter == null) { filter = null } }
                items(listOf(Source.SPOTIFY, Source.SOUNDCLOUD, Source.YOUTUBE)) { s ->
                    HomeChip(s.label, s, filter == s.name) { filter = if (filter == s.name) null else s.name }
                }
            }
        }
        if (vm.batteryLimited) item { BatteryCard(vm, Modifier.padding(horizontal = 16.dp)) }

        // ---- Escuchado recientemente (cuadritos de 2 en 2) ----
        if (recent.isNotEmpty()) {
            item { Text("Escuchado recientemente", color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp)) }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    recent.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { t -> RecentTile(vm, t, recent, Modifier.weight(1f)) }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // ---- Para ti ----
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Para ti", color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (vm.recsLoading) CircularProgressIndicator(Modifier.size(20.dp), color = Accent, strokeWidth = 2.dp)
                else IconButton(onClick = { vm.loadRecs(true) }) { Icon(Icons.Rounded.Refresh, "Actualizar", tint = TextDim) }
            }
        }
        if (vm.spotifyNeedsRelogin) item {
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass(RoundedCornerShape(18.dp)).clickable { vm.spotifyRelogin() }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourceDot(Source.SPOTIFY); Spacer(Modifier.width(10.dp))
                Text("Vuelve a iniciar sesión en Spotify para recomendaciones con tu historial de Spotify",
                    color = TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronRight, null, tint = TextDim)
            }
        }
        if (sections.isEmpty()) item {
            if (vm.recsLoading) RecPlaceholder()
            else Text(
                if (src != null && vm.recs.isNotEmpty()) "Todavía no hay recomendaciones de ${src.label}. Escucha algo de ahí y aparecerán."
                else "Escucha algunas canciones y aquí aparecerán recomendaciones para ti." +
                    if (!vm.youtube.isConfigured) " Con la clave de YouTube también verás las tendencias de tu país." else "",
                color = TextFaint, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        items(sections, key = { it.id }) { sec -> RecRow(vm, sec) }
        if (missing) item { ServicesCard(vm, onSettings) }
    }
}

@Composable
private fun HomeChip(label: String, s: Source?, on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) TextMain else Color.White.copy(alpha = 0.10f), label = "chip")
    Row(
        Modifier.height(38.dp).clip(CircleShape).background(bg)
            .then(if (on) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape))
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (s != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(s.color)); Spacer(Modifier.width(7.dp)) }
        Text(label, color = if (on) Color(0xFF14102B) else TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Cuadrito de "Escuchado recientemente": portada pequeña + título + artista, en vidrio. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentTile(vm: MusicViewModel, t: Track, list: List<Track>, modifier: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val playingThis = vm.current?.ref == t.ref
    Row(
        modifier.height(60.dp).glass(shape, 0.9f)
            .then(if (playingThis) Modifier.border(1.dp, t.source.color.copy(alpha = 0.7f), shape) else Modifier)
            .combinedClickable(onClick = { vm.playAll(list, list.indexOf(t).coerceAtLeast(0)) }, onLongClick = { vm.openAddSheet(t) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Artwork(t, Modifier.size(60.dp), RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) { SourceDot(t.source, Modifier.size(7.dp)) }
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(t.title, color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, color = TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RecRow(vm: MusicViewModel, sec: RecSection) {
    Column {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(sec.title, color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            sec.subtitle?.let { Text(it, color = TextFaint, fontSize = 12.sp) }
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(sec.tracks, key = { it.source.name + it.ref }) { t -> RecCard(vm, t, sec) }
        }
    }
}

@Composable
private fun Cover(t: Track, modifier: Modifier) {
    val m = modifier.aspectRatio(1f).shadow(40.dp, RoundedCornerShape(22.dp), spotColor = t.source.color)
    if (t.source == Source.YOUTUBE) YouTubeCover(t, m) else Artwork(t, m, RoundedCornerShape(22.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecCard(vm: MusicViewModel, t: Track, sec: RecSection) {
    var menu by remember { mutableStateOf(false) }
    Column(
        Modifier.width(140.dp).clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = {
                    // Al tocar: esa canción y después música con la misma vibra
                    // (en "Escuchado recientemente" sí sigue con la fila, que es tu historial)
                    if (sec.id == "recent") vm.playAll(sec.tracks, sec.tracks.indexOf(t).coerceAtLeast(0)) else vm.playVibe(t)
                },
                onLongClick = { menu = true },
            )
    ) {
        Box {
            Artwork(t, Modifier.size(140.dp), RoundedCornerShape(16.dp))
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { SourceDot(t.source, Modifier.size(10.dp)) }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).size(32.dp).clip(CircleShape)
                    .background(Color(0xCC14102B)).clickable { vm.openAddSheet(t) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Add, "Añadir a playlist", tint = TextMain, modifier = Modifier.size(20.dp)) }
            DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = Color(0xF21C1930), shape = RoundedCornerShape(16.dp)) {
                DropdownMenuItem(text = { Text("Reproducir ahora") }, leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                    onClick = { menu = false; vm.playNow(t) })
                DropdownMenuItem(text = { Text("Añadir a la cola") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                    onClick = { menu = false; vm.addToQueue(t) })
                DropdownMenuItem(text = { Text("Añadir a playlist…") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                    onClick = { menu = false; vm.openAddSheet(t) })
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(t.title, color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(t.artist, color = TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RecPlaceholder() {
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(3) { Box(Modifier.size(140.dp).glass(RoundedCornerShape(16.dp), 0.6f)) }
    }
}

@Composable
private fun StatusRow(s: Source, ok: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SourceDot(s)
        Spacer(Modifier.width(10.dp))
        Text(s.label, color = TextMain, modifier = Modifier.weight(1f))
        Text(text, color = if (ok) Color(0xFF7CF0A8) else TextFaint, fontSize = 13.sp)
    }
}

@Composable
private fun Results(vm: MusicViewModel, top: Dp) {
    val filter = vm.filter
    val groups: List<SongGroup> = if (filter == null) vm.merged
    else vm.results[filter].orEmpty().map { SongGroup(it.ref, listOf(it)) }
    // Los avisos solo aparecen si no salió NADA (si hay canciones, no estorban)
    val errs = if (groups.isEmpty() && !vm.searching) vm.errors.filterKeys { filter == null || it == filter } else emptyMap()

    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = top + 2.dp, bottom = 16.dp)) {
        if (errs.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(4.dp).glass(RoundedCornerShape(16.dp), 0.7f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                errs.forEach { (s, e) ->
                    Row(verticalAlignment = Alignment.Top) {
                        SourceDot(s, Modifier.padding(top = 5.dp)); Spacer(Modifier.width(8.dp))
                        Text("${s.label}: $e", color = TextDim, fontSize = 13.sp)
                    }
                }
            }
        }
        vm.correctedQuery?.let { fixed ->
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoFixHigh, null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("También busqué «$fixed»", color = TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("Solo eso", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.search(fixed) }.padding(6.dp))
                }
            }
        }
        if (!vm.searching && groups.isEmpty() && errs.isEmpty()) item {
            val none = !vm.spotify.isLoggedIn && !vm.youtube.isConfigured && !vm.soundcloud.isConfigured
            Text(if (none) "Sin resultados. Conecta Spotify, YouTube o SoundCloud en Ajustes para buscar en ellos." else "Sin resultados",
                color = TextFaint, modifier = Modifier.padding(24.dp))
        }
        items(groups, key = { it.key + it.main.ref }) { g -> SongRow(vm, g) }
        if (!vm.searching && (filter == null || filter == Source.SOUNDCLOUD)) item {
            Row(
                Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Source.SOUNDCLOUD.color.copy(alpha = 0.14f))
                    .border(1.dp, Source.SOUNDCLOUD.color.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .clickable { vm.openSoundCloud(vm.lastSearched) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourceDot(Source.SOUNDCLOUD, Modifier.size(12.dp)); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Buscar «${vm.lastSearched}» en SoundCloud", color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Elige una canción y suena aquí, sin claves", color = TextDim, fontSize = 12.sp)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = TextDim)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRow(vm: MusicViewModel, g: SongGroup) {
    var menu by remember { mutableStateOf(false) }
    val t = g.main
    val playingThis = vm.current?.ref == t.ref
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .then(if (playingThis) Modifier.background(Color.White.copy(alpha = 0.08f)) else Modifier)
            .combinedClickable(onClick = { vm.playNow(t) }, onLongClick = { menu = true })
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(t, Modifier.size(56.dp), RoundedCornerShape(12.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, color = if (playingThis) Accent else TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                g.versions.sortedBy { it.source.ordinal }.forEach { SourceBadge(it.source); Spacer(Modifier.width(5.dp)) }
                Text(listOfNotNull(t.artist.ifBlank { null }, fmt(t.durationMs).takeIf { t.durationMs > 0 }).joinToString(" · "),
                    color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val dl = g.versions.firstNotNullOfOrNull { vm.downloading[it.ref] }
        if (dl != null) CircularProgressIndicator(progress = { dl }, modifier = Modifier.size(22.dp), color = Source.SOUNDCLOUD.color, strokeWidth = 2.dp, trackColor = Color.White.copy(alpha = 0.15f))
        else if (g.versions.any { it.source == Source.LOCAL || (it.source == Source.SOUNDCLOUD && vm.library.isDownloaded(it.ref)) })
            Icon(Icons.Rounded.DownloadDone, "Disponible sin señal", tint = Source.LOCAL.color, modifier = Modifier.size(20.dp))
        AddButton { vm.openAddSheet(t) }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Más", tint = TextDim) }
            DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = Color(0xF21C1930), shape = RoundedCornerShape(16.dp)) {
                DropdownMenuItem(text = { Text("Añadir a la cola") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                    onClick = { menu = false; vm.addToQueue(t) })
                DropdownMenuItem(text = { Text("Añadir a playlist…") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                    onClick = { menu = false; vm.openAddSheet(t) })
                g.versions.sortedBy { it.source.ordinal }.forEach { v ->
                    DropdownMenuItem(text = { Text(if (v.source == Source.LOCAL) "Reproducir sin señal" else "Reproducir en ${v.source.label}") },
                        leadingIcon = { SourceDot(v.source) }, onClick = { menu = false; vm.playNow(v) })
                }
                val sc = g.versions.firstOrNull { it.source == Source.SOUNDCLOUD }
                val hasLocal = g.versions.any { it.source == Source.LOCAL } || (sc != null && vm.library.isDownloaded(sc.ref))
                when {
                    hasLocal -> DropdownMenuItem(text = { Text("Ya está en Descargas") }, enabled = false,
                        leadingIcon = { Icon(Icons.Rounded.DownloadDone, null) }, onClick = {})
                    sc != null && sc.downloadable -> DropdownMenuItem(text = { Text("Descargar para escuchar sin señal") },
                        leadingIcon = { Icon(Icons.Rounded.Download, null) }, onClick = { menu = false; vm.download(sc) })
                    sc != null -> DropdownMenuItem(text = { Text("El artista no permite descargarla") }, enabled = false,
                        leadingIcon = { Icon(Icons.Rounded.FileDownloadOff, null) }, onClick = {})
                }
            }
        }
    }
}

// ======================= Mini reproductor =======================

@Composable
private fun MiniPlayer(vm: MusicViewModel, t: Track, onOpen: () -> Unit) {
    val progress = if (vm.durationMs > 0) (vm.positionMs.toFloat() / vm.durationMs).coerceIn(0f, 1f) else 0f
    Column(
        Modifier.padding(horizontal = 10.dp, vertical = 8.dp).fillMaxWidth()
            .shadow(24.dp, RoundedCornerShape(24.dp), ambientColor = t.source.color, spotColor = t.source.color)
            .glass(RoundedCornerShape(24.dp), 1.3f)
            .background(Color(0x55120F22))
            .clickable(onClick = onOpen),
    ) {
        Row(Modifier.padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(t, Modifier.size(50.dp), RoundedCornerShape(12.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceDot(t.source); Spacer(Modifier.width(6.dp))
                    Text(t.artist, color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (vm.busy) CircularProgressIndicator(Modifier.size(22.dp).padding(2.dp), color = TextMain, strokeWidth = 2.dp)
            else IconButton(onClick = vm::togglePlay) {
                Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Reproducir/Pausar", tint = TextMain, modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = vm::next) { Icon(Icons.Rounded.SkipNext, "Siguiente", tint = TextMain, modifier = Modifier.size(28.dp)) }
        }
        Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(t.source.color))
        }
    }
}

/** Hueco donde debe verse el video (lo marca la pantalla de reproducción; la Activity coloca ahí el reproductor). */
class VideoSlot { var bounds by mutableStateOf<Rect?>(null) }

@Composable
private fun NowPlayingScreen(vm: MusicViewModel, t: Track, slot: VideoSlot, onClose: () -> Unit, onArtist: (String) -> Unit, onQueue: () -> Unit, onEq: () -> Unit) {
    var pickArtists by remember { mutableStateOf<List<String>?>(null) }
    pickArtists?.let { names -> ArtistPicker(vm, names, onPick = { pickArtists = null; onArtist(it) }, onDismiss = { pickArtists = null }) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    // 0 = portada completa · 1 = portada a la izquierda y letra a la derecha
    val p by animateFloatAsState(if (vm.showLyrics) 1f else 0f, tween(520, easing = FastOutSlowInEasing), label = "lyrics")
    // Deslizar la portada (como un carrusel): izquierda = siguiente, derecha = anterior.
    // Mientras deslizas, entra la portada de la canción que sigue (o la anterior) desde el lado.
    val swipe = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var stepPx by remember { mutableStateOf(1f) }
    val nextT = vm.queue.getOrNull(vm.index + 1)
    val prevT = vm.queue.getOrNull(vm.index - 1)
    val nextNow by rememberUpdatedState(nextT)
    val prevNow by rememberUpdatedState(prevT)
    val refNow by rememberUpdatedState(t.ref)
    LaunchedEffect(t.ref) { swipe.snapTo(0f) }
    val swipeMod = Modifier
        .offset { IntOffset(swipe.value.roundToInt(), 0) }
        .graphicsLayer {
            val prog = (kotlin.math.abs(swipe.value) / stepPx).coerceIn(0f, 1f)
            val sc = 1f - 0.1f * prog
            scaleX = sc; scaleY = sc
            rotationZ = swipe.value / stepPx * 6f
            alpha = 1f - 0.45f * prog
        }
        .pointerInput(Unit) {
            val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { tracker.resetTracking(); total = 0f },
                onDragEnd = {
                    val v = tracker.calculateVelocity().x
                    val x = swipe.value
                    val step = stepPx
                    scope.launch {
                        val wantNext = x < 0 && (x < -step * 0.3f || v < -1100f)
                        val wantPrev = x > 0 && (x > step * 0.3f || v > 1100f)
                        val from = refNow
                        when {
                            wantNext && nextNow != null -> { swipe.animateTo(-step, tween(230, easing = FastOutSlowInEasing)); vm.next() }
                            wantPrev && prevNow != null -> { swipe.animateTo(step, tween(230, easing = FastOutSlowInEasing)); vm.previousTrack() }
                            else -> {
                                // No hay canción de ese lado: regresa con rebote (y si es "siguiente" con autoplay, la busca)
                                swipe.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 420f))
                                if (wantNext && vm.autoplay) vm.next()
                                return@launch
                            }
                        }
                        // Por si la canción no cambió (sin conexión, etc.): la portada vuelve a su lugar
                        delay(1500)
                        if (refNow == from) swipe.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 380f))
                    }
                },
                onDragCancel = { scope.launch { swipe.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 420f)) } },
            ) { change, amount ->
                change.consume()
                // Sin canción de ese lado se siente "pesado" (resistencia)
                val hasTarget = if (swipe.value + amount < 0) nextNow != null else prevNow != null
                val d = if (hasTarget) amount else amount * 0.3f
                total += d
                tracker.addPosition(change.uptimeMillis, androidx.compose.ui.geometry.Offset(total, 0f))
                scope.launch { swipe.snapTo(swipe.value + d) }
            }
        }
    // Bloquea los toques: sin esto, tocar un hueco de esta pantalla tocaba la lista de canciones de atrás
    Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
        GlassBackground(t.artwork, t.source.color, forceArtwork = Look.nowPlayingArtwork)
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.Rounded.KeyboardArrowDown, "Cerrar", onClose)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("REPRODUCIENDO DESDE", color = TextFaint, fontSize = 11.sp, letterSpacing = 1.5.sp)
                    Text(t.source.label, color = TextMain, fontWeight = FontWeight.SemiBold)
                }
                GlassIconButton(Icons.Rounded.GraphicEq, "Ecualizador", onEq)
                Spacer(Modifier.width(8.dp))
                GlassIconButton(Icons.AutoMirrored.Rounded.QueueMusic, "Cola", onQueue)
            }
            if (t.source == Source.YOUTUBE) {
                Spacer(Modifier.height(12.dp))
                SongVideoSwitch(vm.ytVideoMode, onChange = vm::setYtVideo)
            }

            Spacer(Modifier.weight(0.35f))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val full = maxWidth
                val small = full * 0.42f
                val gap = 12.dp
                val isVideo = t.source == Source.YOUTUBE && vm.ytVideoMode
                val areaH: Dp = if (isVideo) lerp(full * 9f / 16f, full * 0.95f, p) else full
                val artW: Dp = lerp(full, small, p)
                Box(Modifier.fillMaxWidth().height(areaH)) {
                    val artMod = Modifier.align(Alignment.CenterStart).width(artW)
                    if (isVideo) {
                        // Hueco del video: el reproductor de la raíz se coloca exactamente encima
                        Box(
                            artMod.aspectRatio(16 / 9f).shadow(30.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                                .background(Color.Black).onGloballyPositioned { slot.bounds = it.boundsInRoot() }
                        )
                        DisposableEffect(Unit) { onDispose { slot.bounds = null } }
                    } else {
                        val density = LocalDensity.current
                        val step = with(density) { (artW + 28.dp).toPx() }
                        SideEffect { stepPx = step }
                        // Portada que entra desde el lado mientras deslizas
                        val dx = swipe.value
                        val side = if (dx < 0) nextT else if (dx > 0) prevT else null
                        if (side != null && p < 0.01f) {
                            val nOff = if (dx < 0) dx + step else dx - step
                            Cover(side, artMod.offset { IntOffset(nOff.roundToInt(), 0) }.graphicsLayer {
                                val prog = (kotlin.math.abs(dx) / step).coerceIn(0f, 1f)
                                val sc = 0.88f + 0.12f * prog
                                scaleX = sc; scaleY = sc; alpha = 0.35f + 0.65f * prog
                                rotationZ = if (dx < 0) (1f - prog) * 6f else -(1f - prog) * 6f
                            })
                        }
                        Cover(t, artMod.then(if (p < 0.01f) swipeMod else Modifier))
                    }
                    if (p > 0.01f) {
                        LyricsPanel(
                            vm,
                            Modifier.align(Alignment.CenterEnd).width(full - small - gap).fillMaxHeight()
                                .graphicsLayer { alpha = p; translationX = (1f - p) * 90.dp.toPx() },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(0.3f))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = TextMain, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    // Tocar el artista: su perfil (si es colaboración, primero eliges a cuál)
                    Text(t.artist, color = TextDim, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = t.artist.isNotBlank()) {
                            val names = splitArtists(t.artist)
                            if (names.size > 1) pickArtists = names else onArtist(names.firstOrNull() ?: t.artist)
                        })
                }
                LikeButton(vm.isLiked(t)) { vm.toggleLike(t) }
                Spacer(Modifier.width(4.dp))
                SourceBadge(t.source, large = true)
            }
            Spacer(Modifier.height(14.dp))

            val dur = vm.durationMs.coerceAtLeast(1)
            val pos = dragging ?: (vm.positionMs.toFloat() / dur).coerceIn(0f, 1f)
            Slider(
                value = pos, onValueChange = { dragging = it },
                onValueChangeFinished = { dragging?.let { vm.seek((it * dur).toLong()) }; dragging = null },
                enabled = vm.durationMs > 0,
                colors = SliderDefaults.colors(thumbColor = TextMain, activeTrackColor = TextMain, inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                    disabledThumbColor = TextFaint, disabledInactiveTrackColor = Color.White.copy(alpha = 0.12f)),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(fmt((pos * dur).toLong()), color = TextFaint, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text(if (vm.durationMs > 0) fmt(vm.durationMs) else "--:--", color = TextFaint, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                ModeButton(Icons.Rounded.Shuffle, "Aleatorio", vm.shuffle, vm::toggleShuffle)
                IconButton(onClick = vm::previous, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, "Anterior", tint = TextMain, modifier = Modifier.size(40.dp))
                }
                Box(
                    Modifier.size(76.dp).shadow(20.dp, CircleShape, spotColor = t.source.color).clip(CircleShape).background(TextMain).clickable(onClick = vm::togglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    if (vm.busy) CircularProgressIndicator(Modifier.size(30.dp), color = Color(0xFF14102B), strokeWidth = 3.dp)
                    else Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Reproducir/Pausar",
                        tint = Color(0xFF14102B), modifier = Modifier.size(42.dp))
                }
                IconButton(onClick = vm::next, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Siguiente", tint = TextMain, modifier = Modifier.size(40.dp))
                }
                ModeButton(
                    if (vm.repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    "Repetir", vm.repeat != RepeatMode.OFF, vm::cycleRepeat,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                if (vm.showLyrics && vm.avatarShown) Pill(Icons.Rounded.Face, "Avatar: ${vm.avatarLabel}", true) { vm.avatarSheetOpen = true }
                else Pill(Icons.Rounded.Lyrics, "Letra", vm.showLyrics, vm::toggleLyrics)
                Pill(Icons.AutoMirrored.Rounded.PlaylistAdd, "Playlist", false) { vm.openAddSheet(t) }
                Pill(Icons.Rounded.AllInclusive, "Autoplay", vm.autoplay, vm::toggleAutoplay)
            }
            Spacer(Modifier.weight(0.25f))
        }
    }
}

/** Selector "Canción | Video" para YouTube, con el indicador deslizándose. */
/** Corazón: lleno y de color cuando la canción está en "Mis me gusta", con un saltito al tocarlo. */
@Composable
private fun LikeButton(liked: Boolean, onToggle: () -> Unit) {
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val tint by animateColorAsState(if (liked) Color(0xFFFF4D7A) else TextDim, label = "like")
    IconButton(onClick = {
        onToggle()
        scope.launch { pop.snapTo(0.7f); pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 500f)) }
    }) {
        Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (liked) "Quitar de Mis me gusta" else "Guardar en Mis me gusta",
            tint = tint, modifier = Modifier.size(30.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
    }
}

/** Ventanita emergente con los artistas de una colaboración. */
@Composable
private fun ArtistPicker(vm: MusicViewModel, names: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Color(0xF21C1930))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(26.dp)).padding(vertical = 16.dp),
        ) {
            Text("Artistas", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
            Text("Toca uno para ver su perfil", color = TextFaint, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(8.dp))
            names.forEach { n ->
                val info by produceState<SpotifyService.ArtistInfo?>(null, n) { value = vm.artistInfo(n) }
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(n) }.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtistAvatar(n, info?.image, 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        info?.genres?.take(2)?.takeIf { it.isNotEmpty() }?.let {
                            Text(it.joinToString(" · "), color = TextFaint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = TextDim)
                }
            }
        }
    }
}

@Composable
private fun ArtistAvatar(name: String, image: String?, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Accent, Accent.copy(alpha = 0.4f)))),
        contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = TextMain, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
        if (image != null) AsyncImage(image, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Perfil del artista: foto, seguidores, géneros, sus canciones más populares y videos en YouTube. */
@Composable
private fun ArtistScreen(vm: MusicViewModel, onBack: () -> Unit) {
    val page = vm.artistPage ?: run { LaunchedEffect(Unit) { onBack() }; return }
    val info = page.info
    Column(Modifier.fillMaxSize()) {
        TopBar("", onBack) {}
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.shadow(40.dp, CircleShape, spotColor = Accent)) { ArtistAvatar(info?.name ?: page.name, info?.image, 170.dp) }
                    Spacer(Modifier.height(14.dp))
                    Text(info?.name ?: page.name, color = TextMain, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    if (info != null && info.followers > 0) Text("${compactCount(info.followers)} seguidores en Spotify", color = TextDim, fontSize = 13.sp)
                    if (info?.genres?.isNotEmpty() == true) {
                        Spacer(Modifier.height(8.dp))
                        FlowRowSimple(info.genres.take(4)) { g ->
                            Text(g, color = TextMain, fontSize = 12.sp, modifier = Modifier.glass(CircleShape, 0.8f).padding(horizontal = 12.dp, vertical = 5.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    val all = page.top + page.youtube
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { vm.playAll(all, shuffled = false) }, enabled = all.isNotEmpty(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = TextMain, contentColor = Color(0xFF14102B))) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Reproducir")
                        }
                        OutlinedButton(onClick = { vm.playAll(all, shuffled = true) }, enabled = all.isNotEmpty(), shape = CircleShape) {
                            Icon(Icons.Rounded.Shuffle, null, tint = TextMain)
                        }
                        OutlinedButton(onClick = { vm.openSoundCloud(page.name) }, shape = CircleShape) {
                            SourceDot(Source.SOUNDCLOUD); Spacer(Modifier.width(6.dp)); Text("SoundCloud", color = TextMain)
                        }
                    }
                }
            }
            if (page.loading) item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(26.dp), color = Accent, strokeWidth = 2.dp)
                }
            }
            if (page.top.isNotEmpty()) {
                item { Text("Populares", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp)) }
                items(page.top.take(15), key = { "top" + it.ref }) { t -> SongRow(vm, SongGroup(t.ref, listOf(t))) }
            }
            if (page.youtube.isNotEmpty()) {
                item { Text("En YouTube", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp)) }
                items(page.youtube, key = { "yt" + it.ref }) { t -> SongRow(vm, SongGroup(t.ref, listOf(t))) }
            }
            if (!page.loading && page.top.isEmpty() && page.youtube.isEmpty()) item {
                Text("No encontré canciones de ${page.name}. Conecta Spotify o YouTube en Ajustes, o búscalo en SoundCloud.",
                    color = TextFaint, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

private fun compactCount(n: Int): String = when {
    n >= 1_000_000 -> "%.1f M".format(n / 1_000_000.0).replace(".0 ", " ")
    n >= 1_000 -> "%.1f K".format(n / 1_000.0).replace(".0 ", " ")
    else -> "$n"
}

@Composable
private fun SongVideoSwitch(video: Boolean, onChange: (Boolean) -> Unit) {
    val x by animateFloatAsState(if (video) 1f else 0f, tween(300, easing = FastOutSlowInEasing), label = "sv")
    val w = 128.dp
    Box(Modifier.width(w * 2).height(40.dp).glass(CircleShape).padding(4.dp)) {
        Box(
            Modifier.width(w - 4.dp).fillMaxHeight()
                .graphicsLayer { translationX = x * (w - 4.dp).toPx() }
                .clip(CircleShape).background(TextMain)
        )
        Row(Modifier.fillMaxSize()) {
            listOf(false to "Canción", true to "Video").forEach { (v, label) ->
                val on = v == video
                val fg by animateColorAsState(if (on) Color(0xFF14102B) else TextDim, label = "svfg")
                Row(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable { onChange(v) },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (v) Icons.Rounded.SmartDisplay else Icons.Rounded.MusicNote, null, tint = fg, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Portada grande de un video de YouTube (miniatura HD recortada en cuadrado). */
@Composable
private fun YouTubeCover(t: Track, modifier: Modifier) {
    var url by remember(t.ref) { mutableStateOf("https://i.ytimg.com/vi/${t.ref}/hq720.jpg") }
    Box(modifier.clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(Source.YOUTUBE.color.copy(alpha = 0.5f), Color(0xFF1B1830))))) {
        AsyncImage(
            model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onError = { if (!url.contains("mqdefault")) url = t.artwork ?: "https://i.ytimg.com/vi/${t.ref}/mqdefault.jpg" },
        )
    }
}

@Composable
private fun ModeButton(icon: ImageVector, desc: String, on: Boolean, onClick: () -> Unit) {
    val tint by animateColorAsState(if (on) Accent else TextDim, label = "mode")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick) { Icon(icon, desc, tint = tint, modifier = Modifier.size(26.dp)) }
        Box(Modifier.size(4.dp).clip(CircleShape).background(if (on) Accent else Color.Transparent))
    }
}

@Composable
private fun Pill(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) TextMain else Color.White.copy(alpha = 0.10f), label = "pill")
    val fg by animateColorAsState(if (on) Color(0xFF14102B) else TextMain, label = "pillfg")
    Row(
        Modifier.height(38.dp).clip(CircleShape).background(bg)
            .border(1.dp, Color.White.copy(alpha = if (on) 0f else 0.18f), CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** Panel de letra (derecha de la portada). */
@Composable
private fun LyricsPanel(vm: MusicViewModel, modifier: Modifier) {
    val l = vm.lyrics
    var showPlain by remember(l) { mutableStateOf(false) }
    // Permiso para "escuchar" lo que suena (las ondas y el avatar siguen la música real)
    val ctx = LocalContext.current
    var listenOk by remember {
        mutableStateOf(androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED)
    }
    val askListen = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        listenOk = ok
        if (!ok) vm.message = "Sin ese permiso, el avatar baila al ritmo normal"
    }
    val avatarOn = vm.avatarShown && !showPlain
    if (avatarOn && listenOk) DisposableEffect(Unit) {
        val started = AudioReactive.start()
        if (!started) vm.message = "Tu teléfono no deja leer la música; el avatar baila al ritmo normal"
        onDispose { if (started) AudioReactive.stop() }
    }
    if (avatarOn) {
        AvatarCard(
            avatar = vm.activeAvatar, playing = vm.isPlaying,
            caption = if (l?.synced?.isNotEmpty() == true) "Modo avatar" else if (l?.instrumental == true) "Instrumental" else "Sin letra disponible",
            modifier = modifier, onClose = vm::toggleLyrics, onChange = { vm.avatarSheetOpen = true },
            onEnableReactive = if (!listenOk) ({ askListen.launch(android.Manifest.permission.RECORD_AUDIO) }) else null,
            footer = if (l?.plain != null) ({
                Text("Ver letra", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp).clip(CircleShape).clickable { showPlain = true }.padding(horizontal = 8.dp, vertical = 3.dp))
            }) else null,
        )
        return
    }
    Box(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            vm.lyricsLoading -> CircularProgressIndicator(Modifier.size(24.dp), color = Accent, strokeWidth = 2.dp)
            l != null && l.synced.isNotEmpty() -> SyncedLyrics(vm, l.synced)
            l?.plain != null -> Text(
                l.plain, color = TextDim, fontSize = 15.sp, lineHeight = 22.sp,
                modifier = Modifier.fillMaxSize().fadeEdges().verticalScroll(rememberScrollState()).padding(14.dp),
            )
            else -> Text("♪", color = TextFaint)
        }
    }
}

/** Desvanece arriba y abajo el contenido que se desplaza. */
private fun Modifier.fadeEdges(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.85f to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }

/** Letra sincronizada: resalta la línea actual y se desplaza sola. Tocar una línea salta a ese momento. */
@Composable
private fun SyncedLyrics(vm: MusicViewModel, lines: List<LyricLine>) {
    var pos by remember { mutableLongStateOf(vm.positionMs) }
    val base = vm.positionMs
    val playing = vm.isPlaying
    LaunchedEffect(base, playing) {
        pos = base
        if (playing) {
            val start = SystemClock.elapsedRealtime()
            while (true) { delay(120); pos = base + (SystemClock.elapsedRealtime() - start) }
        }
    }
    val active by remember(lines) { derivedStateOf { lines.indexOfLast { it.timeMs <= pos + 250 } } }
    val state = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val topPad = maxHeight * 0.32f
        LaunchedEffect(active) { if (active >= 0) state.animateScrollToItem(active) }
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = topPad, bottom = maxHeight * 0.6f),
            modifier = Modifier.fillMaxSize().fadeEdges(),
        ) {
            itemsIndexed(lines) { i, line ->
                val on = i == active
                val color by animateColorAsState(
                    when { on -> TextMain; i < active -> TextFaint.copy(alpha = 0.30f); else -> TextFaint }, label = "line",
                )
                Text(
                    line.text.ifBlank { "♪" }, color = color,
                    fontSize = if (on) 18.sp else 15.sp, lineHeight = if (on) 23.sp else 20.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { vm.seek(line.timeMs) }.padding(vertical = 6.dp),
                )
            }
        }
    }
}

// ======================= Playlists =======================

/** Botón (+) para añadir una canción a una playlist. */
@Composable
private fun AddButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Rounded.AddCircleOutline, "Añadir a playlist", tint = TextDim) }
}

@Composable
private fun PlaylistsScreen(vm: MusicViewModel, onOpen: (String) -> Unit, onOpenRemote: (RemotePlaylist) -> Unit, onSettings: () -> Unit, onDownloads: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.loadLibrary() }
    val spLikes = vm.remotePlaylists.firstOrNull { it.source == Source.SPOTIFY && it.isLikes }
    val ytLikes = vm.remotePlaylists.firstOrNull { it.source == Source.YOUTUBE && it.isLikes }
    val spLists = vm.remotePlaylists.filter { it.source == Source.SPOTIFY && !it.isLikes }
    val ytLists = vm.remotePlaylists.filter { it.source == Source.YOUTUBE && !it.isLikes }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Biblioteca", color = TextMain, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Me gusta, playlists y descargas", color = TextFaint, fontSize = 13.sp)
            }
            if (vm.libraryLoading) CircularProgressIndicator(Modifier.size(22.dp), color = Accent, strokeWidth = 2.dp)
            else IconButton(onClick = { vm.loadLibrary(force = true) }) { Icon(Icons.Rounded.Refresh, "Actualizar", tint = TextDim) }
            GlassIconButton(Icons.Rounded.Add, "Nueva playlist", { creating = true })
        }
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // ---- Descargas (sin internet) ----
            item {
                Row(
                    Modifier.fillMaxWidth().padding(4.dp).glass(RoundedCornerShape(18.dp)).clickable(onClick = onDownloads).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(Accent.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.DownloadForOffline, null, tint = TextMain)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Descargas", color = TextMain, fontWeight = FontWeight.SemiBold)
                        Text("${vm.library.items.size} canciones · suenan sin internet", color = TextFaint, fontSize = 12.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = TextDim)
                }
            }
            // ---- Me gusta ----
            item {
                Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LikesCard(
                        Source.SPOTIFY, spLikes, Modifier.weight(1f),
                        hint = when {
                            spLikes != null -> null
                            vm.libraryNeedsSpotifyRelogin -> "Toca para volver a iniciar sesión"
                            !vm.spotifyLoggedIn -> "Conéctalo en Ajustes"
                            vm.libraryLoading -> "Cargando…"
                            else -> "Toca para cargar"
                        },
                        onClick = {
                            when {
                                spLikes != null -> onOpenRemote(spLikes)
                                vm.libraryNeedsSpotifyRelogin -> vm.spotifyRelogin()
                                !vm.spotifyLoggedIn -> onSettings()
                                else -> vm.loadLibrary(force = true)
                            }
                        },
                    )
                    LikesCard(
                        Source.YOUTUBE, ytLikes, Modifier.weight(1f),
                        hint = when {
                            ytLikes != null -> null
                            !vm.ytLinked || vm.ytNeedsConnect -> "Toca para conectar"
                            vm.libraryLoading -> "Cargando…"
                            else -> "Toca para cargar"
                        },
                        onClick = {
                            when {
                                ytLikes != null -> onOpenRemote(ytLikes)
                                !vm.ytLinked || vm.ytNeedsConnect -> vm.connectYouTube()
                                else -> vm.loadLibrary(force = true)
                            }
                        },
                    )
                }
            }

            // ---- Mis playlists (Mi Música) ----
            item { SectionTitle("Mis playlists", "Mezclan Spotify, SoundCloud, YouTube y tus descargas") }
            if (vm.playlists.items.isEmpty()) item {
                Row(
                    Modifier.padding(4.dp).fillMaxWidth().glass(RoundedCornerShape(18.dp)).clickable { creating = true }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.AddCircleOutline, null, tint = Accent); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Crea tu primera playlist", color = TextMain, fontWeight = FontWeight.SemiBold)
                        Text("Luego toca (+) en cualquier canción para añadirla", color = TextFaint, fontSize = 12.sp)
                    }
                }
            }
            items(vm.playlists.items, key = { "mine-" + it.id }) { pl ->
                PlaylistRow(Collage = { if (pl.id == PlaylistStore.LIKES) LikesCover(58.dp) else Collage(pl.tracks, 58.dp) }, title = pl.name,
                    subtitle = "${pl.tracks.size} canciones", sources = pl.tracks.map { it.source }.distinct(),
                    onClick = { onOpen(pl.id) }, onPlay = if (pl.tracks.isNotEmpty()) ({ vm.playAll(pl.tracks) }) else null)
            }

            // ---- De Spotify / De YouTube ----
            if (spLists.isNotEmpty()) item { SectionTitle("De Spotify", null) }
            items(spLists, key = { "sp-" + it.id }) { rp -> RemoteRow(rp) { onOpenRemote(rp) } }
            if (ytLists.isNotEmpty()) item { SectionTitle("De YouTube", null) }
            items(ytLists, key = { "yt-" + it.id }) { rp -> RemoteRow(rp) { onOpenRemote(rp) } }
        }
    }
    if (creating) NameDialog("Nueva playlist", "", onDone = { vm.createPlaylistWith(it, null); creating = false }, onDismiss = { creating = false })
}

@Composable
private fun SectionTitle(title: String, subtitle: String?) {
    Column(Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp)) {
        Text(title, color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        subtitle?.let { Text(it, color = TextFaint, fontSize = 12.sp) }
    }
}

@Composable
private fun LikesCard(src: Source, p: RemotePlaylist?, modifier: Modifier, hint: String?, onClick: () -> Unit) {
    Column(
        modifier.height(120.dp).clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(src.color.copy(alpha = 0.55f), Color(0xFF1B1830))))
            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(26.dp))
        Column {
            Text("Me gusta", color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(if (p != null) "${src.label} · ${p.count} canciones" else "${src.label} · ${hint.orEmpty()}",
                color = TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlaylistRow(Collage: @Composable () -> Unit, title: String, subtitle: String, sources: List<Source>, onClick: () -> Unit, onPlay: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Collage()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                sources.sortedBy { it.ordinal }.forEach { SourceDot(it); Spacer(Modifier.width(4.dp)) }
                Spacer(Modifier.width(2.dp))
                Text(subtitle, color = TextDim, fontSize = 13.sp)
            }
        }
        if (onPlay != null) IconButton(onClick = onPlay) {
            Icon(Icons.Rounded.PlayCircle, "Reproducir", tint = TextMain, modifier = Modifier.size(34.dp))
        }
    }
}

@Composable
private fun RemoteRow(p: RemotePlaylist, onClick: () -> Unit) {
    PlaylistRow(
        Collage = {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(p.source.color.copy(alpha = 0.5f), Color(0xFF1B1830)))),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.LibraryMusic, null, tint = Color.White.copy(alpha = 0.7f))
                if (p.image != null) AsyncImage(p.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        },
        title = p.name, subtitle = "${p.count} canciones", sources = listOf(p.source), onClick = onClick, onPlay = null,
    )
}

/** Una playlist o "Me gusta" de Spotify / YouTube. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RemotePlaylistScreen(vm: MusicViewModel, onBack: () -> Unit) {
    val p = vm.openRemote
    if (p == null) { Column { TopBar("Playlist", onBack) {} }; return }
    val tracks = vm.remoteTracks
    Column(Modifier.fillMaxSize()) {
        TopBar(if (p.isLikes) "Me gusta de ${p.source.label}" else p.name, onBack) {}
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(4.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (p.isLikes) Box(Modifier.size(84.dp).clip(RoundedCornerShape(16.dp))
                            .background(Brush.linearGradient(listOf(p.source.color, Color(0xFF1B1830)))), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(36.dp))
                        } else Collage(tracks.take(4), 84.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(if (p.isLikes) "Me gusta" else p.name, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${if (tracks.isNotEmpty()) tracks.size else p.count} canciones", color = TextDim, fontSize = 13.sp)
                            Spacer(Modifier.height(4.dp)); SourceBadge(p.source)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.playAll(tracks.toList(), shuffled = false) }, enabled = tracks.isNotEmpty(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = TextMain, contentColor = Color(0xFF14102B))) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Reproducir")
                        }
                        Button(onClick = { vm.playAll(tracks.toList(), shuffled = true) }, enabled = tracks.isNotEmpty(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f), contentColor = TextMain)) {
                            Icon(Icons.Rounded.Shuffle, null)
                        }
                        Button(onClick = vm::saveRemoteCopy, enabled = tracks.isNotEmpty(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f), contentColor = TextMain)) {
                            Icon(Icons.Rounded.AddCircleOutline, null); Spacer(Modifier.width(4.dp)); Text("Guardar")
                        }
                    }
                    Text("«Guardar» la copia a tus playlists para mezclarla con canciones de otras apps.", color = TextFaint, fontSize = 12.sp)
                }
            }
            if (vm.remoteTracksLoading) item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), color = Accent, strokeWidth = 2.dp)
                }
            }
            itemsIndexed(tracks, key = { i, t -> "$i-${t.ref}" }) { i, t ->
                val now = vm.current?.ref == t.ref
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .then(if (now) Modifier.background(Color.White.copy(alpha = 0.08f)) else Modifier)
                        .combinedClickable(onClick = { vm.playAll(tracks.toList(), i) }, onLongClick = { vm.openAddSheet(t) })
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(t, Modifier.size(50.dp), RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = if (now) Accent else TextMain, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    AddButton { vm.openAddSheet(t) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistDetailScreen(vm: MusicViewModel, id: String?, onBack: () -> Unit) {
    val pl = vm.playlists.get(id)
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    if (pl == null) {
        Column { TopBar("Playlist", onBack) {}; Text("Esta playlist ya no existe", color = TextFaint, modifier = Modifier.padding(24.dp)) }
        return
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(pl.name, onBack) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Opciones", tint = TextMain) }
                DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = Color(0xF21C1930), shape = RoundedCornerShape(16.dp)) {
                    if (pl.id != PlaylistStore.LIKES) DropdownMenuItem(text = { Text("Cambiar nombre") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Añadir todo a la cola") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                        onClick = { menu = false; pl.tracks.forEach { vm.addToQueue(it) } })
                    if (pl.id != PlaylistStore.LIKES) DropdownMenuItem(text = { Text("Borrar playlist") }, leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                        onClick = { menu = false; deleting = true })
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(4.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Collage(pl.tracks, 96.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(pl.name, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val total = pl.tracks.sumOf { it.durationMs }
                            Text("${pl.tracks.size} canciones" + if (total > 0) " · ${total / 60000} min" else "", color = TextDim, fontSize = 13.sp)
                            Spacer(Modifier.height(4.dp))
                            Row { pl.tracks.map { it.source }.distinct().sortedBy { it.ordinal }.forEach { SourceBadge(it); Spacer(Modifier.width(4.dp)) } }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { vm.playAll(pl.tracks, shuffled = false) }, enabled = pl.tracks.isNotEmpty(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = TextMain, contentColor = Color(0xFF14102B))) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Reproducir")
                        }
                        Button(onClick = { vm.playAll(pl.tracks, shuffled = true) }, enabled = pl.tracks.isNotEmpty(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f), contentColor = TextMain)) {
                            Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Aleatorio")
                        }
                    }
                }
            }
            if (pl.tracks.isEmpty()) item {
                Text("Vacía. Busca canciones y usa ⋮ → «Añadir a playlist…».", color = TextFaint, modifier = Modifier.padding(16.dp))
            }
            itemsIndexed(pl.tracks, key = { i, t -> "$i-${t.source}-${t.ref}" }) { i, t ->
                var rowMenu by remember { mutableStateOf(false) }
                val now = vm.current?.ref == t.ref
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .then(if (now) Modifier.background(Color.White.copy(alpha = 0.08f)) else Modifier)
                        .combinedClickable(onClick = { vm.playAll(pl.tracks, i) }, onLongClick = { rowMenu = true })
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(t, Modifier.size(50.dp), RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = if (now) Accent else TextMain, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SourceBadge(t.source); Spacer(Modifier.width(6.dp))
                            Text(t.artist, color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box {
                        IconButton(onClick = { rowMenu = true }) { Icon(Icons.Rounded.MoreVert, "Más", tint = TextDim) }
                        DropdownMenu(rowMenu, onDismissRequest = { rowMenu = false }, containerColor = Color(0xF21C1930), shape = RoundedCornerShape(16.dp)) {
                            DropdownMenuItem(text = { Text("Añadir a la cola") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                                onClick = { rowMenu = false; vm.addToQueue(t) })
                            if (i > 0) DropdownMenuItem(text = { Text("Subir") }, leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null) },
                                onClick = { rowMenu = false; vm.playlists.move(pl.id, i, i - 1) })
                            if (i < pl.tracks.lastIndex) DropdownMenuItem(text = { Text("Bajar") }, leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null) },
                                onClick = { rowMenu = false; vm.playlists.move(pl.id, i, i + 1) })
                            DropdownMenuItem(text = { Text("Quitar de la playlist") }, leadingIcon = { Icon(Icons.Rounded.Close, null) },
                                onClick = { rowMenu = false; vm.playlists.removeAt(pl.id, i) })
                        }
                    }
                }
            }
        }
    }
    if (renaming) NameDialog("Cambiar nombre", pl.name, onDone = { vm.playlists.rename(pl.id, it); renaming = false }, onDismiss = { renaming = false })
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("¿Borrar «${pl.name}»?") }, text = { Text("Las canciones no se borran, solo la playlist.") },
        confirmButton = { TextButton(onClick = { deleting = false; vm.playlists.delete(pl.id); onBack() }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancelar") } },
        containerColor = Color(0xF21C1930),
    )
}

/** Portada de playlist: mosaico 2×2 con las primeras portadas. */
@Composable
private fun Collage(tracks: List<Track>, size: Dp) {
    val arts = tracks.filter { it.artwork != null }.distinctBy { it.artwork }.take(4)
    Box(Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Accent.copy(alpha = 0.6f), Color(0xFF1B1830)))),
        contentAlignment = Alignment.Center) {
        when {
            arts.size >= 4 -> Column {
                Row { Artwork(arts[0], Modifier.size(size / 2), RoundedCornerShape(0.dp)); Artwork(arts[1], Modifier.size(size / 2), RoundedCornerShape(0.dp)) }
                Row { Artwork(arts[2], Modifier.size(size / 2), RoundedCornerShape(0.dp)); Artwork(arts[3], Modifier.size(size / 2), RoundedCornerShape(0.dp)) }
            }
            arts.isNotEmpty() -> Artwork(arts[0], Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
            else -> Icon(Icons.Rounded.LibraryMusic, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(size / 2.5f))
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Nombre") }, shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent))
        },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        containerColor = Color(0xF21C1930),
    )
}

/** Portada de "Mis me gusta". */
@Composable
private fun LikesCover(size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4.5f)).background(Brush.linearGradient(listOf(Color(0xFFFF6FB5), Color(0xFF7C4DFF)))),
        contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(size / 2.2f)) }
}

/**
 * Panel inferior "Guardar en playlist": sube desde abajo con vidrio, el fondo se difumina.
 * Arriba: Cerrar y Crear playlist. La canción ya quedó en "Mis me gusta"; toca otras para añadir/quitar.
 */
@Composable
private fun AddSheet(vm: MusicViewModel) {
    var shown by remember { mutableStateOf<Track?>(null) }
    val open = vm.addToPlaylistTrack
    if (open != null) shown = open
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    LaunchedEffect(open) { if (open == null) { creating = false; newName = "" } }
    val close = { vm.addToPlaylistTrack = null }

    Box(Modifier.fillMaxSize()) {
        // Fondo oscurecido (toca para cerrar)
        AnimatedVisibility(open != null, enter = fadeIn(tween(250)), exit = fadeOut(tween(220))) {
            Box(Modifier.fillMaxSize().background(Color(0x8C05040C)).pointerInput(Unit) { detectTapGestures { close() } })
        }
        AnimatedVisibility(
            open != null, modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(260)) { it } + fadeOut(tween(220)),
        ) {
            val t = shown ?: return@AnimatedVisibility
            val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
            Column(
                Modifier.fillMaxWidth().heightIn(max = 620.dp)
                    .shadow(30.dp, shape)
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(Color(0xE0302A50), Color(0xF2161326))))
                    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.04f))), shape)
                    .pointerInput(Unit) { detectTapGestures { } } // no cerrar al tocar dentro
                    .navigationBarsPadding().imePadding()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(44.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
                Spacer(Modifier.height(10.dp))
                // Cerrar · título · Crear playlist
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = close, colors = ButtonDefaults.textButtonColors(containerColor = Color.White.copy(alpha = 0.10f), contentColor = TextMain)) {
                        Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Cerrar")
                    }
                    Text("Guardar en playlist", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = { creating = !creating }, colors = ButtonDefaults.textButtonColors(containerColor = Accent, contentColor = Color(0xFF14102B))) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Crear playlist", fontWeight = FontWeight.SemiBold)
                    }
                }
                // La canción
                Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(t, Modifier.size(52.dp), RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (vm.playlists.has(PlaylistStore.LIKES, t)) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Favorite, null, tint = Color(0xFFFF6FB5), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
                            Text("Guardada en Mis me gusta", color = Color(0xFFFF6FB5), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                // Nueva playlist
                AnimatedVisibility(creating) {
                    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(newName, { newName = it }, singleLine = true, placeholder = { Text("Nombre de la nueva playlist", color = TextFaint) },
                            shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = Color.White.copy(alpha = 0.2f)),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { if (newName.isNotBlank()) { vm.createPlaylistWith(newName, t); newName = ""; creating = false } }))
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { vm.createPlaylistWith(newName, t); newName = ""; creating = false }, enabled = newName.isNotBlank(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF14102B))) { Text("Crear") }
                    }
                }
                // Playlists (toca para añadir / quitar)
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(vm.playlists.items, key = { it.id }) { pl ->
                        val inside = pl.tracks.any { it.source == t.source && it.ref == t.ref }
                        val chk by animateColorAsState(if (inside) Accent else Color.Transparent, label = "chk")
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { vm.togglePlaylist(pl.id, t) }.padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (pl.id == PlaylistStore.LIKES) LikesCover(46.dp) else Collage(pl.tracks, 46.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(pl.name, color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${pl.tracks.size} canciones", color = TextDim, fontSize = 12.sp)
                            }
                            Box(Modifier.size(26.dp).clip(CircleShape).background(chk)
                                .border(2.dp, if (inside) Accent else Color.White.copy(alpha = 0.35f), CircleShape), contentAlignment = Alignment.Center) {
                                if (inside) Icon(Icons.Rounded.Check, null, tint = Color(0xFF14102B), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ======================= SoundCloud (sin claves) =======================

/** Si la página es una canción de SoundCloud (soundcloud.com/artista/cancion), devuelve su enlace limpio. */
private fun scTrackUrl(url: String?): String? {
    val u = Uri.parse(url ?: return null)
    if (!u.host.orEmpty().endsWith("soundcloud.com")) return null
    val seg = u.pathSegments
    if (seg.size != 2) return null
    val reservedFirst = setOf("search", "discover", "stream", "you", "upload", "charts", "pages", "settings", "notifications", "messages",
        "people", "tags", "popular", "terms-of-use", "jobs", "imprint", "pro", "feed", "signin", "login", "home", "library", "creators",
        "mobile", "connect", "apps", "for", "artists", "premium", "go", "download", "explore", "station", "stations", "playlists")
    val reservedSecond = setOf("sets", "tracks", "likes", "reposts", "albums", "popular-tracks", "following", "followers", "comments", "spotlight", "toptracks")
    if (seg[0] in reservedFirst || seg[1] in reservedSecond) return null
    return "https://soundcloud.com/${seg[0]}/${seg[1]}"
}

/**
 * SoundCloud dentro de la app: navegas su sitio (buscar, artistas, listas) y cuando abres una canción
 * aparece una barra para reproducirla en Mi Música (con el Widget oficial) o añadirla a una playlist.
 */
@Composable
private fun SoundCloudBrowser(vm: MusicViewModel, query: String, onClose: () -> Unit) {
    var pageUrl by remember { mutableStateOf<String?>(null) }
    var pick by remember { mutableStateOf<Track?>(null) }
    var loading by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    BackHandler { val w = web; if (w != null && w.canGoBack()) w.goBack() else onClose() }
    val trackUrl = scTrackUrl(pageUrl)
    LaunchedEffect(trackUrl) {
        pick = null
        if (trackUrl == null) return@LaunchedEffect
        loading = true
        pick = runCatching { vm.soundcloud.fromUrl(trackUrl) }.getOrNull()
        loading = false
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF0B0A14)).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(Icons.Rounded.Close, "Cerrar", onClose)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceDot(Source.SOUNDCLOUD, Modifier.size(10.dp)); Spacer(Modifier.width(8.dp))
                    Text("SoundCloud", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Text("Abre una canción para reproducirla en Mi Música", color = TextFaint, fontSize = 12.sp)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : android.webkit.WebViewClient() {
                            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) { pageUrl = url }
                            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                                val host = request.url.host.orEmpty()
                                return !(host.endsWith("soundcloud.com") || host.endsWith("sndcdn.com"))
                            }
                        }
                        loadUrl(if (query.isBlank()) "https://soundcloud.com/discover" else "https://soundcloud.com/search/sounds?q=" + Uri.encode(query))
                        web = this
                    }
                },
                onRelease = { it.stopLoading(); it.destroy() },
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Barra de la canción abierta
        AnimatedVisibility(trackUrl != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            Row(
                Modifier.padding(10.dp).fillMaxWidth().glass(RoundedCornerShape(22.dp), 1.3f).background(Color(0x99120F22)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val t = pick
                if (t != null) Artwork(t, Modifier.size(48.dp), RoundedCornerShape(10.dp))
                else Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), color = Source.SOUNDCLOUD.color, strokeWidth = 2.dp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(t?.title ?: "Cargando…", color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t?.artist.orEmpty(), color = TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (t != null) {
                    IconButton(onClick = { vm.openAddSheet(t) }) { Icon(Icons.Rounded.AddCircleOutline, "Añadir a playlist", tint = TextMain) }
                    Button(onClick = { web?.evaluateJavascript("document.querySelectorAll('audio,video').forEach(function(m){m.pause()})", null); vm.playNow(t); onClose() },
                        shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = Source.SOUNDCLOUD.color, contentColor = Color.White)) {
                        Icon(Icons.Rounded.PlayArrow, null); Text("Reproducir")
                    }
                }
            }
        }
    }
}

// ======================= Descargas =======================

@Composable
private fun LibraryScreen(vm: MusicViewModel, onBack: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.importFiles(it) }
    val items = vm.library.items
    Column(Modifier.fillMaxSize()) {
        TopBar("Descargas", onBack) {}
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(4.dp).glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${items.size} canciones · ${"%.1f".format(vm.library.sizeBytes / 1_048_576.0)} MB",
                        color = TextMain, fontWeight = FontWeight.SemiBold)
                    Text("Suenan sin internet. Puedes importar tus propios archivos (MP3, M4A, FLAC…) o descargar de SoundCloud las canciones que el artista permite descargar.",
                        color = TextFaint, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { vm.playAll(items.toList()) }, enabled = items.isNotEmpty(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = TextMain, contentColor = Color(0xFF14102B))) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Reproducir")
                        }
                        Button(onClick = { vm.playAll(items.shuffled()) }, enabled = items.isNotEmpty(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f), contentColor = TextMain)) {
                            Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Aleatorio")
                        }
                    }
                    OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }, shape = CircleShape, modifier = Modifier.fillMaxWidth(),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))) {
                        Icon(Icons.Rounded.LibraryAdd, null, tint = TextMain); Spacer(Modifier.width(8.dp))
                        Text("Importar música del teléfono", color = TextMain)
                    }
                }
            }
            itemsIndexed(items, key = { _, t -> t.ref }) { i, t ->
                var confirm by remember { mutableStateOf(false) }
                val now = vm.current?.ref == t.ref
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .then(if (now) Modifier.background(Color.White.copy(alpha = 0.08f)) else Modifier)
                        .clickable { vm.playAll(items.toList(), i) }.padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(t, Modifier.size(52.dp), RoundedCornerShape(12.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = if (now) Accent else TextMain, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(t.artist.ifBlank { null }, fmt(t.durationMs)).joinToString(" · "), color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    AddButton { vm.openAddSheet(t) }
                    IconButton(onClick = { confirm = true }) { Icon(Icons.Rounded.DeleteOutline, "Borrar", tint = TextFaint) }
                }
                if (confirm) AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text("¿Borrar del teléfono?") }, text = { Text(t.title) },
                    confirmButton = { TextButton(onClick = { confirm = false; vm.deleteLocal(t) }) { Text("Borrar") } },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
                    containerColor = Color(0xF21C1930),
                )
            }
        }
    }
}

// ======================= Ecualizador =======================

@Composable
private fun EqualizerScreen(vm: MusicViewModel, onBack: () -> Unit) {
    val fx = vm.fx
    Column(Modifier.fillMaxSize()) {
        TopBar("Ecualizador", onBack) {
            Switch(
                checked = fx.enabled, onCheckedChange = { fx.toggle(it) }, enabled = fx.available,
                colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White),
            )
        }
        if (!fx.available) {
            Text("Tu teléfono no tiene ecualizador disponible para apps.", color = TextFaint, modifier = Modifier.padding(24.dp))
            return
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Presets
            Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Estilo", color = TextMain, fontWeight = FontWeight.SemiBold)
                FlowRowSimple(listOf(-1) + fx.presets.indices.toList()) { i ->
                    val sel = fx.preset == i
                    Text(
                        if (i == -1) "Personalizado" else fx.presets[i],
                        color = if (sel) Color(0xFF14102B) else TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .then(if (sel) Modifier.clip(CircleShape).background(TextMain) else Modifier.glass(CircleShape, 0.8f))
                            .clickable { if (i >= 0) fx.usePreset(i) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            // Bandas
            Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Bandas", color = TextMain, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("Restablecer", color = TextFaint, fontSize = 13.sp, modifier = Modifier.clickable { fx.reset() })
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().height(240.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (b in 0 until fx.bandCount) {
                        val lvl = fx.levels.getOrElse(b) { 0 }
                        val frac = (lvl - fx.minLevel).toFloat() / (fx.maxLevel - fx.minLevel)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("%+d".format(lvl / 100), color = if (fx.enabled) TextMain else TextFaint, fontSize = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            VerticalSlider(
                                value = frac, enabled = fx.enabled,
                                onChange = { f -> fx.setLevel(b, (fx.minLevel + f * (fx.maxLevel - fx.minLevel)).toInt()) },
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.height(6.dp))
                            val hz = fx.frequencies.getOrElse(b) { 0 }
                            Text(if (hz >= 1000) "${hz / 1000}k" else "$hz", color = TextFaint, fontSize = 11.sp)
                        }
                    }
                }
                Text("dB arriba · Hz abajo", color = TextFaint, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp))
            }
            // Graves
            if (fx.bassSupported) Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                Row {
                    Text("Refuerzo de graves", color = TextMain, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${fx.bassStrength / 10}%", color = TextDim, fontSize = 13.sp)
                }
                Slider(
                    value = fx.bassStrength / 1000f, onValueChange = { fx.setBass((it * 1000).toInt()) }, enabled = fx.enabled,
                    colors = SliderDefaults.colors(thumbColor = TextMain, activeTrackColor = Accent, inactiveTrackColor = Color.White.copy(alpha = 0.15f)),
                )
            }
            // A qué se aplica
            Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Dónde se aplica", color = TextMain, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceDot(Source.LOCAL); Spacer(Modifier.width(8.dp))
                    Text("Descargas: siempre", color = TextDim, fontSize = 14.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SourceDot(Source.YOUTUBE); Spacer(Modifier.width(4.dp)); SourceDot(Source.SOUNDCLOUD); Spacer(Modifier.width(8.dp))
                            Text("YouTube y SoundCloud", color = TextDim, fontSize = 14.sp)
                        }
                        Text("Experimental: no todos los teléfonos lo permiten", color = TextFaint, fontSize = 12.sp)
                    }
                    Switch(
                        checked = fx.global, onCheckedChange = { vm.setGlobalEq(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceDot(Source.SPOTIFY); Spacer(Modifier.width(8.dp))
                    Text("Spotify: usa su propio ecualizador (Spotify → Ajustes → Calidad de audio → Ecualizador)",
                        color = TextFaint, fontSize = 12.sp)
                }
            }
        }
    }
}

/** Deslizador vertical para las bandas del ecualizador. */
@Composable
private fun VerticalSlider(value: Float, enabled: Boolean, onChange: (Float) -> Unit, modifier: Modifier) {
    val color = if (enabled) Accent else Color.White.copy(alpha = 0.25f)
    Canvas(
        modifier.width(34.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectVerticalDragGestures { change, _ ->
                    change.consume(); onChange((1f - change.position.y / size.height).coerceIn(0f, 1f))
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { o -> onChange((1f - o.y / size.height).coerceIn(0f, 1f)) }
            }
    ) {
        val w = 6.dp.toPx()
        val x = size.width / 2 - w / 2
        val y = size.height * (1f - value.coerceIn(0f, 1f))
        val mid = size.height / 2
        drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(x, 0f), Size(w, size.height), CornerRadius(w / 2))
        // Relleno desde el centro (0 dB) hasta el valor
        drawRoundRect(color, Offset(x, minOf(y, mid)), Size(w, kotlin.math.abs(mid - y)), CornerRadius(w / 2))
        drawLine(Color.White.copy(alpha = 0.3f), Offset(x - 4.dp.toPx(), mid), Offset(x + w + 4.dp.toPx(), mid), 1.dp.toPx())
        drawCircle(if (enabled) Color.White else Color.White.copy(alpha = 0.4f), radius = 10.dp.toPx(), center = Offset(size.width / 2, y))
    }
}

// ======================= Personalizar =======================

@Composable
private fun LookScreen(vm: MusicViewModel, onBack: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { vm.setBackgroundPhoto(it) }
    var confirmReset by remember { mutableStateOf(false) }
    val save = { vm.saveLook() }
    val sliderColors = SliderDefaults.colors(thumbColor = TextMain, activeTrackColor = Accent, inactiveTrackColor = Color.White.copy(alpha = 0.15f))
    Column(Modifier.fillMaxSize()) {
        TopBar("Personalizar", onBack) {
            TextButton(onClick = { confirmReset = true }) { Text("Restablecer", color = TextDim) }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ---- Fondo ----
            Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Fondo", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(BgMode.ARTWORK to "Portada", BgMode.PHOTO to "Tu foto", BgMode.GRADIENT to "Degradado").forEach { (m, label) ->
                        val on = Look.bgMode == m
                        Text(label, color = if (on) Color(0xFF14102B) else TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f).clip(CircleShape)
                                .background(if (on) TextMain else Color.White.copy(alpha = 0.08f))
                                .clickable {
                                    if (m == BgMode.PHOTO && Look.photo == null) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    else { Look.bgMode = m; save() }
                                }.padding(vertical = 10.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                when (Look.bgMode) {
                    BgMode.ARTWORK -> Text("Usa la portada de la canción que está sonando.", color = TextFaint, fontSize = 13.sp)
                    BgMode.PHOTO -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))) {
                            Look.photo?.let { AsyncImage(java.io.File(it), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                        }
                        Spacer(Modifier.width(12.dp))
                        OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            shape = CircleShape, border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))) {
                            Icon(Icons.Rounded.Image, null, tint = TextMain); Spacer(Modifier.width(6.dp)); Text("Elegir foto o GIF", color = TextMain)
                        }
                    }
                    BgMode.GRADIENT -> FlowRowSimple(Look.gradients.indices.toList()) { gi ->
                        val (name, cols) = Look.gradients[gi]
                        val on = Look.gradient == gi
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { Look.gradient = gi; save() }) {
                            Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)).background(Brush.verticalGradient(cols))
                                .border(if (on) 3.dp else 1.dp, if (on) Accent else Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp)))
                            Text(name, color = if (on) TextMain else TextFaint, fontSize = 11.sp)
                        }
                    }
                }
                if (Look.bgMode == BgMode.PHOTO) {
                    Text("Puede ser una foto o un GIF animado de tu galería, o pega el enlace directo de un GIF:", color = TextFaint, fontSize = 12.sp)
                    var gifUrl by remember { mutableStateOf("") }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(gifUrl, { gifUrl = it }, singleLine = true, placeholder = { Text("https://…gif", color = TextFaint) },
                            shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = Color.White.copy(alpha = 0.2f)))
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { vm.setBackgroundFromUrl(gifUrl) }, enabled = gifUrl.isNotBlank(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF14102B))) { Text("Usar") }
                    }
                }
                if (Look.bgMode != BgMode.GRADIENT) {
                    Row { Text("Desenfoque", color = TextDim, modifier = Modifier.weight(1f)); Text("${(Look.blur * 100).toInt()}%", color = TextFaint, fontSize = 13.sp) }
                    Slider(Look.blur, { Look.blur = it }, onValueChangeFinished = save, colors = sliderColors)
                }
                Row { Text("Oscurecer", color = TextDim, modifier = Modifier.weight(1f)); Text("${(Look.dim * 100).toInt()}%", color = TextFaint, fontSize = 13.sp) }
                Slider(Look.dim, { Look.dim = it }, onValueChangeFinished = save, colors = sliderColors)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Portada en «Reproduciendo»", color = TextMain)
                        Text("Al abrir la canción, el fondo es su portada", color = TextFaint, fontSize = 12.sp)
                    }
                    Switch(Look.nowPlayingArtwork, { Look.nowPlayingArtwork = it; save() },
                        colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White))
                }
            }

            // ---- Efectos ----
            Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Efectos", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                FlowRowSimple(Effect.entries) { e ->
                    val on = Look.effect == e
                    Text(e.label, color = if (on) Color(0xFF14102B) else TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(CircleShape).background(if (on) TextMain else Color.White.copy(alpha = 0.08f))
                            .clickable { Look.effect = e; save() }.padding(horizontal = 14.dp, vertical = 9.dp))
                }
                if (Look.effect != Effect.NONE) {
                    @Composable
                    fun fxSlider(label: String, value: Float, shown: String, set: (Float) -> Unit) {
                        Row { Text(label, color = TextDim, modifier = Modifier.weight(1f)); Text(shown, color = TextFaint, fontSize = 13.sp) }
                        Slider(value, set, onValueChangeFinished = save, colors = sliderColors)
                    }
                    fxSlider("Cantidad", Look.effAmount, "${(12 + Look.effAmount * 228).toInt()}") { Look.effAmount = it }
                    fxSlider("Velocidad", (Look.effSpeed - 0.2f) / 2.8f, "%.1fx".format(Look.effSpeed)) { Look.effSpeed = 0.2f + it * 2.8f }
                    fxSlider("Tamaño", (Look.effSize - 0.5f) / 1.5f, "%.1fx".format(Look.effSize)) { Look.effSize = 0.5f + it * 1.5f }
                    fxSlider("Opacidad", (Look.effOpacity - 0.15f) / 0.85f, "${(Look.effOpacity * 100).toInt()}%") { Look.effOpacity = 0.15f + it * 0.85f }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Usar mi color principal", color = TextMain, modifier = Modifier.weight(1f))
                        Switch(Look.effAccent, { Look.effAccent = it; save() },
                            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White))
                    }
                }
            }

            // ---- Color ----
            Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Color principal", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                FlowRowSimple(Look.swatches) { c ->
                    val on = Look.accent == c
                    Box(Modifier.size(40.dp).clip(CircleShape).background(c)
                        .border(if (on) 3.dp else 0.dp, if (on) TextMain else Color.Transparent, CircleShape)
                        .clickable { Look.accent = c; save() }, contentAlignment = Alignment.Center) {
                        if (on) Icon(Icons.Rounded.Check, null, tint = Color(0xFF14102B), modifier = Modifier.size(20.dp))
                    }
                }
                Text("O elige cualquier tono:", color = TextFaint, fontSize = 13.sp)
                var hue by remember { mutableFloatStateOf(run { val hsv = FloatArray(3); android.graphics.Color.colorToHSV(Look.accent.toArgb(), hsv); hsv[0] }) }
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(10.dp).clip(CircleShape)
                        .background(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 0.6f, 1f) })))
                    Slider(hue / 360f, { hue = it * 360f; Look.accent = Color.hsv(hue, 0.6f, 1f) }, onValueChangeFinished = save,
                        colors = SliderDefaults.colors(thumbColor = Color.hsv(hue, 0.6f, 1f), activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent))
                }
                // Vista previa
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill(Icons.Rounded.Lyrics, "Letra", true) {}
                    Pill(Icons.Rounded.AllInclusive, "Autoplay", false) {}
                    Icon(Icons.Rounded.Shuffle, null, tint = Accent)
                    Text("Así se ve", color = Accent, fontWeight = FontWeight.Bold)
                }
            }

            // ---- Vidrio ----
            Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row { Text("Efecto vidrio", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(when { Look.glass < 0.75f -> "Sutil"; Look.glass > 1.3f -> "Intenso"; else -> "Normal" }, color = TextFaint, fontSize = 13.sp) }
                Slider((Look.glass - 0.4f) / 1.4f, { Look.glass = 0.4f + it * 1.4f }, onValueChangeFinished = save, colors = sliderColors)
            }

            // ---- Nombre ----
            Column(Modifier.fillMaxWidth().glass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Nombre de la app", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                var name by remember { mutableStateOf(Look.title) }
                OutlinedTextField(name, { name = it.take(24); Look.title = name.ifBlank { "Mi Música" }; save() }, singleLine = true,
                    label = { Text("Título de la pantalla de inicio") }, shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth())
            }
        }
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("¿Restablecer la apariencia?") }, text = { Text("Vuelve el fondo, color, vidrio y nombre originales.") },
        confirmButton = { TextButton(onClick = { confirmReset = false; vm.resetLook() }) { Text("Restablecer") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancelar") } },
        containerColor = Color(0xF21C1930),
    )
}

// ======================= Cola =======================

@Composable
private fun QueueScreen(vm: MusicViewModel, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Cola de reproducción", onBack) {
            if (vm.queue.isNotEmpty()) TextButton(onClick = vm::clearQueue) { Text("Vaciar", color = TextDim) }
        }
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.AllInclusive, null, tint = Accent)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Autoplay", color = TextMain, fontWeight = FontWeight.SemiBold)
                Text("Al terminar, sigue con canciones parecidas", color = TextFaint, fontSize = 12.sp)
            }
            Switch(checked = vm.autoplay, onCheckedChange = { vm.toggleAutoplay() },
                colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White))
        }
        if (vm.queue.isNotEmpty()) TextButton(onClick = vm::saveQueueAsPlaylist, modifier = Modifier.padding(start = 8.dp)) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, tint = TextDim); Spacer(Modifier.width(6.dp))
            Text("Guardar cola como playlist", color = TextDim)
        }
        if (vm.queue.isEmpty()) {
            Text("La cola está vacía.\nToca una canción para reproducirla o usa ⋮ → Añadir a la cola.",
                color = TextFaint, modifier = Modifier.padding(24.dp))
        }
        LazyColumn(contentPadding = PaddingValues(12.dp)) {
            itemsIndexed(vm.queue, key = { i, t -> "$i-${t.ref}" }) { i, t ->
                val now = i == vm.index
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        .then(if (now) Modifier.glass(RoundedCornerShape(16.dp)) else Modifier.clip(RoundedCornerShape(16.dp)))
                        .clickable { vm.playIndex(i) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(t, Modifier.size(48.dp), RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = if (now) Accent else TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SourceBadge(t.source); Spacer(Modifier.width(6.dp))
                            if (t.ref in vm.autoplayRefs) {
                                Text("Autoplay", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.width(6.dp))
                            }
                            Text(t.artist, color = TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (now && vm.isPlaying) Icon(Icons.Rounded.GraphicEq, null, tint = Accent)
                    AddButton { vm.openAddSheet(t) }
                    IconButton(onClick = { vm.removeFromQueue(i) }) { Icon(Icons.Rounded.Close, "Quitar", tint = TextFaint) }
                }
            }
        }
    }
}

// ======================= Ajustes =======================

@Composable
private fun SettingsScreen(vm: MusicViewModel, onBack: () -> Unit, onEq: () -> Unit, onLook: () -> Unit) {
    val ctx = LocalContext.current
    val p = vm.prefs
    Column(Modifier.fillMaxSize()) {
        TopBar("Ajustes", onBack) {}
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (vm.batteryLimited) item { BatteryCard(vm) }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Accent.copy(alpha = 0.45f), Color.White.copy(alpha = 0.06f))))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                        .clickable(onClick = onLook).padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Palette, null, tint = TextMain)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Personalizar", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text("Fondo, foto, colores, vidrio y nombre", color = TextDim, fontSize = 13.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = TextDim)
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().glass().clickable { vm.avatarSheetOpen = true }.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Face, null, tint = TextMain)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Avatar sin letra", color = TextMain, fontWeight = FontWeight.SemiBold)
                        Text(if (vm.avatarChoice == Avatars.AUTO) "Automático (según el género)" else vm.activeAvatar.name,
                            color = TextDim, fontSize = 13.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = TextDim)
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().glass().clickable(onClick = onEq).padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = Accent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Ecualizador", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(if (vm.fx.enabled) "Activado" else "Desactivado", color = TextDim, fontSize = 13.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = TextDim)
                }
            }
            item {
                SettingsCard(Source.SPOTIFY, "Requiere Spotify Premium y la app de Spotify instalada.") {
                    Steps("1. Abre el panel de desarrolladores de Spotify e inicia sesión con tu cuenta:")
                    LinkButton(ctx, "Abrir Spotify for Developers", "https://developer.spotify.com/dashboard", Source.SPOTIFY.color)
                    Steps("2. Crea la app (o abre la tuya → Settings → Edit). En «Redirect URIs» pega esto (tócalo para copiarlo):")
                    CopyLine(ctx, SpotifyService.REDIRECT_URI)
                    Steps("3. En «Which API/SDKs» marca «Web API» y «Android». En la parte de Android pon estos dos datos:")
                    Text("Package name", color = TextFaint, fontSize = 12.sp)
                    CopyLine(ctx, ctx.packageName)
                    Text("SHA1 fingerprint", color = TextFaint, fontSize = 12.sp)
                    val sha1 = remember { SpotifyRemote.signingSha1(ctx) }
                    CopyLine(ctx, sha1)
                    Steps("Guarda. Copia el «Client ID» y pégalo aquí:")
                    KeyField(ctx, "Client ID", p.spotifyClientId) { p.spotifyClientId = it; vm.settingsVersion++ }
                    Steps("4. Inicia sesión (para buscar y recomendaciones):")
                    if (vm.spotifyLoggedIn) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("✔ Sesión iniciada", color = Color(0xFF7CF0A8), modifier = Modifier.weight(1f))
                            TextButton(onClick = vm::spotifyLogout) { Text("Cerrar sesión", color = TextDim) }
                        }
                    } else {
                        Button(
                            onClick = { if (p.spotifyClientId.isBlank()) vm.message = "Primero pega tu Client ID (paso 3)" else vm.spotify.startLogin() },
                            colors = ButtonDefaults.buttonColors(containerColor = Source.SPOTIFY.color, contentColor = Color.Black),
                            shape = CircleShape, modifier = Modifier.fillMaxWidth(),
                        ) { Text("Iniciar sesión con Spotify", fontWeight = FontWeight.SemiBold) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Reproducir dentro de Mi Música", color = TextMain)
                            Text("Sin abrir la app de Spotify (experimental en teléfono)", color = TextFaint, fontSize = 12.sp)
                        }
                        var inApp by remember { mutableStateOf(p.spotifyInApp) }
                        Switch(inApp, { inApp = it; vm.setSpotifyInApp(it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White))
                    }
                    Text(
                        when {
                            vm.spWebState == "ready" -> "✔ Spotify suena dentro de Mi Música"
                            vm.spWebState == "loading" -> "Preparando el reproductor de Spotify…"
                            vm.spWebError != null -> "⚠ ${vm.spWebError}"
                            p.spotifyInApp && vm.spotifyLoggedIn -> "Vuelve a iniciar sesión en Spotify para activarlo"
                            p.spotifyInApp -> "Inicia sesión para activarlo"
                            else -> "Se usa la app de Spotify"
                        },
                        color = if (vm.spWebState == "ready") Color(0xFF7CF0A8) else if (vm.spWebError != null) Color(0xFFFFB4A8) else TextFaint, fontSize = 12.sp,
                    )
                    Text(
                        "Widevine (DRM de Spotify): " + when (val w = vm.spWidevine) { null -> "funciona ✔"; else -> w } + " · app ${BuildConfig.VERSION_NAME}",
                        color = if (vm.spWidevine == null) Color(0xFF7CF0A8) else TextFaint, fontSize = 12.sp,
                    )
                    if (vm.spotifyLoggedIn) TextButton(onClick = vm::spotifyRelogin) { Text("Volver a iniciar sesión en Spotify", color = Source.SPOTIFY.color) }
                    Steps("5. Opcional: autoriza la app de Spotify (solo se usa si apagas «Reproducir dentro de Mi Música»). Spotify te pedirá «Aceptar»:")
                    if (vm.spotifyRemoteOk) {
                        Text("✔ Mi Música controla la app de Spotify", color = Color(0xFF7CF0A8))
                    } else {
                        OutlinedButton(
                            onClick = vm::authorizeSpotifyRemote, shape = CircleShape, modifier = Modifier.fillMaxWidth(),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Source.SPOTIFY.color),
                        ) { Text("Autorizar en la app de Spotify", color = Source.SPOTIFY.color, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            item {
                SettingsCard(Source.YOUTUBE, "Busca en YouTube y YouTube Music. La clave es gratis.") {
                    Steps("1. Crea un proyecto en Google Cloud (inicia sesión con tu cuenta de Google):")
                    LinkButton(ctx, "Crear proyecto en Google Cloud", "https://console.cloud.google.com/projectcreate", Source.YOUTUBE.color)
                    Steps("2. Activa la «YouTube Data API v3» en ese proyecto (botón «Habilitar»):")
                    LinkButton(ctx, "Activar YouTube Data API v3", "https://console.cloud.google.com/apis/library/youtube.googleapis.com", Source.YOUTUBE.color)
                    Steps(
                        "3. «Crear credenciales» → «Clave de API» y ponle un nombre.",
                        "   • «Restricciones de API»: en Filtrar escribe youtube, marca solo «YouTube Data API v3» → Aceptar.",
                        "   • «Restricciones de aplicaciones»: deja «Ninguna» (con «Apps para Android» no funciona).",
                        "   • Ignora el aviso de «cuenta de servicio» (es para Gemini).",
                        "   • Toca Crear, copia la clave y pégala aquí:",
                    )
                    LinkButton(ctx, "Abrir Credenciales", "https://console.cloud.google.com/apis/credentials", Source.YOUTUBE.color)
                    KeyField(ctx, "Clave de API", p.youtubeKey, secret = true) { p.youtubeKey = it; vm.settingsVersion++ }

                    Spacer(Modifier.height(8.dp))
                    Text("Tus «Me gusta» y playlists de YouTube (opcional)", color = TextMain, fontWeight = FontWeight.SemiBold)
                    Steps("Se hace una sola vez, en el mismo proyecto de Google Cloud:",
                        "4. Configura la pantalla de inicio de sesión: nombre «Mi Música», tu correo; en Público elige «Externo».")
                    LinkButton(ctx, "Configurar inicio de sesión de Google", "https://console.cloud.google.com/auth/overview", Source.YOUTUBE.color)
                    Steps("5. En «Público» → «Usuarios de prueba» → agrega tu correo de Gmail (el de tu YouTube).")
                    LinkButton(ctx, "Abrir Público / usuarios de prueba", "https://console.cloud.google.com/auth/audience", Source.YOUTUBE.color)
                    Steps("6. Crea un «ID de cliente» de tipo «Android» con estos datos:")
                    LinkButton(ctx, "Crear ID de cliente de Android", "https://console.cloud.google.com/auth/clients/create", Source.YOUTUBE.color)
                    Text("Nombre del paquete", color = TextFaint, fontSize = 12.sp)
                    CopyLine(ctx, ctx.packageName)
                    Text("Huella SHA-1", color = TextFaint, fontSize = 12.sp)
                    CopyLine(ctx, remember { SpotifyRemote.signingSha1(ctx) })
                    Steps("7. Toca Conectar y elige tu cuenta. Si Google dice «no verificada», toca «Continuar» (la app es tuya).")
                    if (vm.ytLinked && !vm.ytNeedsConnect) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("✔ Cuenta de YouTube conectada", color = Color(0xFF7CF0A8), modifier = Modifier.weight(1f))
                            TextButton(onClick = vm::disconnectYouTube) { Text("Desconectar", color = TextDim) }
                        }
                    } else {
                        Button(onClick = vm::connectYouTube, shape = CircleShape, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Source.YOUTUBE.color, contentColor = Color.White)) {
                            Text("Conectar mi cuenta de YouTube", fontWeight = FontWeight.SemiBold)
                        }
                        vm.ytError?.let { err ->
                            Text("⚠ $err", color = Color(0xFFFFB4A8), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
            item {
                SettingsCard(Source.SOUNDCLOUD, "No necesitas claves ni cuenta de desarrollador. Suena con el reproductor oficial de SoundCloud.") {
                    Steps(
                        "• Al buscar, toca «Buscar en SoundCloud» al final de los resultados.",
                        "• O comparte/pega un enlace de SoundCloud en Mi Música.",
                    )
                    Button(onClick = { vm.openSoundCloud("") }, shape = CircleShape, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Source.SOUNDCLOUD.color, contentColor = Color.White)) {
                        Text("Explorar SoundCloud", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().glass().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SystemUpdate, null, tint = Accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Actualizaciones", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Versión instalada: ${vm.updater.currentVersion}", color = TextDim, fontSize = 13.sp)
                    Text(
                        if (vm.updater.enabled) "Cada vez que se cambie el código, la versión nueva te aparecerá al abrir la app."
                        else "Esta copia no se instaló desde GitHub, así que no puede buscar actualizaciones.",
                        color = TextFaint, fontSize = 13.sp,
                    )
                    if (vm.updater.enabled) {
                        Button(
                            onClick = { vm.checkForUpdates(manual = true) }, enabled = !vm.checkingUpdate, shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f), contentColor = TextMain),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (vm.checkingUpdate) "Buscando…" else "Buscar actualizaciones") }
                        Steps("Solo si tu repositorio de GitHub es privado: token de lectura (Contents: Read-only):")
                        LinkButton(ctx, "Crear token en GitHub", "https://github.com/settings/personal-access-tokens/new", Accent)
                        KeyField(ctx, "Token de GitHub (opcional)", p.githubToken, secret = true) { p.githubToken = it }
                    }
                }
            }
            item {
                Text("Las claves se guardan solo en este teléfono. Esta app es de uso personal.",
                    color = TextFaint, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 6.dp))
            }
        }
    }
}

@Composable
private fun SettingsCard(s: Source, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glass().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(s.color))
            Spacer(Modifier.width(10.dp))
            Text(s.label, color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
        Text(subtitle, color = TextDim, fontSize = 13.sp)
        content()
    }
}

@Composable
private fun Steps(vararg lines: String) {
    lines.forEach { Text(it, color = TextFaint, fontSize = 13.sp) }
}

@Composable
private fun CopyLine(ctx: Context, text: String) {
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(12.dp), 0.8f).clickable {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("uri", text))
            android.widget.Toast.makeText(ctx, "Copiado", android.widget.Toast.LENGTH_SHORT).show()
        }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.ContentCopy, "Copiar", tint = TextDim, modifier = Modifier.size(18.dp))
    }
}

/** Botón que abre la página para conectar el servicio. */
@Composable
private fun LinkButton(ctx: Context, label: String, url: String, color: Color) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable { openUrl(ctx, url) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.OpenInNew, "Abrir", tint = color, modifier = Modifier.size(18.dp))
    }
}

private fun openUrl(ctx: Context, url: String) {
    runCatching {
        androidx.browser.customtabs.CustomTabsIntent.Builder().setShowTitle(true).build()
            .launchUrl(ctx, android.net.Uri.parse(url))
    }.onFailure {
        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
    }
}

@Composable
private fun KeyField(ctx: Context, label: String, initial: String, secret: Boolean = false, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = { value = it; onSave(it) }, label = { Text(label) }, singleLine = true,
        visualTransformation = if (secret && !show) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = {
            Row {
                IconButton(onClick = {
                    val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                    val txt = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                    if (txt.isNotEmpty()) { value = txt; onSave(txt) }
                    else android.widget.Toast.makeText(ctx, "No hay nada copiado", android.widget.Toast.LENGTH_SHORT).show()
                }) { Icon(Icons.Rounded.ContentPaste, "Pegar") }
                if (secret) IconButton(onClick = { show = !show }) {
                    Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Mostrar")
                }
            }
        },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Accent, unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
            focusedContainerColor = Color.White.copy(alpha = 0.04f), unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun UpdateDialog(vm: MusicViewModel, u: UpdateInfo, onLater: () -> Unit) {
    val progress = vm.updateProgress
    AlertDialog(
        onDismissRequest = { if (progress == null) onLater() },
        icon = { Icon(Icons.Rounded.SystemUpdate, null, tint = Accent) },
        title = { Text("Nueva versión disponible") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(u.name, fontWeight = FontWeight.SemiBold)
                if (u.notes.isNotBlank()) Text(u.notes.take(600), color = TextDim, fontSize = 14.sp)
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Accent)
                    Text("Descargando… ${(progress * 100).toInt()}%", color = TextFaint, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = vm::installUpdate, enabled = progress == null) { Text("Actualizar") }
        },
        dismissButton = {
            if (progress == null) TextButton(onClick = onLater) { Text("Después") }
        },
        containerColor = Color(0xF21C1930),
    )
}

// ======================= Piezas comunes =======================

@Composable
private fun TopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás", onBack)
        Spacer(Modifier.width(14.dp))
        Text(title, color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun GlassIconButton(icon: ImageVector, desc: String, onClick: () -> Unit, badge: Int = 0) {
    Box {
        Box(Modifier.size(44.dp).glass(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, desc, tint = TextMain)
        }
        if (badge > 0) {
            Text(
                badge.toString(), color = Color(0xFF14102B), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Accent).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun Artwork(t: Track, modifier: Modifier, shape: Shape) {
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(t.source.color.copy(alpha = 0.6f), Color(0xFF1B1830)))), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.6f))
        if (t.artwork != null) AsyncImage(t.artwork, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun SourceDot(s: Source, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).clip(CircleShape).background(s.color))
}

@Composable
private fun SourceBadge(s: Source, large: Boolean = false) {
    val short = when (s) { Source.LOCAL -> "Offline"; Source.SPOTIFY -> "Spotify"; Source.SOUNDCLOUD -> "SC"; Source.YOUTUBE -> "YT" }
    Text(
        if (large) s.label else short,
        color = s.color, fontSize = if (large) 13.sp else 10.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(CircleShape).background(s.color.copy(alpha = 0.16f))
            .border(1.dp, s.color.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = if (large) 10.dp else 6.dp, vertical = if (large) 4.dp else 1.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> FlowRowSimple(items: List<T>, item: @Composable (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item(it) }
    }
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
