package com.example.coinkeeper.data.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.*
import java.net.*
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Foreground-only single-use session. Random 256-bit key, AES-GCM, direction + challenge AAD. */
class LanSync(private val store: SyncStore) {
    companion object {
        const val PORT=42831
        private const val MAX=16*1024*1024
        private val rng=SecureRandom()
        fun newKey():String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(rng::nextBytes))
        private fun key(text:String):ByteArray = Base64.getUrlDecoder().decode(text.trim()).also { require(it.size==32) { "Неверный код сеанса" } }
        private fun isLocal(a: InetAddress) = a is Inet4Address && (a.isSiteLocalAddress || a.isLinkLocalAddress)
        fun addresses():List<String> = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().flatMap { it.inetAddresses.toList() }.filter(::isLocal).mapNotNull { it.hostAddress }.distinct() }.getOrDefault(emptyList())
    }
    @Volatile private var listener:ServerSocket?=null
    @Volatile private var connection:Socket?=null
    @Volatile private var stopped=false
    fun close() { stopped=true; runCatching { listener?.close() }; runCatching { connection?.close() } }
    private fun checkOpen() { check(!stopped) { "Сеанс закрыт" } }
    private fun crypt(mode:Int,secret:ByteArray,nonce:ByteArray,challenge:ByteArray,direction:Int,input:ByteArray):ByteArray {
        val c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(mode,SecretKeySpec(secret,"AES"),GCMParameterSpec(128,nonce)); c.updateAAD("CoinKeeper-LAN-v1".toByteArray(Charsets.UTF_8)); c.updateAAD(challenge); c.updateAAD(byteArrayOf(direction.toByte())); return c.doFinal(input)
    }
    private fun send(out:DataOutputStream,secret:ByteArray,challenge:ByteArray,direction:Int,data:JSONObject) {
        val plain=data.toString().toByteArray(Charsets.UTF_8); require(plain.size<=MAX-28) { "Бюджет слишком большой для обмена" }
        val nonce=ByteArray(12).also(rng::nextBytes); val encrypted=crypt(Cipher.ENCRYPT_MODE,secret,nonce,challenge,direction,plain)
        out.writeInt(nonce.size+encrypted.size); out.write(nonce); out.write(encrypted); out.flush()
    }
    private fun receive(input:DataInputStream,secret:ByteArray,challenge:ByteArray,direction:Int):JSONObject {
        val size=input.readInt(); require(size in 28..MAX) { "Неверный размер пакета" }; val nonce=ByteArray(12); input.readFully(nonce); val body=ByteArray(size-12); input.readFully(body)
        return JSONObject(String(crypt(Cipher.DECRYPT_MODE,secret,nonce,challenge,direction,body),Charsets.UTF_8))
    }
    suspend fun host(code:String):String=withContext(Dispatchers.IO) {
        val secret=key(code)
        try {
            checkOpen(); ServerSocket().use { server ->
                listener=server; checkOpen(); server.reuseAddress=true; server.bind(InetSocketAddress(PORT)); server.soTimeout=120000
                server.accept().use { socket ->
                    connection=socket; checkOpen(); require(isLocal(socket.inetAddress)) { "Разрешена только локальная сеть IPv4" }; socket.soTimeout=45000
                    val input=DataInputStream(BufferedInputStream(socket.getInputStream())); val out=DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                    val challenge=ByteArray(32).also(rng::nextBytes); out.write(challenge); out.flush()
                    val request=receive(input,secret,challenge,1)
                    val response=try {
                        val remote=SnapshotCodec.decode(request.getJSONObject("snapshot")); val local=store.snapshot(); val merged=if(local.ledger.id!=remote.ledger.id) {
                            require(request.optBoolean("adoptEmpty",false)&&remote.emptyBudget()) { "Второй телефон содержит другой бюджет. Данные не изменены." }; local
                        } else store.merge(remote)
                        JSONObject().put("ok",true).put("snapshot",SnapshotCodec.encode(merged))
                    } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(e:Exception) { JSONObject().put("ok",false).put("error",e.localizedMessage?:"Ошибка объединения") }
                    send(out,secret,challenge,2,response)
                    require(response.getBoolean("ok")) { response.optString("error") }
                    val ack=receive(input,secret,challenge,3); require(ack.optBoolean("ok")) { "Второй телефон не подтвердил запись. Повтори обмен." }
                    "Обмен завершён. Оба телефона подтвердили запись."
                }
            }
        } finally { close(); secret.fill(0) }
    }
    suspend fun join(ip:String,code:String,adoptEmpty:Boolean):String=withContext(Dispatchers.IO) {
        val secret=key(code)
        try {
            val addressText=ip.trim(); require(addressText.matches(Regex("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))) { "Введи локальный IPv4-адрес" }; val address=InetAddress.getByName(addressText); require(isLocal(address)) { "Разрешены только локальные адреса Wi-Fi" }
            val local=store.snapshot()
            checkOpen(); Socket().use { socket ->
                connection=socket; checkOpen(); socket.connect(InetSocketAddress(address,PORT),10000); socket.soTimeout=45000
                val input=DataInputStream(BufferedInputStream(socket.getInputStream())); val out=DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                val challenge=ByteArray(32); input.readFully(challenge)
                send(out,secret,challenge,1,JSONObject().put("adoptEmpty",adoptEmpty).put("snapshot",SnapshotCodec.encode(local)))
                val result=receive(input,secret,challenge,2); require(result.getBoolean("ok")) { result.optString("error","Обмен отклонён") }
                store.merge(SnapshotCodec.decode(result.getJSONObject("snapshot")),adoptEmpty)
                send(out,secret,challenge,3,JSONObject().put("ok",true)); "Данные объединены."
            }
        } finally { close(); secret.fill(0) }
    }
}
