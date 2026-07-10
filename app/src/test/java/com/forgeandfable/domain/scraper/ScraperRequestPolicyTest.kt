package com.forgeandfable.domain.scraper

import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class ScraperRequestPolicyTest {
    @Test
    fun publicOnlyDnsRejectsHostnameThatResolvesToLoopback() {
        val delegate = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                listOf(InetAddress.getByName("127.0.0.1"))
        }
        val dns = PublicOnlyDns(delegate)

        val error = runCatching { dns.lookup("public-looking.example") }.exceptionOrNull()

        assertTrue(error is UnknownHostException)
    }

    @Test
    fun publicOnlyDnsAllowsPublicAddresses() {
        val expected = InetAddress.getByName("8.8.8.8")
        val delegate = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = listOf(expected)
        }
        val dns = PublicOnlyDns(delegate)

        assertEquals(listOf(expected), dns.lookup("dns.google"))
    }

    @Test
    fun validationRejectsLocalhostAndPrivateLiterals() {
        assertTrue(ScraperRequestPolicy.isPrivateHost("localhost"))
        assertTrue(ScraperRequestPolicy.isPrivateHost("127.0.0.1"))
        assertTrue(ScraperRequestPolicy.isPrivateHost("192.168.1.20"))
        assertTrue(ScraperRequestPolicy.isPrivateHost("100.64.0.1"))
        assertTrue(ScraperRequestPolicy.isPrivateHost("203.0.113.10"))
    }
}
