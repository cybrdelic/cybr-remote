package com.cybrdelic.antigravity.feature.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.cybrdelic.antigravity.core.design.CybrIcon
import com.cybrdelic.antigravity.core.design.CybrIconButton
import com.cybrdelic.antigravity.core.design.CybrShapes
import com.cybrdelic.antigravity.core.design.LocalCybrPalette
import com.cybrdelic.antigravity.core.model.Formatters
import com.cybrdelic.antigravity.core.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Frameless dark-theater media viewer supporting:
 * - Pinch/pan/double-tap zoom image gallery
 * - Draggable split-screen before/after compare when 2+ images are present
 * - Native Android PdfRenderer page viewer
 * - Streaming Media3 ExoPlayer video/audio stage (speed, loop, mute, +/-10s seek)
 * - MediaStore save & FileProvider share
 */
@Composable
fun MediaLightboxOverlay(
    items: List<MediaItem>,
    initialIndex: Int,
    resolveUrl: (String) -> String,
    authHeaders: Map<String, String>,
    fetchRawBytes: suspend (String) -> ByteArray,
    onDismiss: () -> Unit,
) {
    if (items.isEmpty()) return
    val p = LocalCybrPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var currentIndex by remember(items, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, items.lastIndex))
    }
    var compareMode by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val current = items[currentIndex]
    val imageItems = remember(items) { items.filter { it.isImage && !it.name.endsWith(".pdf", true) } }
    val isPdf = current.mimeType.equals("application/pdf", true) || current.name.endsWith(".pdf", true) || current.path.endsWith(".pdf", true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF6080A0E)),
    ) {
        // Stage
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusTop + 56.dp, bottom = navBottom + 64.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                compareMode && imageItems.size >= 2 -> {
                    val leftUrl = resolveUrl(imageItems[0].urlPath.ifEmpty { imageItems[0].thumbUrlPath })
                    val rightUrl = resolveUrl(imageItems[1].urlPath.ifEmpty { imageItems[1].thumbUrlPath })
                    SplitCompareStage(leftUrl = leftUrl, rightUrl = rightUrl, accent = p.accent)
                }
                isPdf -> {
                    PdfViewerStage(
                        urlPath = current.urlPath,
                        fetchRawBytes = fetchRawBytes,
                        accent = p.accent,
                    )
                }
                current.isVideo || current.isAudio -> {
                    Media3PlayerStage(
                        url = resolveUrl(current.urlPath),
                        isAudioOnly = current.isAudio,
                        title = current.name,
                        authHeaders = authHeaders,
                        accent = p.accent,
                    )
                }
                else -> {
                    ZoomableImageStage(
                        url = resolveUrl(current.urlPath.ifEmpty { current.thumbUrlPath }),
                        contentDescription = current.name,
                    )
                }
            }
        }

        // Frameless Top Overlay Bar (no boxed 1dp buttons!)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = statusTop + 8.dp, start = 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CybrIconButton("close", "Close", onDismiss, tint = Color.White)
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = current.name.ifEmpty { "Media ${currentIndex + 1}/${items.size}" },
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (items.size > 1) {
                    Text(
                        text = "${currentIndex + 1} of ${items.size}",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 11.5.sp,
                    )
                }
            }
            if (imageItems.size >= 2 && !isPdf && current.isImage) {
                CybrIconButton(
                    iconName = "switch_arrows",
                    contentDescription = "Compare images",
                    tint = if (compareMode) p.accent else Color.White.copy(alpha = 0.85f),
                    onClick = { compareMode = !compareMode },
                )
            }
            CybrIconButton(
                iconName = "download",
                contentDescription = "Save to device",
                tint = if (saving) p.accent else Color.White.copy(alpha = 0.85f),
                onClick = {
                    if (saving) return@CybrIconButton
                    saving = true
                    scope.launch {
                        val ok = saveMediaToDevice(ctx, current, fetchRawBytes)
                        saving = false
                        Toast.makeText(ctx, if (ok) "Saved ${current.name}" else "Save failed", Toast.LENGTH_SHORT).show()
                    }
                },
            )
            CybrIconButton(
                iconName = "share",
                contentDescription = "Share",
                tint = Color.White.copy(alpha = 0.85f),
                onClick = {
                    scope.launch { shareMediaFile(ctx, current, fetchRawBytes) }
                },
            )
        }

        // Bottom Gallery Pager Controls (frameless)
        if (items.size > 1 && !compareMode) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBottom + 12.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CybrIconButton(
                    iconName = "chevron_left",
                    contentDescription = "Previous",
                    tint = if (currentIndex > 0) Color.White else Color.White.copy(alpha = 0.3f),
                    onClick = { if (currentIndex > 0) currentIndex-- },
                )
                Text(
                    text = "${currentIndex + 1} / ${items.size}",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                )
                CybrIconButton(
                    iconName = "chevron_right",
                    contentDescription = "Next",
                    tint = if (currentIndex < items.lastIndex) Color.White else Color.White.copy(alpha = 0.3f),
                    onClick = { if (currentIndex < items.lastIndex) currentIndex++ },
                )
            }
        }
    }
}

