package com.joeysretro.joey64.sync

import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.net.UnknownHostException
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager

/** A certificate a server showed: [sha] of the whole of it, who it says it is for, and its last day (ms). */
internal data class ServerCert(val sha: String, val name: String, val until: Long) {
    /** Enough to compare with what the server's own page shows. */
    val short get() = sha.take(8).uppercase().chunked(2).joinToString(" ")

    companion object {
        fun of(c: X509Certificate) = ServerCert(FolderPlace.hex(MessageDigest.getInstance("SHA-256").digest(c.encoded)), nameOf(c), c.notAfter.time)

        private fun nameOf(c: X509Certificate): String {
            val names = try { c.subjectAlternativeNames.orEmpty().filter { it.getOrNull(0) == 2 || it.getOrNull(0) == 7 }.mapNotNull { it.getOrNull(1) as? String } } catch (_: Exception) { emptyList() }
            val own = Regex("(?:^|,)CN=((?:\\\\.|[^,\\\\])+)", RegexOption.IGNORE_CASE).find(c.subjectX500Principal.name)?.groupValues?.get(1)?.replace("\\", "")?.trim()
            // Shown in a question, and the server wrote it.
            return (names.firstOrNull() ?: own ?: "").filter { !it.isISOControl() && it.category != CharCategory.FORMAT }.take(60)
        }
    }
}

/**
 * What the player agreed to for one server in their own network: [plain], what it answered without a sign-in when they agreed
 * to do without https, or [cert], the certificate of its own they trust. Both hold for addresses of a home network only, and
 * the address is looked at again at every connection. Everything else stays https with a certificate this device trusts.
 */
internal class HomeServer(val plain: String? = null, val cert: String? = null, private val home: (InetAddress) -> Boolean = ::inHome) {
    /** The certificate this device can't check that the server showed last. Nothing was sent to it. */
    @Volatile var shown: ServerCert? = null; private set

    /** [client] for [url]. A server outside the home network gets it unchanged. */
    fun client(client: OkHttpClient, url: HttpUrl, names: Dns): OkHttpClient {
        if (WebDavPlace.here(url)) return client.newBuilder().dns(names).build()
        if (!url.isHttps) {
            // Android lets this app speak http to the device itself only, and that stays so for every other part of it. This
            // one client names the server's own address as "localhost"; the server sees the address the player gave.
            val there = object : Dns { override fun lookup(hostname: String): List<InetAddress> =
                (number(url)?.let { listOf(it) } ?: names.lookup(url.host)).filter { home(it) }.ifEmpty { throw UnknownHostException("not in the home network") } }
            val host = url.host.let { if (':' in it) "[$it]" else it } + if (url.port == 80) "" else ":${url.port}"
            return client.newBuilder().dns(there).proxy(java.net.Proxy.NO_PROXY)
                .addInterceptor(Interceptor { c -> c.proceed(c.request().newBuilder().url(c.request().url.newBuilder().host("localhost").build()).header("Host", host).build()) }).build()
        }
        val own = number(url)
        if (own != null && !home(own)) return client.newBuilder().dns(names).build()
        // A name is only known to be at home once it is looked up, which is before its certificate is read.
        val at = ThreadLocal<Boolean>()
        val dns = object : Dns { override fun lookup(hostname: String) = names.lookup(hostname).also { l -> at.set(l.isNotEmpty() && l.all { home(it) }) } }
        val trust = Trust { socket -> socket?.inetAddress?.let { home(it) } ?: (own != null || at.get() == true) }
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        val normal = client.hostnameVerifier
        return client.newBuilder().dns(dns).sslSocketFactory(context.socketFactory, trust).hostnameVerifier(HostnameVerifier { name, session ->
            normal.verify(name, session) || (session.peerCertificates.firstOrNull() as? X509Certificate)?.let { ServerCert.of(it) }.let { c ->
                // Its certificate is fine for another name: for this address that is one of its own.
                if (own == null && at.get() != true) false else if (c != null && c.sha == cert) true else { shown = c; false }
            }
        }).build()
    }

    private inner class Trust(private val isHome: (Socket?) -> Boolean) : X509ExtendedTrustManager() {
        private val system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(null as java.security.KeyStore?) }.trustManagers.first { it is X509ExtendedTrustManager } as X509ExtendedTrustManager

        private fun checked(chain: Array<out X509Certificate>?, socket: Socket?, normal: () -> Unit) {
            try { normal(); return } catch (e: CertificateException) {
                val first = chain?.firstOrNull() ?: throw e
                if (!isHome(socket)) throw e
                val c = ServerCert.of(first)
                if (c.sha == cert) return
                shown = c
                throw e
            }
        }
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = checked(chain, socket) { system.checkServerTrusted(chain, authType, socket) }
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = system.checkServerTrusted(chain, authType, engine)
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = system.checkServerTrusted(chain, authType)
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = system.checkClientTrusted(chain, authType, socket)
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = system.checkClientTrusted(chain, authType, engine)
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = system.checkClientTrusted(chain, authType)
        override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
    }

    companion object {
        /** An address of a home network: 10.x, 172.16 to 172.31, 192.168.x, and IPv6's own (fc00::/7, fe80::/10). */
        fun inHome(a: InetAddress): Boolean = if (a is Inet4Address) a.isSiteLocalAddress else a.address.let { (it[0].toInt() and 0xfe) == 0xfc || (it[0].toInt() and 0xff) == 0xfe && (it[1].toInt() and 0xc0) == 0x80 }

        /** The address when [url] has numbers for a name. Nothing is looked up. */
        fun number(url: HttpUrl): InetAddress? = url.host.takeIf { ':' in it || it.matches(Regex("[0-9.]+")) }?.let { try { InetAddress.getByName(it) } catch (_: UnknownHostException) { null } }

        /** What tells one server from another without signing in: how it answers, what it calls its sign-in, and its program without the version, which changes with an update. */
        fun mark(code: Int, asks: String?, server: String?) = "$code|" + Regex("realm=\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(asks.orEmpty())?.groupValues?.get(1).orEmpty() + "|" + server.orEmpty().substringBefore('/').substringBefore(' ')
    }
}
