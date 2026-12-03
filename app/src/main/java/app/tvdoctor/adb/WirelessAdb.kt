package app.tvdoctor.adb

import android.util.AtomicFile
import dadb.AdbStream
import dadb.Dadb
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import okio.buffer
import okio.sink
import okio.source
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.Date
import java.util.concurrent.TimeUnit

/** Adapts the wireless ADB transport to the existing shell, file sync and APK installation code. */
internal class WirelessAdb(private val manager: WirelessAdbManager) : Dadb {
    override fun supportsFeature(feature: String): Boolean = feature == "shell_v2" || feature == "cmd"

    override fun open(destination: String): AdbStream {
        val stream = manager.openStream(destination)
        return object : AdbStream {
            override val source = stream.openInputStream().source().buffer()
            override val sink = stream.openOutputStream().sink().buffer()
            override fun close() = stream.close()
        }
    }

    override fun close() = manager.disconnect()
}

internal class WirelessAdbManager(identity: KeyStore.PrivateKeyEntry) : AbsAdbConnectionManager() {
    private val key = identity.privateKey
    private val identityCertificate = identity.certificate

    init {
        // Wireless debugging with a pairing code is available on Android 11 and later.
        setApi(30)
        setTimeout(8, TimeUnit.SECONDS)
        setThrowOnUnauthorised(true)
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = identityCertificate
    override fun getDeviceName(): String = "TVDoctor@phone"
}

internal fun loadWirelessIdentity(keyDir: File): KeyStore.PrivateKeyEntry {
    val file = AtomicFile(File(keyDir, "wireless-adb.p12"))
    val store = KeyStore.getInstance("PKCS12")
    val password = charArrayOf()
    val alias = "tvdoctor"
    try {
        file.openRead().use { store.load(it, password) }
    } catch (e: java.io.FileNotFoundException) {
        if (file.baseFile.exists()) throw e
        store.load(null, password)
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val name = X500Name("CN=TV Doctor")
        val now = System.currentTimeMillis()
        val certificate = JcaX509CertificateConverter().getCertificate(
            JcaX509v3CertificateBuilder(
                name, BigInteger.valueOf(now), Date(now - 86_400_000L),
                Date(now + 20L * 365 * 86_400_000L), name, pair.public,
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private)),
        )
        store.setKeyEntry(alias, pair.private, password, arrayOf(certificate))
        val out = file.startWrite()
        try {
            store.store(out, password)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
    return store.getEntry(alias, KeyStore.PasswordProtection(password)) as? KeyStore.PrivateKeyEntry
        ?: throw IOException("Не удалось прочитать ключ беспроводной отладки")
}
