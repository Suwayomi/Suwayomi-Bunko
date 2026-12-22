/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.image

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import dev.bunko.uicore.theme.BunkoMotion
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.DefaultAlpha
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope.Companion.DefaultFilterQuality
import androidx.compose.ui.layout.ContentScale
import com.seiko.imageloader.option.AsyncSizeResolver
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.diamondedge.logging.logging
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import com.seiko.imageloader.LocalImageLoader
import com.seiko.imageloader.model.ImageAction
import com.seiko.imageloader.model.ImageEvent
import com.seiko.imageloader.model.ImageRequest
import com.seiko.imageloader.model.ImageResult
import com.seiko.imageloader.rememberImageAction
import com.seiko.imageloader.rememberImageActionPainter
import com.seiko.imageloader.rememberImagePainter

private val log = logging()

private const val INSTANT_RESOLVE_MS = 50L

private object RecentBitmaps {
    private val entries = object : LruCache<Any, Bitmap>(BitmapBudget.recentBytes) {
        override fun sizeOf(
            key: Any,
            value: Bitmap,
        ) = value.allocationByteCount
    }

    fun get(key: Any): Bitmap? = entries.get(key)?.takeUnless { it.isRecycled }

    fun put(
        key: Any,
        action: ImageAction,
    ) {
        val bitmap = when (action) {
            is ImageResult.OfBitmap -> action.bitmap
            is ImageResult.OfImage -> (action.image.drawable as? BitmapDrawable)?.bitmap
            else -> null
        } ?: return
        if (entries.get(key) !== bitmap) entries.put(key, bitmap)
    }
}

private enum class ImageLoaderImageState {
    Loading,
    Success,
    Failure,
}

@Composable
fun ImageLoaderImage(
    data: Any,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    errorModifier: Modifier = modifier,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = DefaultAlpha,
    colorFilter: ColorFilter? = null,
    filterQuality: FilterQuality = DefaultFilterQuality,
    onLoading: (@Composable BoxScope.(Float) -> Unit)? = {
        Spacer(errorModifier then Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest))
    },
    onFailure: (@Composable BoxScope.(Throwable) -> Unit)? = {
        LaunchedEffect(it) {
            log.warn(it) { "Error loading image" }
        }
        Box(
            modifier = errorModifier then Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.BrokenImage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    },
    contentAlignment: Alignment = Alignment.Center,
    animationSpec: FiniteAnimationSpec<Float>? = tween(BunkoMotion.MEDIUM_MS, easing = LinearOutSlowInEasing),
    onBitmap: ((android.graphics.Bitmap) -> Unit)? = null,
    requestScale: Float = 1f,
) {
    key(data) {
        val sizeResolver = remember { AsyncSizeResolver() }
        val imageLoader = LocalImageLoader.current
        val recentKey = remember {
            val key = imageLoader.config.run { componentRegistry.key(data, defaultOptions) } ?: data
            if (requestScale == 1f) key else key to requestScale
        }
        val recent = remember { RecentBitmaps.get(recentKey) }
        val request = remember {
            ImageRequest(data) {
                size(sizeResolver)
                skipEvent = recent != null
            }
        }
        val measured = remember(sizeResolver) {
            Modifier.onSizeChanged { sizeResolver.setSize(it.toRequestSize(requestScale)) }
        }
        if (animationSpec != null) {
            val imageAction by rememberImageAction(
                request,
                imageLoader,
                recent?.let { ImageResult.OfBitmap(it) } ?: ImageEvent.Start,
            )
            LaunchedEffect(imageAction) {
                RecentBitmaps.put(recentKey, imageAction)
            }
            if (onBitmap != null) {
                LaunchedEffect(imageAction) {
                    when (val action = imageAction) {
                        is ImageResult.OfBitmap -> onBitmap(action.bitmap)
                        is ImageResult.OfImage -> onBitmap(action.image.drawable.toBitmap(64, 64))
                        else -> Unit
                    }
                }
            }

            val state = when (imageAction) {
                is ImageAction.Failure -> ImageLoaderImageState.Failure
                is ImageAction.Loading -> ImageLoaderImageState.Loading
                is ImageAction.Success -> ImageLoaderImageState.Success
            }
            val createdAt = remember { SystemClock.uptimeMillis() }
            val resolvedInstantly = remember(state) {
                state != ImageLoaderImageState.Loading &&
                    SystemClock.uptimeMillis() - createdAt < INSTANT_RESOLVE_MS
            }
            Box(modifier.then(measured), contentAlignment) {
                when (state) {
                    ImageLoaderImageState.Loading -> onLoading?.invoke(this, 0F)

                    ImageLoaderImageState.Success -> {
                        val fade = if (resolvedInstantly) null else remember { Animatable(0f) }
                        if (fade != null) {
                            LaunchedEffect(fade) { fade.animateTo(1f, animationSpec) }
                        }
                        Image(
                            painter = rememberImageActionPainter(
                                imageAction,
                                filterQuality = filterQuality,
                            ),
                            contentDescription = contentDescription,
                            modifier = if (fade != null) {
                                Modifier.fillMaxSize().graphicsLayer { this.alpha = fade.value }
                            } else {
                                Modifier.fillMaxSize()
                            },
                            alignment = alignment,
                            contentScale = contentScale,
                            alpha = alpha,
                            colorFilter = colorFilter,
                        )
                    }

                    ImageLoaderImageState.Failure -> {
                        val failure = imageAction as? ImageAction.Failure
                        if (failure != null) onFailure?.invoke(this, failure.error)
                    }
                }
            }
        } else {
            Box(modifier.then(measured), contentAlignment) {
                Image(
                    painter = rememberImagePainter(request, filterQuality = filterQuality),
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    alignment = alignment,
                    contentScale = contentScale,
                    alpha = alpha,
                    colorFilter = colorFilter,
                )
            }
        }
    }
}

private fun IntSize.toRequestSize(scale: Float): Size =
    if (width > 0 && height > 0) Size((width * scale).coerceAtLeast(1f), (height * scale).coerceAtLeast(1f)) else Size.Unspecified
