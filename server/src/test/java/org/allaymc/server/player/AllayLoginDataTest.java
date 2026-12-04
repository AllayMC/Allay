package org.allaymc.server.player;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code AllayLoginDataTest} verifies authenticated and offline persistent identity
 * selection through login UUID resolution.
 */
class AllayLoginDataTest {

    /**
     * Supplies an authenticated UUID and a player name to identity resolution. The
     * UUID must be retained, and an authenticated request without that identity must
     * fail rather than derive another UUID.
     */
    @Test
    void testAuthenticatedIdentityIsPreserved() {
        var identity = UUID.nameUUIDFromBytes(
                "pocket-auth-1-xuid:123456789".getBytes(StandardCharsets.UTF_8)
        );

        assertEquals(identity, AllayLoginData.resolveUuid(true, identity, "Player"));
        assertThrows(
                NullPointerException.class,
                () -> AllayLoginData.resolveUuid(true, null, "Player")
        );
    }

    /**
     * Resolves the same offline name with absent and varying supplied identities.
     * The resulting UUID must depend on the prefixed name bytes and remain separate
     * from the authenticated fixture and another name.
     */
    @Test
    void testOfflineIdentityIsStableAndSeparatedFromOnlineIdentity() {
        var first = AllayLoginData.resolveUuid(false, null, "123456789");
        var second = AllayLoginData.resolveUuid(false, UUID.randomUUID(), "123456789");
        var online = UUID.nameUUIDFromBytes(
                "pocket-auth-1-xuid:123456789".getBytes(StandardCharsets.UTF_8)
        );

        assertEquals(first, second);
        assertEquals(
                UUID.nameUUIDFromBytes("xname:123456789".getBytes(StandardCharsets.UTF_8)),
                first
        );
        assertNotEquals(online, first);
        assertNotEquals(first, AllayLoginData.resolveUuid(false, null, "OtherPlayer"));
    }

    /**
     * Supplies blank and absent names for offline identity resolution. Both requests
     * must fail because neither supplies the name needed to select a persistent
     * offline storage key.
     */
    @Test
    void testOfflineIdentityRejectsBlankName() {
        assertThrows(
                IllegalArgumentException.class,
                () -> AllayLoginData.resolveUuid(false, null, " ")
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> AllayLoginData.resolveUuid(false, null, null)
        );
    }

    /**
     * Decodes a client metadata JWT containing a {@code ProfileHash} claim and
     * one omitting it through {@code decodeSkinData}. Present profile hashes
     * must populate {@code Skin.profileHash()}, while omitted hashes must leave
     * it {@code null} without failing skin decoding.
     */
    @Test
    void testDecodeSkinDataExtractsOptionalProfileHash() {
        var withHash = new AllayLoginData();
        var payloadWithHash = new JsonObject();
        payloadWithHash.addProperty("SkinId", "persona-skin");
        payloadWithHash.addProperty("ProfileHash", "abc123def456");
        withHash.decodeSkinData(encodeUnsignedJwt(payloadWithHash), false);
        assertEquals("abc123def456", withHash.getSkin().profileHash());

        var withoutHash = new AllayLoginData();
        var payloadWithoutHash = new JsonObject();
        payloadWithoutHash.addProperty("SkinId", "classic-skin");
        withoutHash.decodeSkinData(encodeUnsignedJwt(payloadWithoutHash), false);
        assertNull(withoutHash.getSkin().profileHash());
    }

    /**
     * Encodes a JSON claim object into a two-segment Base64 JWT fixture for
     * offline {@code decodeSkinData} tests.
     */
    private static String encodeUnsignedJwt(JsonObject payload) {
        String header = Base64.getEncoder().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String body = Base64.getEncoder().encodeToString(payload.toString().getBytes(StandardCharsets.UTF_8));
        return header + "." + body + ".";
    }
}
