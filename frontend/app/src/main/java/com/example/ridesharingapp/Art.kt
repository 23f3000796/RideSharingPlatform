package com.example.ridesharingapp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val scope: CoroutineScope = MainScope()
private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

/** Decodes large artwork no wider than it is shown, off the main thread. */
fun ImageView.loadArt(res: Int, widthPx: Int = resources.displayMetrics.widthPixels) {
    setTag(R.id.rh_art, res)
    val key = "$res@$widthPx"
    cache.get(key)?.let { return setImageBitmap(it) }
    val resources = context.applicationContext.resources
    val screenDensity = this.resources.displayMetrics.densityDpi
    scope.launch {
        val bitmap = withContext(Dispatchers.Default) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(resources, res, bounds)
            val options = BitmapFactory.Options()
            if (bounds.outWidth > widthPx) {
                options.inScaled = true
                options.inDensity = bounds.outWidth
                options.inTargetDensity = widthPx
            }
            BitmapFactory.decodeResource(resources, res, options)?.apply {
                density = screenDensity
                prepareToDraw()
            }
        } ?: return@launch
        cache.put(key, bitmap)
        // The view may have been given another picture meanwhile
        if (getTag(R.id.rh_art) == res) setImageBitmap(bitmap)
    }
}
