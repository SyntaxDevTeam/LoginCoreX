package pl.syntaxdevteam.logincorex.paper.premium

import io.netty.channel.embedded.EmbeddedChannel
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StandalonePremiumSessionProofTest {
    @Test
    fun `proof is available only on the verified channel and matches both identity fields`() {
        StandalonePremiumSessionProof.verifyNativeCompatibility()
        val verifiedChannel = EmbeddedChannel()
        val otherChannel = EmbeddedChannel()
        try {
            val uuid = UUID.randomUUID()
            val proof = StandalonePremiumSessionProof(uuid, "PremiumUser")
            assertNull(StandalonePremiumSessionProof.read(verifiedChannel))
            StandalonePremiumSessionProof.record(verifiedChannel, proof)

            assertEquals(proof, StandalonePremiumSessionProof.read(verifiedChannel))
            assertNull(StandalonePremiumSessionProof.read(otherChannel))
            assertTrue(proof.matches(uuid, "premiumuser"))
            assertFalse(proof.matches(uuid, "OtherUser"))
            assertFalse(proof.matches(UUID.randomUUID(), "PremiumUser"))
        } finally {
            verifiedChannel.finishAndReleaseAll()
            otherChannel.finishAndReleaseAll()
        }
    }
}