@Composable
private fun ZoomableImageStage(url: String, contentDescription: String) {
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(url) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(url) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = nextScale
                    offset = if (nextScale > 1.02f) offset + pan else Offset.Zero
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
    }
}

@Composable
private fun SplitCompareStage(leftUrl: String, rightUrl: String, accent: Color) {
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    splitFraction = (splitFraction + dragAmount / w).coerceIn(0.05f, 0.95f)
                }
            },
    ) {
        AsyncImage(
            model = rightUrl,
            contentDescription = "After",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        AsyncImage(
            model = leftUrl,
            contentDescription = "Before",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(right = size.width * splitFraction) {
                        this@drawWithContent.drawContent()
                    }
                },
        )
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .drawWithContent {
                    drawContent()
                    val x = size.width * splitFraction
                    drawLine(
                        color = accent,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 2.dp.toPx(),
                    )
                },
        )
    }
}

@Composable
private fun PdfViewerStage(
    urlPath: String,
    fetchRawBytes: suspend (String) -> ByteArray,
    accent: Color,
) {
    val ctx = LocalContext.current
    var pageCount by remember(urlPath) { mutableIntStateOf(0) }
    var pageIndex by remember(urlPath) { mutableIntStateOf(0) }
    var pageBitmap by remember(urlPath) { mutableStateOf<Bitmap?>(null) }
    var error by remember(urlPath) { mutableStateOf<String?>(null) }
    var tempFile by remember(urlPath) { mutableStateOf<File?>(null) }

    LaunchedEffect(urlPath) {
        runCatching {
            val bytes = fetchRawBytes(urlPath)
            val f = File(ctx.cacheDir, "cybr_pdf_${urlPath.hashCode()}.pdf")
            withContext(Dispatchers.IO) { f.writeBytes(bytes) }
            tempFile = f
        }.onFailure { err ->
            error = err.message ?: "Failed to load PDF"
        }
    }

    LaunchedEffect(tempFile, pageIndex) {
        val f = tempFile ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pageCount = renderer.pageCount
                        if (renderer.pageCount > 0) {
                            val safe = pageIndex.coerceIn(0, renderer.pageCount - 1)
                            renderer.openPage(safe).use { page ->
                                val w = (page.width * 2).coerceIn(720, 2048)
                                val h = (page.height * (w.toFloat() / page.width.coerceAtLeast(1))).toInt().coerceIn(720, 2800)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                pageBitmap = bmp
                            }
                        }
                    }
                }
            }.onFailure { err ->
                error = err.message ?: "Unable to render PDF"
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (error != null) {
            Text(error!!, color = Color(0xFFF87171), fontSize = 13.sp)
        } else if (pageBitmap != null) {
            Image(
                bitmap = pageBitmap!!.asImageBitmap(),
                contentDescription = "PDF page ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            if (pageCount > 1) {
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CybrIconButton("chevron_left", "Prev page", { if (pageIndex > 0) pageIndex-- }, tint = Color.White)
                    Text("Page ${pageIndex + 1} / $pageCount", color = accent, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
                    CybrIconButton("chevron_right", "Next page", { if (pageIndex < pageCount - 1) pageIndex++ }, tint = Color.White)
                }
            }
        } else {
            Text("Rendering PDF\u2026", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Media3PlayerStage(
    url: String,
    isAudioOnly: Boolean,
    title: String,
    authHeaders: Map<String, String>,
    accent: Color,
) {
    val ctx = LocalContext.current
    val player = remember(url) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(authHeaders)
            .setAllowCrossProtocolRedirects(true)
        val source = ProgressiveMediaSource.Factory(httpFactory)
            .createMediaSource(ExoMediaItem.fromUri(url))
        ExoPlayer.Builder(ctx).build().apply {
            setMediaSource(source)
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    var isPlaying by remember(player) { mutableStateOf(true) }
    var positionMs by remember(player) { mutableLongStateOf(0L) }
    var durationMs by remember(player) { mutableLongStateOf(0L) }
    var speed by remember(player) { mutableFloatStateOf(1f) }
    var muted by remember(player) { mutableStateOf(false) }
    var looping by remember(player) { mutableStateOf(false) }

    LaunchedEffect(player) {
        while (isActive) {
            isPlaying = player.isPlaying
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            delay(250L)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (isAudioOnly) {
            // Calm minimalist audio disc (ZERO pulsing neon ring!)
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(CybrShapes.Capsule)
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                CybrIcon("audio", tint = Color.White, size = 40.dp)
            }
            Spacer(Modifier.height(14.dp))
            Text(title.ifEmpty { "Audio" }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        } else {
            AndroidView(
                factory = { c ->
                    PlayerView(c).apply {
                        this.player = player
                        useController = false
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(14.dp))

        // Scrub slider
        val maxDur = durationMs.coerceAtLeast(1L).toFloat()
        Slider(
            value = positionMs.toFloat().coerceIn(0f, maxDur),
            onValueChange = { player.seekTo(it.toLong()) },
            valueRange = 0f..maxDur,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Formatters.formatMediaTimeMs(positionMs.toInt()), color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            Text(Formatters.formatMediaTimeMs(durationMs.toInt()), color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }

        Spacer(Modifier.height(10.dp))

        // Clean frameless transport controls
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CybrIconButton(
                iconName = "repeat",
                contentDescription = "Loop",
                tint = if (looping) accent else Color.White.copy(alpha = 0.65f),
                onClick = {
                    looping = !looping
                    player.repeatMode = if (looping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                },
            )
            CybrIconButton("rewind", "-10s", { player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)) }, tint = Color.White)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CybrShapes.Capsule)
                    .background(accent)
                    .clickable { if (player.isPlaying) player.pause() else player.play() },
                contentAlignment = Alignment.Center,
            ) {
                CybrIcon(if (isPlaying) "pause" else "play", tint = Color.White, size = 20.dp)
            }
            CybrIconButton("fast_forward", "+10s", { player.seekTo(player.currentPosition + 10_000L) }, tint = Color.White)
            Text(
                text = "${if (speed == 1f) "1" else speed}x",
                color = if (speed != 1f) accent else Color.White.copy(alpha = 0.8f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CybrShapes.Capsule)
                    .clickable {
                        val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
                        val next = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                        speed = next
                        player.playbackParameters = PlaybackParameters(next)
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
            CybrIconButton(
                iconName = if (muted) "volume_off" else "volume_on",
                contentDescription = "Mute",
                tint = if (muted) accent else Color.White.copy(alpha = 0.7f),
                onClick = {
                    muted = !muted
                    player.volume = if (muted) 0f else 1f
                },
            )
        }
    }
}

private suspend fun saveMediaToDevice(
    context: Context,
    item: MediaItem,
    fetchRawBytes: suspend (String) -> ByteArray,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val bytes = fetchRawBytes(item.urlPath)
        val fileName = item.name.ifBlank { "cybr_${System.currentTimeMillis()}" }
        val mime = item.mimeType.ifBlank { "application/octet-stream" }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/CybrRemote")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return@runCatching false
        true
    }.getOrDefault(false)
}

private suspend fun shareMediaFile(
    context: Context,
    item: MediaItem,
    fetchRawBytes: suspend (String) -> ByteArray,
) {
    withContext(Dispatchers.IO) {
        runCatching {
            val bytes = fetchRawBytes(item.urlPath)
            val dir = File(context.cacheDir, "shared_media").apply { mkdirs() }
            val file = File(dir, item.name.ifBlank { "cybr_share" })
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(Intent.createChooser(intent, "Share ${item.name}"))
            }
        }
    }
}
