package org.allaymc.data.dumper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;
import org.cloudburstmc.protocol.bedrock.data.auth.CertificateChainPayload;
import org.cloudburstmc.protocol.bedrock.data.auth.TokenPayload;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;

import javax.crypto.KeyAgreement;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * {@code OfflineAuthHelper} builds self-signed Bedrock login packets and derives
 * ECDH session keys for offline BDS connections without contacting Mojang
 * discovery endpoints. Protocol library validation helpers perform online HTTPS
 * lookups in their static initializers, so keeping offline cryptographic setup
 * inside this helper allows the dumper to work in air-gapped environments and
 * deterministic unit tests.
 *
 * <p>
 * Both the identity token and client metadata JWT are signed with ECDSA
 * P-384 ({@code ES384}) using the JDK's IEEE P1363 signature format, matching
 * JWS compact serialization directly without manual ASN.1 conversion. Protocol
 * {@code v944} (1.26.10) and newer send a self-signed OIDC multiplayer
 * {@code TokenPayload} because modern BDS rejects legacy certificate chains for
 * offline logins; earlier protocols keep a self-signed
 * {@code CertificateChainPayload}. Client metadata embeds a valid opaque 64x32
 * RGBA skin so strict servers accept the login without rejecting skin
 * dimensions or transparency.
 */
public final class OfflineAuthHelper {
    /** Compact JSON serializer disabling HTML escaping so Base64 padding stays literal. */
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    /** First Bedrock protocol version requiring OIDC multiplayer tokens for offline BDS login. */
    private static final int OIDC_OFFLINE_PROTOCOL_VERSION = 944;
    /** OIDC audience claim expected by Bedrock multiplayer authentication tokens. */
    private static final String OIDC_MULTIPLAYER_AUDIENCE = "api://auth-minecraft-services/multiplayer";
    /** Elliptic curve name required by Bedrock authentication and ECDH handshakes. */
    private static final String EC_CURVE = "secp384r1";
    /** JWS algorithm header matching P-384 ECDSA signatures. */
    private static final String JWS_ALG = "ES384";
    /** JDK signature algorithm emitting raw R||S JWS bytes for ES384. */
    private static final String JCA_ES384_P1363 = "SHA384withECDSAinP1363Format";
    /** Skin texture width in pixels for the minimal valid offline skin. */
    private static final int SKIN_WIDTH = 64;
    /** Skin texture height in pixels for the minimal valid offline skin. */
    private static final int SKIN_HEIGHT = 32;
    /** Token validity duration in seconds for generated offline login JWTs. */
    private static final long TOKEN_LIFETIME_SECONDS = 3600L;
    /** Base64-encoded opaque 64x32 RGBA skin payload accepted by BDS and Allay. */
    private static final String DEFAULT_SKIN_DATA_BASE64 = createOpaqueSkinBase64();
    /** Base64-encoded default humanoid skin resource patch JSON. */
    private static final String DEFAULT_SKIN_RESOURCE_PATCH_BASE64 = Base64.getEncoder().encodeToString(
            "{\"geometry\":{\"default\":\"geometry.humanoid.custom\"}}".getBytes(StandardCharsets.UTF_8)
    );
    /** Base64-encoded empty skin geometry JSON payload. */
    private static final String EMPTY_JSON_BASE64 = Base64.getEncoder().encodeToString(
            "{}".getBytes(StandardCharsets.UTF_8)
    );
    /** Base64-encoded skin geometry engine version string. */
    private static final String ENGINE_VERSION_BASE64 = Base64.getEncoder().encodeToString(
            "1.12.0".getBytes(StandardCharsets.UTF_8)
    );

    /**
     * Prevents instantiation of this static cryptographic helper class.
     */
    private OfflineAuthHelper() {
    }

