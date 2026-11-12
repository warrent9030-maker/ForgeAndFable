package com.forgeandfable.data.opds

import okhttp3.HttpUrl
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Plain http:// for OPDS servers on the home network, and nowhere else.
 *
 * Android refuses cleartext for the whole app (network_security_config.xml),
 * except for names under [TUNNEL_DOMAIN]. Only the catalogue client uses
 * those names: an http:// request to a home server goes out under a name
 * made from its host, and the client resolves that name itself, to the
 * server's addresses, and only when every one of them is private. A name
 * that resolves to a public address is refused, so a home-looking name can't
 * carry a password to the internet in the clear.
 */
object OpdsHomeNetwork {
    const val TUNNEL_DOMAIN = "opds-lan.invalid"
    private const val LABEL_PREFIX = "h"
    private const val MAX_LABEL = 60
    private const val MAX_DNS_NAME = 253

    /** Loopback, link-local and private ranges, IPv4 and IPv6 (fc00::/7 included). */
    fun isPrivate(address: InetAddress): Boolean = when {
        address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress -> true
        address is Inet6Address -> (address.address[0].toInt() and 0xFE) == 0xFC
        else -> false
    }

    /**
     * Whether [host] could be a home server, judged from the name alone: a
     * private IP literal, a `.local` name or a single-label name. The
     * addresses it resolves to are checked when it's used.
     */
    fun looksHome(host: String): Boolean {
        val name = host.lowercase().trimEnd('.')
        literal(name)?.let { return isPrivate(it) }
        return name.endsWith(".local") || (name.isNotEmpty() && '.' !in name)
    }

    /** The addresses for an http:// connection to [host]; throws unless the host is a home server. */
    fun resolveHome(host: String, lookup: (String) -> List<InetAddress>): List<InetAddress> {
        if (!looksHome(host)) throw NotHomeNetworkException()
        val addresses = literal(host.lowercase())?.let(::listOf) ?: lookup(host)
        if (addresses.isEmpty() || !addresses.all(::isPrivate)) throw NotHomeNetworkException()
        return addresses
    }

    /** The cleartext-permitted stand-in for an http:// URL to a home server. */
    fun tunnel(url: HttpUrl): HttpUrl {
        val hex = url.host.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }
        val labels = hex.chunked(MAX_LABEL).joinToString(".")
        val host = "$LABEL_PREFIX$labels.$TUNNEL_DOMAIN"
        // A DNS name is at most 253 octets. A host that cannot fit under the
        // stand-in domain cannot be carried cleartext either, so it fails closed.
        if (host.length > MAX_DNS_NAME) {
            throw NotHomeNetworkException("Home-network host name is too long")
        }
        return url.newBuilder().host(host).build()
    }

    /** The real host behind a [tunnel] name, or null for any other name. */
    fun tunnelledHost(host: String): String? {
        val inner = host.lowercase().removeSuffix(".$TUNNEL_DOMAIN").takeIf { it != host.lowercase() } ?: return null
        val hex = inner.removePrefix(LABEL_PREFIX).replace(".", "")
        if (hex.isEmpty() || hex.length % 2 != 0 || hex.any { it !in "0123456789abcdef" }) return null
        return String(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), Charsets.UTF_8)
    }

    /** [url] as the server sees it: a [tunnel] URL mapped back to its real host. */
    fun untunnel(url: HttpUrl): HttpUrl = tunnelledHost(url.host)?.let { url.newBuilder().host(it).build() } ?: url

    /** An IP literal, parsed without any lookup; null for names. */
    private fun literal(host: String): InetAddress? {
        val bare = host.removePrefix("[").removeSuffix("]")
        val ipv4 = IPV4.matches(bare)
        if (!ipv4 && ':' !in bare) return null
        return runCatching { InetAddress.getByName(bare) }.getOrNull()?.takeIf { it is Inet4Address || it is Inet6Address }
    }

    private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
}

/** An http:// address that isn't on the home network: refused before anything is sent. */
class NotHomeNetworkException(
    message: String = "Plain http is only for servers on the home network",
) : UnknownHostException(message)

/** A redirect the catalogue client won't follow, such as from a home server to a public http:// host. */
class RefusedRedirectException : IOException("Redirect refused")
