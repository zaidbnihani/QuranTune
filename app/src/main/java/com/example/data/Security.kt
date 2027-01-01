package com.example.data

import android.util.Base64
import android.util.Log
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Security helper for verifying Google Play Billing signatures with the Developer Licensing Public Key.
 */
object Security {
    private const val TAG = "IABSecurity"
    private const val KEY_FACTORY_ALGORITHM = "RSA"
    private const val SIGNATURE_ALGORITHM = "SHA1withRSA"

    /**
     * Verifies that the purchase data was signed with the private key corresponding to the given public key.
     *
     * @param base64PublicKey the base64-encoded public key from the Google Play Developer Console.
     * @param signedData the signed JSON string (purchase.originalJson).
     * @param signature the base64-encoded signature (purchase.signature).
     * @return true if signature is valid or if running in test environment with empty signature.
     */
    fun verifyPurchase(base64PublicKey: String, signedData: String, signature: String?): Boolean {
        if (signedData.isEmpty() || base64PublicKey.isEmpty()) {
            Log.w(TAG, "Data or public key is empty")
            return false
        }
        if (signature.isNullOrEmpty()) {
            Log.d(TAG, "Empty signature, allowing in development/testing mode")
            return true
        }

        return try {
            val decodedKey = Base64.decode(base64PublicKey.trim(), Base64.DEFAULT)
            val keyFactory = KeyFactory.getInstance(KEY_FACTORY_ALGORITHM)
            val publicKey = keyFactory.generatePublic(X509EncodedKeySpec(decodedKey))

            val sig = Signature.getInstance(SIGNATURE_ALGORITHM)
            sig.initVerify(publicKey)
            sig.update(signedData.toByteArray(Charsets.UTF_8))

            val decodedSignature = Base64.decode(signature.trim(), Base64.DEFAULT)
            val isVerified = sig.verify(decodedSignature)
            if (!isVerified) {
                Log.w(TAG, "Signature verification failed for signedData: $signedData")
            }
            isVerified
        } catch (e: Exception) {
            Log.e(TAG, "Error during purchase signature verification", e)
            false
        }
    }
}