    /**
     * Generates a fresh P-384 elliptic-curve key pair for one offline client
     * session. Callers keep the private key to sign the login JWTs and complete
     * any subsequent {@code ServerToClientHandshakePacket} key agreement.
     *
     * @return newly generated {@code secp384r1} key pair
     */
    public static KeyPair generateKeyPair() {
        try {
            var generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec(EC_CURVE));
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Unable to generate P-384 EC key pair", e);
        }
    }

    /**
     * Builds a complete self-signed {@code LoginPacket} suitable for connecting to
     * an offline Bedrock server with the selected codec, player name, and server
     * address. Protocols {@code >= 944} emit an OIDC {@code TokenPayload} with
     * {@code AuthType.SELF_SIGNED}, while older protocols emit a single-element
     * {@code CertificateChainPayload}; both bind {@code keyPair}'s public key so
     * the server can initiate Bedrock encryption against the same key.
     *
     * <p>
     * Client metadata includes valid device identifiers, input modes, language,
     * game version matching {@code codec}, and an opaque 64x32 skin so neither BDS
     * nor Allay rejects the connection for missing or malformed skin fields.
     *
     * @param keyPair session P-384 key pair used to sign both JWT payloads
     * @param codec protocol codec supplying protocol and Minecraft version strings
     * @param playerName offline display name placed in identity and client claims
     * @param serverAddress {@code host:port} string advertised in client metadata
     * @return populated login packet ready for immediate transmission
     */
    public static LoginPacket createLoginPacket(
            KeyPair keyPair,
            BedrockCodec codec,
            String playerName,
            String serverAddress
    ) {
        Objects.requireNonNull(keyPair, "keyPair");
        Objects.requireNonNull(codec, "codec");
        Objects.requireNonNull(playerName, "playerName");
        Objects.requireNonNull(serverAddress, "serverAddress");

        String publicKeyBase64 = Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
        UUID identityUuid = UUID.nameUUIDFromBytes(("allay-dumper:" + playerName).getBytes(StandardCharsets.UTF_8));
        String playFabId = String.format("%016x", identityUuid.getMostSignificantBits());
        long nowSeconds = Instant.now().getEpochSecond();

        String clientJwt = signJws(
                keyPair.getPrivate(),
                publicKeyBase64,
                buildClientDataClaims(codec, playerName, serverAddress, playFabId)
        );

        var packet = new LoginPacket();
        packet.setProtocolVersion(codec.getProtocolVersion());
        // Modern BDS (1.26.10+, v944+) rejects legacy certificate chains during offline login
        // with LOGIN_PACKET_NO_CERT and requires a self-signed OIDC multiplayer TokenPayload.
        if (codec.getProtocolVersion() >= OIDC_OFFLINE_PROTOCOL_VERSION) {
            var tokenClaims = new JsonObject();
            // Backdate nbf slightly so minor clock skew between host and local BDS
            // cannot trigger premature token-validity rejection during login.
            tokenClaims.addProperty("nbf", nowSeconds - 60L);
            tokenClaims.addProperty("exp", nowSeconds + TOKEN_LIFETIME_SECONDS);
            tokenClaims.addProperty("aud", OIDC_MULTIPLAYER_AUDIENCE);
            tokenClaims.addProperty("ipt", "PlayFab");
            tokenClaims.addProperty("mid", playFabId);
            tokenClaims.addProperty("tid", "20CA2");
            tokenClaims.addProperty("cpk", publicKeyBase64);
            tokenClaims.addProperty("xid", "");
            tokenClaims.addProperty("xname", playerName);
            tokenClaims.addProperty("leguuid", identityUuid.toString());

            String oidcJwt = signJws(keyPair.getPrivate(), publicKeyBase64, tokenClaims);
            packet.setAuthPayload(new TokenPayload(oidcJwt, AuthType.SELF_SIGNED));
        } else {
            var extraData = new JsonObject();
            extraData.addProperty("displayName", playerName);
            extraData.addProperty("identity", identityUuid.toString());
            extraData.addProperty("XUID", "");

            var chainPayload = new JsonObject();
            // Backdate nbf slightly so minor clock skew between host and local BDS
            // cannot trigger premature token-validity rejection during login.
            chainPayload.addProperty("nbf", nowSeconds - 60L);
            chainPayload.addProperty("iat", nowSeconds);
            chainPayload.addProperty("exp", nowSeconds + TOKEN_LIFETIME_SECONDS);
            chainPayload.addProperty("identityPublicKey", publicKeyBase64);
            chainPayload.add("extraData", extraData);

            String chainJwt = signJws(keyPair.getPrivate(), publicKeyBase64, chainPayload);
            packet.setAuthPayload(new CertificateChainPayload(List.of(chainJwt), AuthType.SELF_SIGNED));
        }
        packet.setClientJwt(clientJwt);
        return packet;
    }

    /**
     * Derives the 256-bit AES session key from a server's
     * {@code ServerToClientHandshakePacket} JWT and the client's session private
     * key. Extracts the Base64 X.509 server public key from the JWS {@code x5u}
     * header and the 16-byte {@code salt} claim from the payload, then hashes
     * {@code salt || ecdhSharedSecret} with SHA-256 to match Bedrock's cipher
     * derivation.
     *
     * <p>
     * This method trusts the local server's key without verifying Mojang trust
     * roots because it targets offline BDS data dumps; malformed JWT segments,
     * missing {@code x5u} or {@code salt} fields, or incompatible EC keys throw
     * {@code IllegalArgumentException}.
     *
     * @param clientPrivateKey client P-384 private key matching the login chain
     * @param handshakeJwt compact JWS received in {@code ServerToClientHandshakePacket}
     * @return 32-byte AES secret key ready for {@code BedrockSession.enableEncryption}
     * @throws IllegalArgumentException if the handshake JWT or key material is invalid
     */
    public static SecretKey deriveHandshakeSecret(PrivateKey clientPrivateKey, String handshakeJwt) {
        Objects.requireNonNull(clientPrivateKey, "clientPrivateKey");
        Objects.requireNonNull(handshakeJwt, "handshakeJwt");

        String[] parts = handshakeJwt.split("\\.");
        if (parts.length < 2) {
            throw new IllegalArgumentException("Malformed handshake JWT: expected at least 2 segments");
        }

        try {
            var header = decodeBase64UrlJson(parts[0]);
            var payload = decodeBase64UrlJson(parts[1]);
            if (!header.has("x5u") || !payload.has("salt")) {
                throw new IllegalArgumentException("Handshake JWT is missing required 'x5u' header or 'salt' claim");
            }

            byte[] serverKeyBytes = Base64.getDecoder().decode(header.get("x5u").getAsString());
            PublicKey serverPublicKey = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(serverKeyBytes));
            byte[] salt = Base64.getDecoder().decode(payload.get("salt").getAsString());

            // Bedrock derives its AES session key as SHA-256(salt || ECDH(clientPriv, serverPub)),
            // so updating the digest in that exact byte order matches the server cipher state.
            var agreement = KeyAgreement.getInstance("ECDH");
            agreement.init(clientPrivateKey);
            agreement.doPhase(serverPublicKey, true);
            byte[] sharedSecret = agreement.generateSecret();

            var sha256 = MessageDigest.getInstance("SHA-256");
            sha256.update(salt);
            sha256.update(sharedSecret);
            return new SecretKeySpec(sha256.digest(), "AES");
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to derive Bedrock encryption key from handshake JWT", e);
        }
    }

    /**
     * Signs a JSON claim object into a compact ES384 JWS carrying the supplied
     * Base64 X.509 public key in its {@code x5u} header.
     */
    static String signJws(PrivateKey privateKey, String publicKeyBase64, JsonObject payload) {
        var header = new JsonObject();
        header.addProperty("alg", JWS_ALG);
        header.addProperty("x5u", publicKeyBase64);

        var urlEncoder = Base64.getUrlEncoder().withoutPadding();
        String encodedHeader = urlEncoder.encodeToString(GSON.toJson(header).getBytes(StandardCharsets.UTF_8));
        String encodedPayload = urlEncoder.encodeToString(GSON.toJson(payload).getBytes(StandardCharsets.UTF_8));
        String signingInput = encodedHeader + "." + encodedPayload;

        try {
            // Request IEEE P1363 output directly so the signature matches the 96-byte
            // raw R||S representation required by JWS ES384 without DER transcoding.
            var signature = Signature.getInstance(JCA_ES384_P1363);
            signature.initSign(privateKey);
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            String encodedSig = urlEncoder.encodeToString(signature.sign());
            return signingInput + "." + encodedSig;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to sign ES384 offline login JWT", e);
        }
    }

    /**
     * Builds the client metadata claim object required by Bedrock servers during
     * login, including device info, game version, and a minimal valid skin.
     */
    private static JsonObject buildClientDataClaims(
            BedrockCodec codec,
            String playerName,
            String serverAddress,
            String playFabId
    ) {
        var claims = new JsonObject();
        claims.addProperty("ClientRandomId", ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE));
        claims.addProperty("CurrentInputMode", 1);
        claims.addProperty("DefaultInputMode", 1);
        claims.addProperty("DeviceId", UUID.randomUUID().toString());
        claims.addProperty("DeviceModel", "");
        claims.addProperty("DeviceOS", 1);
        claims.addProperty("GameVersion", codec.getMinecraftVersion());
        claims.addProperty("GuiScale", 0);
        claims.addProperty("LanguageCode", "en_GB");
        claims.addProperty("PlatformOfflineId", "");
        claims.addProperty("PlatformOnlineId", "");
        claims.addProperty("SelfSignedId", UUID.randomUUID().toString());
        claims.addProperty("ServerAddress", serverAddress);
        claims.addProperty("ThirdPartyName", playerName);
        claims.addProperty("UIProfile", 0);
        claims.addProperty("ArmSize", "wide");
        claims.addProperty("CapeData", "");
        claims.addProperty("CapeId", "");
        claims.addProperty("CapeImageHeight", 0);
        claims.addProperty("CapeImageWidth", 0);
        claims.addProperty("CapeOnClassicSkin", false);
        claims.addProperty("PersonaSkin", false);
        claims.addProperty("PlayFabId", playFabId);
        claims.addProperty("PremiumSkin", false);
        claims.addProperty("SkinAnimationData", "");
        claims.addProperty("SkinColor", "#0");
        claims.addProperty("SkinData", DEFAULT_SKIN_DATA_BASE64);
        claims.addProperty("SkinGeometryData", EMPTY_JSON_BASE64);
        claims.addProperty("SkinGeometryDataEngineVersion", ENGINE_VERSION_BASE64);
        claims.addProperty("SkinId", UUID.randomUUID().toString());
        claims.addProperty("SkinImageHeight", SKIN_HEIGHT);
        claims.addProperty("SkinImageWidth", SKIN_WIDTH);
        claims.addProperty("SkinResourcePatch", DEFAULT_SKIN_RESOURCE_PATCH_BASE64);
        claims.add("AnimatedImageData", new JsonArray());
        claims.add("PersonaPieces", new JsonArray());
        claims.add("PieceTintColors", new JsonArray());
        return claims;
    }

    /**
     * Decodes a Base64URL-encoded JWT segment into a JSON object.
     */
    private static JsonObject decodeBase64UrlJson(String segment) {
        byte[] bytes = Base64.getUrlDecoder().decode(segment);
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    /**
     * Creates a Base64-encoded opaque 64x32 RGBA skin bitmap so servers validating
     * skin byte length and alpha channels accept the headless client.
     */
    private static String createOpaqueSkinBase64() {
        byte[] rgba = new byte[SKIN_WIDTH * SKIN_HEIGHT * 4];
        for (int i = 0; i < rgba.length; i += 4) {
            rgba[i] = (byte) 0x80;
            rgba[i + 1] = (byte) 0x80;
            rgba[i + 2] = (byte) 0x80;
            rgba[i + 3] = (byte) 0xFF;
        }
        return Base64.getEncoder().encodeToString(rgba);
    }
}
