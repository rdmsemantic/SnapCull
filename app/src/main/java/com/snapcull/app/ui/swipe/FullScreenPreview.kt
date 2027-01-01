package com.snapcull.app.ui.swipe

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.snapcull.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.snapcull.app.data.model.MediaStatus
import com.snapcull.app.ui.util.shareMedia

/**
 * Vista a pantalla completa de una foto (al tocarla en modo tarjeta o rejilla).
 * Soporta zoom (pellizco / doble toque), detalle, borrar y conservar.
 */
@Composable
fun FullScreenPreview(
    entry: SwipeItem,
    onClose: () -> Unit,
    onDecision: (SwipeItem, MediaStatus) -> Unit,
) {
    val display = entry.displayItem
    val dupCount = (entry as? SwipeItem.Duplicates)?.group?.duplicateCount

    var scale by remember(display.id) { mutableFloatStateOf(1f) }
    var offset by remember(display.id) { mutableStateOf(Offset.Zero) }
    var showInfo by remember(display.id) { mutableStateOf(false) }
    val zoomed = scale > 1.01f

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .safeDrawingPadding()
                .pointerInput(display.id, zoomed) {
                    if (zoomed) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 4f)
                            offset += pan
                            if (scale <= 1.01f) offset = Offset.Zero
                        }
                    }
                }
                .pointerInput(display.id) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (zoomed) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        },
                    )
                },
        ) {
            AsyncImage(
                model = display.uri,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )

            if (dupCount != null && dupCount > 0) {
                Text(
                    stringResource(R.string.dup_count, dupCount),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 60.dp, top = 14.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopStart),
            ) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close_preview), tint = Color.White)
            }

            val context = LocalContext.current
            IconButton(
                onClick = { shareMedia(context, display) },
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share), tint = Color.White)
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { showInfo = true }) {
                    Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.detail), tint = Color.White)
                }
                FilledIconButton(
                    onClick = {
                        onDecision(entry, MediaStatus.TRASH_QUEUED)
                        onClose()
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                    ),
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.send_to_trash))
                }
                FilledIconButton(
                    onClick = {
                        onDecision(entry, MediaStatus.KEEP)
                        onClose()
                    },
                ) {
                    Icon(Icons.Filled.Favorite, contentDescription = stringResource(R.string.keep))
                }
            }

            if (showInfo) {
                InfoOverlay(
                    item = display,
                    duplicateCount = dupCount,
                    onClose = { showInfo = false },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}
