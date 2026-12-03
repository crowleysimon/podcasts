package com.crowleysimon.podcasts.testing

import android.content.Context
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult

@OptIn(DelicateCoilApi::class)
fun installFakeImageLoader(context: Context) {
    val loader = ImageLoader.Builder(context)
        .components {
            add(
                Interceptor { chain ->
                    SuccessResult(
                        image = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).asImage(),
                        request = chain.request,
                        dataSource = DataSource.MEMORY,
                    )
                },
            )
        }
        .build()
    SingletonImageLoader.setUnsafe(loader)
}
