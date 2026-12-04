package org.allaymc.data.dumper;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.cloudburstmc.protocol.bedrock.codec.v2193.Bedrock_v2193;
import org.cloudburstmc.protocol.bedrock.codec.v924.Bedrock_v924;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;
import org.cloudburstmc.protocol.bedrock.data.auth.CertificateChainPayload;
import org.cloudburstmc.protocol.bedrock.data.auth.TokenPayload;
import org.junit.jupiter.api.Test;

import javax.crypto.KeyAgreement;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code OfflineAuthHelperTest} verifies offline login JWT generation, ES384
 * signature validity, and Bedrock ECDH encryption key derivation.
 */
class OfflineAuthHelperTest {
    /**
     * Verifies that {@code createLoginPacket} builds a self-signed OIDC
     * multiplayer token and client metadata JWT with valid ES384 signatures on
     * v944+ codecs. Also checks that the decoded claims carry the expected
     * player name, public key, version, server address, and opaque 64x32 RGBA
     * skin bytes.
     */
    @Test
    void createLoginPacketProducesVerifiableOidcOfflineJwtsForModernCodecs() throws Exception {
        KeyPair keyPair = OfflineAuthHelper.generateKeyPair();
        var packet = OfflineAuthHelper.createLoginPacket(keyPair, Bedrock_v2193.CODEC, "DumperBot", "127.0.0.1:19132");

        assertEquals(Bedrock_v2193.CODEC.getProtocolVersion(), packet.getProtocolVersion());
        assertInstanceOf(TokenPayload.class, packet.getAuthPayload());
        var tokenPayload = (TokenPayload) packet.getAuthPayload();
        assertEquals(AuthType.SELF_SIGNED, tokenPayload.getAuthType());

        String oidcJwt = tokenPayload.getToken();
        verifyEs384Signature(oidcJwt, keyPair);
        var tokenClaims = parsePayload(oidcJwt);
        assertEquals("DumperBot", tokenClaims.get("xname").getAsString());
        assertEquals("api://auth-minecraft-services/multiplayer", tokenClaims.get("aud").getAsString());
        assertEquals(
                Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded()),
                tokenClaims.get("cpk").getAsString()
        );
        assertFalse(tokenClaims.get("mid").getAsString().isBlank());

        String clientJwt = packet.getClientJwt();
        verifyEs384Signature(clientJwt, keyPair);
        var clientClaims = parsePayload(clientJwt);
        assertEquals(Bedrock_v2193.CODEC.getMinecraftVersion(), clientClaims.get("GameVersion").getAsString());
        assertEquals("127.0.0.1:19132", clientClaims.get("ServerAddress").getAsString());
        assertEquals("DumperBot", clientClaims.get("ThirdPartyName").getAsString());
        assertEquals(tokenClaims.get("mid").getAsString(), clientClaims.get("PlayFabId").getAsString());
        assertEquals(64, clientClaims.get("SkinImageWidth").getAsInt());
        assertEquals(32, clientClaims.get("SkinImageHeight").getAsInt());
        assertEquals(64 * 32 * 4, Base64.getDecoder().decode(clientClaims.get("SkinData").getAsString()).length);
    }

    /**
     * Verifies that {@code createLoginPacket} retains a self-signed legacy
     * certificate chain on protocols older than v944. Checks that the signed
     * chain carries the expected display name and public key claims.
     */
    @Test
    void createLoginPacketProducesLegacyCertificateChainForPre944Codecs() throws Exception {
        KeyPair keyPair = OfflineAuthHelper.generateKeyPair();
        var packet = OfflineAuthHelper.createLoginPacket(keyPair, Bedrock_v924.CODEC, "LegacyBot", "127.0.0.1:19132");

        assertEquals(Bedrock_v924.CODEC.getProtocolVersion(), packet.getProtocolVersion());
        assertInstanceOf(CertificateChainPayload.class, packet.getAuthPayload());
        var chainPayload = (CertificateChainPayload) packet.getAuthPayload();
        assertEquals(AuthType.SELF_SIGNED, chainPayload.getAuthType());
        assertEquals(1, chainPayload.getChain().size());

        String chainJwt = chainPayload.getChain().getFirst();
        verifyEs384Signature(chainJwt, keyPair);
        var chainClaims = parsePayload(chainJwt);
        assertEquals("LegacyBot", chainClaims.getAsJsonObject("extraData").get("displayName").getAsString());
        assertEquals(
                Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded()),
                chainClaims.get("identityPublicKey").getAsString()
        );
    }

    /**
     * Verifies that {@code deriveHandshakeSecret} derives the exact same
     * 32-byte AES session key as the server side of a Bedrock ECDH handshake.
     * Also confirms that malformed handshake tokens throw
     * {@code IllegalArgumentException}.
     */
    @Test
    void deriveHandshakeSecretMatchesServerKeyDerivation() throws Exception {
        KeyPair clientKeys = OfflineAuthHelper.generateKeyPair();
        KeyPair serverKeys = OfflineAuthHelper.generateKeyPair();
        byte[] salt = new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};

        var payload = new JsonObject();
        payload.addProperty("salt", Base64.getEncoder().encodeToString(salt));
        String serverPubBase64 = Base64.getEncoder().encodeToString(serverKeys.getPublic().getEncoded());
        String serverHandshakeJwt = OfflineAuthHelper.signJws(serverKeys.getPrivate(), serverPubBase64, payload);

        var derivedClientKey = OfflineAuthHelper.deriveHandshakeSecret(clientKeys.getPrivate(), serverHandshakeJwt);

        var serverAgreement = KeyAgreement.getInstance("ECDH");
        serverAgreement.init(serverKeys.getPrivate());
        serverAgreement.doPhase(clientKeys.getPublic(), true);
        var sha256 = MessageDigest.getInstance("SHA-256");
        sha256.update(salt);
        sha256.update(serverAgreement.generateSecret());
        byte[] expectedKeyBytes = sha256.digest();

        assertEquals("AES", derivedClientKey.getAlgorithm());
        assertArrayEquals(expectedKeyBytes, derivedClientKey.getEncoded());
        assertThrows(IllegalArgumentException.class,
                () -> OfflineAuthHelper.deriveHandshakeSecret(clientKeys.getPrivate(), "invalid-jwt"));
    }

    /**
     * Verifies an IEEE P1363 ES384 JWS compact signature against {@code keyPair}.
     */
    private static void verifyEs384Signature(String jwt, KeyPair keyPair) throws Exception {
        String[] parts = jwt.split("\\.");
        assertEquals(3, parts.length);
        var verifier = Signature.getInstance("SHA384withECDSAinP1363Format");
        verifier.initVerify(keyPair.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertTrue(verifier.verify(Base64.getUrlDecoder().decode(parts[2])));
    }

    /**
     * Decodes the Base64URL payload segment of a compact JWS into a JSON object.
     */
    private static JsonObject parsePayload(String jwt) {
        String[] parts = jwt.split("\\.");
        byte[] bytes = Base64.getUrlDecoder().decode(parts[1]);
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    }
}
