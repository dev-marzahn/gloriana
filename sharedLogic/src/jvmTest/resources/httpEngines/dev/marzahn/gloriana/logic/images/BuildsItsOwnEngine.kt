package dev.marzahn.gloriana.logic.images

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.OkHttpClient

val ktorClient = HttpClient(OkHttp)
val okHttpClient = OkHttpClient()
