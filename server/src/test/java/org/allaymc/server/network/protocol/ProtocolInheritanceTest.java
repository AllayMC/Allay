package org.allaymc.server.network.protocol;

import org.allaymc.server.network.protocol.v1001.PacketEncoder_v1001;
import org.allaymc.server.network.protocol.v1001.Protocol_v1001;
import org.allaymc.server.network.protocol.v2168.PacketEncoder_v2168;
import org.allaymc.server.network.protocol.v2168.Protocol_v2168;
import org.allaymc.server.network.protocol.v2169.PacketEncoder_v2169;
import org.allaymc.server.network.protocol.v2169.Protocol_v2169;
import org.allaymc.server.network.protocol.v2193.PacketEncoder_v2193;
import org.allaymc.server.network.protocol.v2193.Protocol_v2193;
import org.allaymc.server.network.protocol.v2225.PacketEncoder_v2225;
import org.allaymc.server.network.protocol.v2225.Protocol_v2225;
import org.allaymc.server.network.protocol.v766.PacketEncoder_v766;
import org.allaymc.server.network.protocol.v766.PacketEncoder_v766_NetEase;
import org.allaymc.server.network.protocol.v766.Protocol_v766;
import org.allaymc.server.network.protocol.v766.Protocol_v766_NetEase;
import org.allaymc.server.network.protocol.v818.PacketEncoder_v818;
import org.allaymc.server.network.protocol.v818.Protocol_v818;
import org.allaymc.server.network.protocol.v819.PacketEncoder_v819;
import org.allaymc.server.network.protocol.v819.PacketEncoder_v819_NetEase;
import org.allaymc.server.network.protocol.v819.Protocol_v819;
import org.allaymc.server.network.protocol.v819.Protocol_v819_NetEase;
import org.allaymc.server.network.protocol.v827.PacketEncoder_v827;
import org.allaymc.server.network.protocol.v827.Protocol_v827;
import org.allaymc.server.network.protocol.v844.PacketEncoder_v844;
import org.allaymc.server.network.protocol.v844.Protocol_v844;
import org.allaymc.server.network.protocol.v859.PacketEncoder_v859;
import org.allaymc.server.network.protocol.v859.Protocol_v859;
import org.allaymc.server.network.protocol.v860.PacketEncoder_v860;
import org.allaymc.server.network.protocol.v860.PacketEncoder_v860_NetEase;
import org.allaymc.server.network.protocol.v860.Protocol_v860;
import org.allaymc.server.network.protocol.v860.Protocol_v860_NetEase;
import org.allaymc.server.network.protocol.v898.PacketEncoder_v898;
import org.allaymc.server.network.protocol.v898.PacketEncoder_v898_NetEase;
import org.allaymc.server.network.protocol.v898.Protocol_v898;
import org.allaymc.server.network.protocol.v898.Protocol_v898_NetEase;
import org.allaymc.server.network.protocol.v924.PacketEncoder_v924;
import org.allaymc.server.network.protocol.v924.Protocol_v924;
import org.allaymc.server.network.protocol.v944.PacketEncoder_v944;
import org.allaymc.server.network.protocol.v944.Protocol_v944;
import org.allaymc.server.network.protocol.v975.PacketEncoder_v975;
import org.allaymc.server.network.protocol.v975.Protocol_v975;
import org.cloudburstmc.protocol.bedrock.codec.v860_netease.Bedrock_v860_NetEase;
import org.cloudburstmc.protocol.bedrock.codec.v898_netease.Bedrock_v898_NetEase;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code ProtocolInheritanceTest} checks declared protocol inheritance and
 * construction-time codec identities across supported variants.
 */
class ProtocolInheritanceTest {
    /**
     * Inspects the oldest international protocol class through reflection. It
     * must remain abstract so that construction of concrete supported variants
     * continues through subclasses rather than this baseline type.
     */
    @Test
    void oldestInternationalProtocolIsAnAbstractUnregisteredBaseline() {
        assertTrue(Modifier.isAbstract(Protocol_v766.class.getModifiers()));
    }

    /**
     * Lists the international protocol classes in their intended version order.
     * Each later class must directly extend the preceding entry, preserving the
     * explicit implementation inheritance chain.
     */
    @Test
    void internationalProtocolsExtendThePreviousInternationalVersion() {
        assertDirectChain(List.of(
                Protocol_v766.class,
                Protocol_v818.class,
                Protocol_v819.class,
                Protocol_v827.class,
                Protocol_v844.class,
                Protocol_v859.class,
                Protocol_v860.class,
                Protocol_v898.class,
                Protocol_v924.class,
                Protocol_v944.class,
                Protocol_v975.class,
                Protocol_v1001.class,
                Protocol_v2168.class,
                Protocol_v2169.class,
                Protocol_v2193.class,
                Protocol_v2225.class
        ));
    }

