package com.forgeandfable.data.billing

import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayPurchaseVerifierTest {
    private val verifier = PlayPurchaseVerifier(encodedPublicKey, PACKAGE, PRODUCT)

    @Test fun `correct signed purchased lifetime grants without an order identifier`() {
        val payload = payload()
        val verified = verifier.verify(payload, sign(payload))
        assertNotNull(verified)
        assertEquals(PRODUCT, verified!!.productId)
        assertEquals(PACKAGE, verified.packageName)
        assertEquals("synthetic-purchase-token", verified.purchaseToken)
        assertEquals(payload, verified.signedData)
        assertFalse(verified.acknowledged)
    }

    @Test fun `confirmed acknowledgement is preserved`() {
        val payload = payload("acknowledged" to JsonPrimitive(true))
        assertTrue(verifier.verify(payload, sign(payload))!!.acknowledged)
    }

    @Test fun `wrong product does not grant`() {
        val payload = payload("productId" to JsonPrimitive("unrelated-product"))
        assertNull(verifier.verify(payload, sign(payload)))
    }

    @Test fun `wrong or missing package does not grant`() {
        for (packageValue in listOf(JsonPrimitive("com.forgeandfable.debug"), null)) {
            val payload = payload("packageName" to packageValue)
            assertNull(verifier.verify(payload, sign(payload)))
        }
    }

    @Test fun `pending cancelled unknown and missing signed states never grant`() {
        for (state in listOf(JsonPrimitive(1), JsonPrimitive(2), JsonPrimitive(5), JsonPrimitive(-1), null)) {
            val payload = payload("purchaseState" to state)
            assertNull(verifier.verify(payload, sign(payload)))
        }
    }

    @Test fun `empty blank and absent tokens do not grant`() {
        for (token in listOf(JsonPrimitive(""), JsonPrimitive("  "), null)) {
            val payload = payload("token" to token)
            assertNull(verifier.verify(payload, sign(payload)))
        }
    }

    @Test fun `purchaseToken alternative property is accepted only with a valid signature`() {
        val payload = payload("token" to null, "purchaseToken" to JsonPrimitive("alternate-synthetic-token"))
        assertEquals("alternate-synthetic-token", verifier.verify(payload, sign(payload))!!.purchaseToken)
    }

    @Test fun `productIds array follows the same expected lifetime validation`() {
        val payload = payload("productId" to null, "productIds" to buildJsonArray { add(JsonPrimitive(PRODUCT)) })
        assertNotNull(verifier.verify(payload, sign(payload)))
        val wrong = payload("productId" to null, "productIds" to buildJsonArray { add(JsonPrimitive("other")) })
        assertNull(verifier.verify(wrong, sign(wrong)))
    }

    @Test fun `signed payload bytes are exact including whitespace`() {
        val payload = payload()
        val signature = sign(payload)
        assertNotNull(verifier.verify(payload, signature))
        assertNull(verifier.verify("$payload ", signature))
        assertNull(verifier.verify(payload.replace("synthetic", "tampered"), signature))
    }

    @Test fun `wrong signing key and corrupt base64 are rejected`() {
        val payload = payload()
        val otherKey = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val wrongSignature = Signature.getInstance("SHA1withRSA").run {
            initSign(otherKey.private)
            update(payload.toByteArray(Charsets.UTF_8))
            Base64.getEncoder().encodeToString(sign())
        }
        assertNull(verifier.verify(payload, wrongSignature))
        assertNull(verifier.verify(payload, "%%%invalid%%%"))
        assertNull(verifier.verify(payload, ""))
    }

    @Test fun `blank or invalid configured key fails closed`() {
        val payload = payload()
        for (key in listOf("", "not a public key")) {
            val missingKeyVerifier = PlayPurchaseVerifier(key, PACKAGE, PRODUCT)
            assertFalse(missingKeyVerifier.isConfigured)
            assertNull(missingKeyVerifier.verify(payload, sign(payload)))
        }
    }

    @Test fun `valid signature on malformed JSON is not an entitlement`() {
        for (payload in listOf("not-json", "[]", "{}", "null")) {
            assertNull(verifier.verify(payload, sign(payload)))
        }
    }

    @Test fun `line wrapped public key is accepted without changing signed payload`() {
        val wrapped = encodedPublicKey.chunked(64).joinToString("\n")
        val payload = payload()
        val wrappedVerifier = PlayPurchaseVerifier(wrapped, PACKAGE, PRODUCT)
        assertTrue(wrappedVerifier.isConfigured)
        assertNotNull(wrappedVerifier.verify(payload, sign(payload)))
    }

    private fun payload(vararg overrides: Pair<String, kotlinx.serialization.json.JsonElement?>): String {
        val fields = linkedMapOf(
            "packageName" to JsonPrimitive(PACKAGE),
            "productId" to JsonPrimitive(PRODUCT),
            "purchaseState" to JsonPrimitive(0),
            "token" to JsonPrimitive("synthetic-purchase-token"),
            "acknowledged" to JsonPrimitive(false),
        ).mapValues { it.value as kotlinx.serialization.json.JsonElement }.toMutableMap()
        overrides.forEach { (key, value) -> if (value == null) fields.remove(key) else fields[key] = value }
        return JsonObject(fields).toString()
    }

    private fun sign(payload: String): String = Signature.getInstance("SHA1withRSA").run {
        initSign(keyPair.private)
        update(payload.toByteArray(Charsets.UTF_8))
        Base64.getEncoder().encodeToString(sign())
    }

    companion object {
        private const val PACKAGE = "com.forgeandfable"
        private const val PRODUCT = "lifetime_unlock"
        // Synthetic ephemeral keys generated only in host tests; no production licensing material.
        private val keyPair by lazy { KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair() }
        private val encodedPublicKey get() = Base64.getEncoder().encodeToString(keyPair.public.encoded)
    }
}
