/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.image

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.seiko.imageloader.component.decoder.DecodeResult
import com.seiko.imageloader.component.decoder.Decoder
import com.seiko.imageloader.component.decoder.ImageDecoderDecoder
import com.seiko.imageloader.component.fetcher.ByteBufferFetcher
import com.seiko.imageloader.model.ImageResult
import com.seiko.imageloader.model.extraData
import com.seiko.imageloader.model.toImageSource
import com.seiko.imageloader.option.Options
import java.io.File
import java.nio.ByteBuffer

@RequiresApi(Build.VERSION_CODES.P)
class InMemoryDecoderFactory(
    context: Context,
) : Decoder.Factory {
    private val decoders = ImageDecoderDecoder.Factory(context)

    override fun create(source: ImageResult.OfSource, options: Options): Decoder =
        object : Decoder {
            override suspend fun decode(): DecodeResult? {
                val bytes = source.imageSource.use { it.bufferedSource.readByteArray() }
                val inMemory = extraData { put(METADATA, ByteBufferFetcher.Metadata(ByteBuffer.wrap(bytes))) }
                return decoders.create(ImageResult.OfSource(bytes.toImageSource(), source.imageSourceFrom, inMemory), options)?.decode()
            }
        }
}

private const val METADATA = "KEY_META_DATA"

private val LEAKED_IMAGE_COPY = Regex("""temp_-?\d+\.tmp""")

fun deleteLeakedImageCopies(cacheDir: File): Int =
    cacheDir.listFiles { file -> file.isFile && LEAKED_IMAGE_COPY.matches(file.name) }.orEmpty().count { it.delete() }
