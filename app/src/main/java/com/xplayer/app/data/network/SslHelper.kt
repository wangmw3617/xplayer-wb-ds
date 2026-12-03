package com.xplayer.app.data.network

import android.annotation.SuppressLint
import okhttp3.OkHttpClient
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * 共享 HTTP 客户端工厂：复用连接池，并支持按站点配置「忽略局域网自签名证书」。
 */
internal object HttpClients {

    @SuppressLint("CustomX509TrustManager")
    private val trustAllManager = object : X509TrustManager {
        @SuppressLint("TrustAllX509TrustManager")
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

        @SuppressLint("TrustAllX509TrustManager")
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private val insecureSslContext: SSLContext by lazy {
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustAllManager), SecureRandom())
        }
    }

    private val acceptAllHostname = HostnameVerifier { _, _ -> true }

    val standardClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    val insecureClient: OkHttpClient by lazy {
        standardClient.newBuilder()
            .sslSocketFactory(insecureSslContext.socketFactory, trustAllManager)
            .hostnameVerifier(acceptAllHostname)
            .build()
    }

    fun get(ignoreSsl: Boolean): OkHttpClient = if (ignoreSsl) insecureClient else standardClient
}
