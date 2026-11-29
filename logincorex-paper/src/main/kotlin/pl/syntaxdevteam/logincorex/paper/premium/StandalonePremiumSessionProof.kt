package pl.syntaxdevteam.logincorex.paper.premium

import io.netty.channel.Channel
import io.netty.util.AttributeKey
import io.papermc.paper.connection.PaperCommonConnection
import io.papermc.paper.connection.PlayerCommonConnection
import net.minecraft.server.network.ServerCommonPacketListenerImpl
import java.util.UUID

/** Evidence from hasJoinedServer tied to the LOGIN socket through CONFIGURATION and PLAY. */
internal data class StandalonePremiumSessionProof(val uuid: UUID, val username: String) {
    fun matches(uuid: UUID, username: String): Boolean =
        this.uuid == uuid && this.username.equals(username, ignoreCase = true)

    companion object {
        private val key = AttributeKey.valueOf<StandalonePremiumSessionProof>("logincorex-verified-premium-session")
        private val listenerField by lazy {
            PaperCommonConnection::class.java.getDeclaredField("packetListener").apply {
                check(type == ServerCommonPacketListenerImpl::class.java)
                check(trySetAccessible())
            }
        }

        fun verifyNativeCompatibility() { listenerField }

        fun record(channel: Channel, proof: StandalonePremiumSessionProof) {
            channel.attr(key).set(proof)
        }

        fun read(channel: Channel): StandalonePremiumSessionProof? = channel.attr(key).get()

        fun read(connection: PlayerCommonConnection): StandalonePremiumSessionProof? {
            if (connection !is PaperCommonConnection<*>) return null
            val listener = listenerField.get(connection) as ServerCommonPacketListenerImpl
            return read(listener.connection.channel)
        }
    }
}
