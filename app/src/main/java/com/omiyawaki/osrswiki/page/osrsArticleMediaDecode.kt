package com.omiyawaki.osrswiki.page

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.load.resource.bitmap.Downsampler
import com.bumptech.glide.load.resource.gif.GifDrawable
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.signature.ObjectKey

object osrsArticleMediaDecode {
    val NATIVE_DECODE = ObjectKey("osrs-media-native-v2")

    fun requestOptions(): RequestOptions {
        return RequestOptions()
            .dontTransform()
            .override(Target.SIZE_ORIGINAL, Target.SIZE_ORIGINAL)
            .downsample(DownsampleStrategy.NONE)
            .diskCacheStrategy(DiskCacheStrategy.DATA)
            .signature(NATIVE_DECODE)
            .set(Downsampler.ALLOW_HARDWARE_CONFIG, false)
    }

    fun adopt(resource: Drawable, resources: Resources): Drawable {
        val adopted = when (resource) {
            is BitmapDrawable -> {
                val source = resource.bitmap
                val copy = source.copy(source.config ?: Bitmap.Config.ARGB_8888, false)
                BitmapDrawable(resources, copy)
            }
            is GifDrawable -> resource
            else -> resource.constantState?.newDrawable()?.mutate() ?: resource
        }
        return adopted
    }
}
