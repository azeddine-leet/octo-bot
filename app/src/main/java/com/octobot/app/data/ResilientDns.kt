package com.octobot.app.data

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * System DNS first; on failure (e.g. carrier resolvers blocking or hijacking a
 * domain — the classic "works on Wi-Fi, not on mobile data") falls back to
 * DNS-over-HTTPS via Cloudflare, then Google. DoH traffic is encrypted, so
 * carrier-level DNS tampering cannot interfere with it.
 */
internal class ResilientDns : Dns {
    private val bootstrap = OkHttpClient.Builder().build()
    private val cloudflare: Dns = DnsOverHttps.Builder().client(bootstrap)
        .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
        .build()
    private val google: Dns = DnsOverHttps.Builder().client(bootstrap)
        .url("https://dns.google/dns-query".toHttpUrl())
        .build()

    override fun lookup(hostname: String): List<InetAddress> =
        try {
            Dns.SYSTEM.lookup(hostname)
        } catch (e: UnknownHostException) {
            try {
                cloudflare.lookup(hostname)
            } catch (e2: Exception) {
                google.lookup(hostname)
            }
        }
}
