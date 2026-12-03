package com.crowleysimon.podcasts.network

import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

class SecureRedirectInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        rejectInsecureRedirect(request, response)
        return response
    }
}

internal fun rejectInsecureRedirect(request: Request, response: Response) {
    if (!request.isHttps) return
    var current: Response? = response
    while (current != null) {
        if (!current.request.isHttps) {
            response.close()
            throw IOException("Refusing insecure redirect to ${current.request.url}")
        }
        current = current.priorResponse
    }
}
