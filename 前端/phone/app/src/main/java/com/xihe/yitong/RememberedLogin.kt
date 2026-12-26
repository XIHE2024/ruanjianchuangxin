package com.xihe.yitong

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

// Called under Store's session lock. Neither the password nor a WebView session token is persisted.
internal object RememberedLogin {
    private const val alias="yitong.local.login.v1"
    private const val provider="AndroidKeyStore"
    private const val algorithm=KeyProperties.KEY_ALGORITHM_HMAC_SHA256
    private fun keys()=KeyStore.getInstance(provider).apply{load(null)}

    private fun proof(key:SecretKey,user:Long,salt:ByteArray):ByteArray{
        val mac=Mac.getInstance(algorithm)
        mac.init(key)
        mac.update(ByteBuffer.allocate(8).putLong(user).array())
        // The per-user salt is replaced on password change.
        return mac.doFinal(salt)
    }

    fun issue(user:Long,salt:ByteArray):ByteArray?=try{
        val generator=KeyGenerator.getInstance(algorithm,provider)
        generator.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN)
            .setKeySize(256).build())
        proof(generator.generateKey(),user,salt)
    }catch(_:Exception){null} // Allow password login even on devices without a usable keystore.

    fun valid(user:Long,salt:ByteArray,stored:ByteArray):Boolean{
        return try{
            val key=keys().getKey(alias,null) as? SecretKey ?: return false
            MessageDigest.isEqual(proof(key,user,salt),stored)
        }catch(_:Exception){false}
    }

    fun clear(){
        try{keys().deleteEntry(alias)}catch(_:Exception){ /* Database row was already removed. */ }
    }
}
