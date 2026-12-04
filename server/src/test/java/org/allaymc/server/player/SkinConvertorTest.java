package org.allaymc.server.player;

import org.allaymc.api.player.Skin;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

/**
 * {@code SkinConvertorTest} verifies that skin conversion copies mutable image and
 * tint payloads in both directions.
 */
class SkinConvertorTest {

    /**
     * Converts skin, cape, animation pixels, and tint lists between API and protocol
     * representations. Mutating either source or destination must leave copied
     * payloads unchanged, including nested lists and later independent conversions.
     */
    @Test
    void conversionsDeepCopyMutableSkinPayloads() {
        byte[] skinPixels = {1, 2};
        byte[] capePixels = {3, 4};
        byte[] animationPixels = {5, 6};
        var tintColors = new ArrayList<>(List.of("#111111", "#222222"));
        var skin = createSkin(skinPixels, capePixels, animationPixels, tintColors);

        var serialized = SkinConvertor.toSerializedSkin(skin);
        assertNotSame(skinPixels, serialized.getSkinData().getImage());
        assertNotSame(capePixels, serialized.getCapeData().getImage());
        assertNotSame(animationPixels, serialized.getAnimations().getFirst().image().getImage());
        assertNotSame(tintColors, serialized.getTintColors().getFirst().colors());

        skinPixels[0] = 21;
        capePixels[0] = 22;
        animationPixels[0] = 23;
        tintColors.set(0, "#source");
        assertEquals(1, serialized.getSkinData().getImage()[0]);
        assertEquals(3, serialized.getCapeData().getImage()[0]);
        assertEquals(5, serialized.getAnimations().getFirst().image().getImage()[0]);
        assertEquals("#111111", serialized.getTintColors().getFirst().colors().getFirst());

        serialized.getSkinData().getImage()[1] = 31;
        serialized.getCapeData().getImage()[1] = 32;
        serialized.getAnimations().getFirst().image().getImage()[1] = 33;
        serialized.getTintColors().getFirst().colors().set(1, "#packet");
        assertEquals(2, skinPixels[1]);
        assertEquals(4, capePixels[1]);
        assertEquals(6, animationPixels[1]);
        assertEquals("#222222", tintColors.get(1));

        var convertedBack = SkinConvertor.fromSerializedSkin(serialized);
        assertNotSame(serialized.getSkinData().getImage(), convertedBack.skinData().data());
        assertNotSame(serialized.getCapeData().getImage(), convertedBack.capeData().data());
        assertNotSame(
                serialized.getAnimations().getFirst().image().getImage(),
                convertedBack.animations().getFirst().imageData().data()
        );
        assertNotSame(serialized.getTintColors().getFirst().colors(), convertedBack.pieceTintColors().getFirst().colors());

        byte copiedSkinPixel = convertedBack.skinData().data()[0];
        byte copiedAnimationPixel = convertedBack.animations().getFirst().imageData().data()[0];
        String copiedTint = convertedBack.pieceTintColors().getFirst().colors().getFirst();
        serialized.getSkinData().getImage()[0] = 41;
        serialized.getAnimations().getFirst().image().getImage()[0] = 42;
        serialized.getTintColors().getFirst().colors().set(0, "#protocol");
        assertEquals(copiedSkinPixel, convertedBack.skinData().data()[0]);
        assertEquals(copiedAnimationPixel, convertedBack.animations().getFirst().imageData().data()[0]);
        assertEquals(copiedTint, convertedBack.pieceTintColors().getFirst().colors().getFirst());

        byte serializedCapePixel = serialized.getCapeData().getImage()[0];
        String serializedTint = serialized.getTintColors().getFirst().colors().get(1);
        convertedBack.capeData().data()[0] = 51;
        convertedBack.pieceTintColors().getFirst().colors().set(1, "#api");
        assertEquals(serializedCapePixel, serialized.getCapeData().getImage()[0]);
        assertEquals(serializedTint, serialized.getTintColors().getFirst().colors().get(1));

        var second = SkinConvertor.toSerializedSkin(skin);
        assertNotSame(serialized.getSkinData().getImage(), second.getSkinData().getImage());
        assertNotSame(serialized.getTintColors().getFirst().colors(), second.getTintColors().getFirst().colors());
        assertEquals("persona-profile-hash-v2168", serialized.getProfileHash());
        assertEquals("persona-profile-hash-v2168", convertedBack.profileHash());
    }

    /**
     * Converts skins built with a {@code null} {@code profileHash} or the
     * legacy 20-argument constructor to {@code SerializedSkin}. Both paths must
     * normalize absent hashes to an empty string so v2168+ wire serialization
     * never writes a {@code null} string.
     */
    @Test
    void absentProfileHashNormalizesToEmptyString() {
        var skinWithoutHash = createSkin(new byte[]{1}, new byte[]{2}, new byte[]{3}, new ArrayList<>(List.of("#111111")))
                .toBuilder()
                .profileHash(null)
                .build();
        assertEquals("", SkinConvertor.toSerializedSkin(skinWithoutHash).getProfileHash());

        var legacyCtorSkin = new Skin(
                "skin-id", "playfab-id", "{\"geometry\":{\"default\":\"geometry.humanoid.custom\"}}",
                new Skin.ImageData(1, 1, new byte[]{1}), List.of(),
                new Skin.ImageData(1, 1, new byte[]{2}), "geo", "anim", "1.0.0",
                false, true, false, true, "cape-id", "full-id", "#abcdef", Skin.ARM_SIZE_WIDE,
                List.of(), List.of(), true
        );
        assertEquals("", legacyCtorSkin.profileHash());
        assertEquals("", SkinConvertor.toSerializedSkin(legacyCtorSkin).getProfileHash());
    }

    /**
     * Creates a skin fixture retaining the supplied mutable pixel arrays and tint
     * list. Small image dimensions intentionally avoid validating a real skin,
     * allowing the tests to isolate conversion ownership and copying behavior.
     */
    private static Skin createSkin(
            byte[] skinPixels,
            byte[] capePixels,
            byte[] animationPixels,
            List<String> tintColors
    ) {
        return Skin.builder()
                .skinId("skin-id")
                .playFabId("playfab-id")
                .skinResourcePatch("{\"geometry\":{\"default\":\"geometry.humanoid.custom\"}}")
                .skinData(new Skin.ImageData(1, 1, skinPixels))
                .animations(new ArrayList<>(List.of(new Skin.AnimationData(
                        new Skin.ImageData(1, 1, animationPixels),
                        Skin.AnimationType.FACE,
                        1,
                        Skin.ExpressionType.LINEAR
                ))))
                .capeData(new Skin.ImageData(1, 1, capePixels))
                .skinGeometry("geometry-data")
                .animationData("animation-data")
                .geometryDataEngineVersion("1.0.0")
                .premiumSkin(false)
                .personaSkin(true)
                .personaCapeOnClassicSkin(false)
                .primaryUser(true)
                .capeId("cape-id")
                .fullId("full-id")
                .skinColor("#abcdef")
                .armSize(Skin.ARM_SIZE_WIDE)
                .personaPieces(new ArrayList<>(List.of(new Skin.PersonaPieces(
                        "piece-id", "persona_hair", "pack-id", false, "product-id"
                ))))
                .pieceTintColors(new ArrayList<>(List.of(new Skin.PersonaPieceTintColor(
                        "persona_hair", tintColors
                ))))
                .overrideAppearance(true)
                .profileHash("persona-profile-hash-v2168")
                .build();
    }
}
