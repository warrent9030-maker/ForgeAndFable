package com.forgeandfable.data.billing

import com.forgeandfable.domain.billing.VerifiedLifetimePurchase
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Client-only signature checks are not a substitute for server verification or fresh Play queries. */
class PlayPurchaseVerifier(
    publicKeyBase64: String,
    private val expectedPackage: String,
    private val expectedProduct: String,
) {
    private val publicKey = runCatching {
        KeyFactory.getInstance("RSA").generatePublic(
            X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyBase64.filterNot(Char::isWhitespace))),
        )
    }.getOrNull()
    val isConfigured: Boolean get() = publicKey != null

    /** Returns no material from rejected payloads. Never log inputs or caught exceptions. */
    fun verify(signedData: String, signature: String): VerifiedLifetimePurchase? = runCatching {
        val key = publicKey ?: return null
        if (signedData.isBlank() || signature.isBlank()) return null
        // Play's legacy signed purchase payload uses SHA1withRSA; this verifies a
        // provider signature, it does not create new SHA-1 signatures or hashes.
        // Client-only verification limits are documented in BILLING_IMPLEMENTATION.md.
        // nosemgrep: kotlin.lang.security.use-of-sha1.use-of-sha1
        val verifier = Signature.getInstance("SHA1withRSA")
        verifier.initVerify(key)
        verifier.update(signedData.toByteArray(Charsets.UTF_8))
        if (!verifier.verify(Base64.getDecoder().decode(signature))) return null
        val payload = Json.parseToJsonElement(signedData).jsonObject
        val products = payload["productIds"]?.jsonArray?.map { it.jsonPrimitive.content }
            ?: listOfNotNull(payload["productId"]?.jsonPrimitive?.contentOrNull)
        val packageName = payload["packageName"]?.jsonPrimitive?.contentOrNull
        val token = payload["token"]?.jsonPrimitive?.contentOrNull
            ?: payload["purchaseToken"]?.jsonPrimitive?.contentOrNull
        // Signed Play JSON uses 0 for PURCHASED (BillingClient maps it to PurchaseState.PURCHASED).
        if (expectedProduct !in products || packageName != expectedPackage ||
            payload["purchaseState"]?.jsonPrimitive?.intOrNull != 0 || token.isNullOrBlank()
        ) return null
        VerifiedLifetimePurchase(
            productId = expectedProduct,
            packageName = expectedPackage,
            purchaseToken = token,
            signedData = signedData,
            signature = signature,
            acknowledged = payload["acknowledged"]?.jsonPrimitive?.booleanOrNull == true,
        )
    }.getOrNull()
}