    /**
     * Lists international packet encoders from the baseline through the newest
     * implementation. Each later encoder must directly extend its preceding
     * version, preserving inherited operations across that declared chain.
     */
    @Test
    void internationalEncodersExtendThePreviousInternationalVersion() {
        assertDirectChain(List.of(
                PacketEncoder_v766.class,
                PacketEncoder_v818.class,
                PacketEncoder_v819.class,
                PacketEncoder_v827.class,
                PacketEncoder_v844.class,
                PacketEncoder_v859.class,
                PacketEncoder_v860.class,
                PacketEncoder_v898.class,
                PacketEncoder_v924.class,
                PacketEncoder_v944.class,
                PacketEncoder_v975.class,
                PacketEncoder_v1001.class,
                PacketEncoder_v2168.class,
                PacketEncoder_v2169.class,
                PacketEncoder_v2193.class,
                PacketEncoder_v2225.class
        ));
    }

    /**
     * Inspects the direct parents of supported NetEase protocol and encoder
     * classes. Every branch must extend its same-version international
     * implementation rather than another distribution-specific branch.
     */
    @Test
    void netEaseBranchesDirectlyFromTheSameVersionInternationalClass() {
        assertEquals(Protocol_v766.class, Protocol_v766_NetEase.class.getSuperclass());
        assertEquals(PacketEncoder_v766.class, PacketEncoder_v766_NetEase.class.getSuperclass());
        assertEquals(Protocol_v819.class, Protocol_v819_NetEase.class.getSuperclass());
        assertEquals(PacketEncoder_v819.class, PacketEncoder_v819_NetEase.class.getSuperclass());
        assertEquals(Protocol_v860.class, Protocol_v860_NetEase.class.getSuperclass());
        assertEquals(PacketEncoder_v860.class, PacketEncoder_v860_NetEase.class.getSuperclass());
        assertEquals(Protocol_v898.class, Protocol_v898_NetEase.class.getSuperclass());
        assertEquals(PacketEncoder_v898.class, PacketEncoder_v898_NetEase.class.getSuperclass());
    }

    /**
     * Constructs supported protocol classes without initializing their payload
     * data. International instances must expose their declared variant and
     * version, and NetEase instances must retain their selected distribution
     * identities and codec.
     */
    @Test
    void protocolClassesExposeTheirExactCodecIdentity() {
        var international = List.of(
                new Protocol_v818(),
                new Protocol_v819(),
                new Protocol_v827(),
                new Protocol_v844(),
                new Protocol_v859(),
                new Protocol_v860(),
                new Protocol_v898(),
                new Protocol_v924(),
                new Protocol_v944(),
                new Protocol_v975(),
                new Protocol_v1001(),
                new Protocol_v2168(),
                new Protocol_v2169(),
                new Protocol_v2193(),
                new Protocol_v2225()
        );
        var expectedVersions = List.of(818, 819, 827, 844, 859, 860, 898, 924, 944, 975, 1001, 2168, 2169, 2193, 2225);

        for (int index = 0; index < international.size(); index++) {
            var protocol = international.get(index);
            assertEquals(ClientVariant.INTERNATIONAL, protocol.getVariant());
            assertEquals(expectedVersions.get(index), protocol.getProtocolVersion());
        }

        var netEaseV766 = new Protocol_v766_NetEase();
        var netEaseV819 = new Protocol_v819_NetEase();
        var netEaseV860 = new Protocol_v860_NetEase();
        var netEaseV898 = new Protocol_v898_NetEase();
        assertEquals(ClientVariant.NETEASE, netEaseV766.getVariant());
        assertEquals(766, netEaseV766.getProtocolVersion());
        assertEquals(ClientVariant.NETEASE, netEaseV819.getVariant());
        assertEquals(819, netEaseV819.getProtocolVersion());
        assertEquals(ClientVariant.NETEASE, netEaseV860.getVariant());
        assertEquals(860, netEaseV860.getProtocolVersion());
        assertSame(Bedrock_v860_NetEase.CODEC, netEaseV860.getCodec());
        assertEquals(ClientVariant.NETEASE, netEaseV898.getVariant());
        assertEquals(898, netEaseV898.getProtocolVersion());
        assertSame(Bedrock_v898_NetEase.CODEC, netEaseV898.getCodec());
    }

    /**
     * Checks that each class directly extends the preceding list entry. The
     * first entry is the baseline and has no parent assertion; callers must
     * supply the intended inheritance order.
     */
    private static void assertDirectChain(List<Class<?>> chain) {
        for (int index = 1; index < chain.size(); index++) {
            assertEquals(chain.get(index - 1), chain.get(index).getSuperclass());
        }
    }
}
