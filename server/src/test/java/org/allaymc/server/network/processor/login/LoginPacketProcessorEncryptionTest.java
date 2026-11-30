package org.allaymc.server.network.processor.login;

import org.allaymc.api.player.PlayerManager;
import org.allaymc.api.player.Skin;
import org.allaymc.api.server.Server;
import org.allaymc.server.AllayServer;
import org.allaymc.server.ServerSettings;
import org.allaymc.server.network.AllayNetworkInterface;
import org.allaymc.server.network.protocol.ClientVariant;
import org.allaymc.server.network.protocol.Protocol;
import org.allaymc.server.player.AllayLoginData;
import org.allaymc.server.player.AllayPlayer;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.*;

/**
 * {@code LoginPacketProcessorEncryptionTest} verifies that login skips the
 * Bedrock-layer encryption handshake when the source transport already provides
 * transport encryption.
 */
@ExtendWith(MockitoExtension.class)
class LoginPacketProcessorEncryptionTest {

    /** Mock player completing login over a DTLS-encrypted transport. */
    @Mock
    private AllayPlayer player;
    /** Mock source transport opting out of Bedrock-layer encryption. */
    @Mock
    private AllayNetworkInterface sourceInterface;
    /** Mock negotiated protocol for the connecting client. */
    @Mock
    private Protocol protocol;
    /** Mock decoded login payload satisfying access and skin validation. */
    @Mock
    private AllayLoginData loginData;
    /** Mock validated player skin returned by the decoded login data. */
    @Mock
    private Skin skin;
    /** Mock server instance exposing player ban and online lookups. */
    @Mock
    private Server server;
    /** Mock player manager reporting no bans or duplicate sessions. */
    @Mock
    private PlayerManager playerManager;

    /**
     * Simulates a valid login arriving over a transport that returns
     * {@code false} from {@code supportsNetworkEncryption()} while server
     * network encryption is enabled. Login must complete directly without
     * setting the encryption flag or sending a handshake packet.
     */
    @Test
    void skipsBedrockEncryptionWhenTransportDoesNotSupportIt() {
        var uuid = UUID.randomUUID();
        when(player.getSourceInterface()).thenReturn(sourceInterface);
        when(sourceInterface.verifyLoginIdentity(player, loginData)).thenReturn(true);
        when(sourceInterface.supportsNetworkEncryption()).thenReturn(false);
        when(player.getProtocol()).thenReturn(protocol);
        when(protocol.getVariant()).thenReturn(ClientVariant.INTERNATIONAL);
        when(protocol.getProtocolVersion()).thenReturn(2169);
        when(player.getLoginData()).thenReturn(loginData);
        when(player.getOriginName()).thenReturn("Steve");
        when(loginData.getUuid()).thenReturn(uuid);
        when(loginData.getXname()).thenReturn("Steve");
        when(loginData.isAuthed()).thenReturn(true);
        when(loginData.getSkin()).thenReturn(skin);
        when(skin.isValid()).thenReturn(true);

        when(server.getPlayerManager()).thenReturn(playerManager);
        when(playerManager.isBanned(uuid.toString())).thenReturn(false);
        when(playerManager.isBanned("Steve")).thenReturn(false);
        when(playerManager.getPlayers()).thenReturn(Map.of());

        var settings = mock(ServerSettings.class);
        var genericSettings = mock(ServerSettings.GenericSettings.class);
        var networkSettings = mock(ServerSettings.NetworkSettings.class);
        when(settings.genericSettings()).thenReturn(genericSettings);
        when(settings.networkSettings()).thenReturn(networkSettings);
        when(genericSettings.enableWhitelist()).thenReturn(false);
        when(networkSettings.enableNetworkEncryption()).thenReturn(true);

        var processor = new LoginPacketProcessor() {
            @Override
            protected AllayLoginData decodeLoginData(LoginPacket packet) {
                return loginData;
            }
        };

        try (
                MockedStatic<Server> serverStatic = mockStatic(Server.class);
                MockedStatic<AllayServer> allayServer = mockStatic(AllayServer.class)
        ) {
            serverStatic.when(Server::getInstance).thenReturn(server);
            allayServer.when(AllayServer::getSettings).thenReturn(settings);
            processor.handle(player, new LoginPacket());
        }

        verify(player).completeLogin();
        verify(player, never()).setNetworkEncryptionEnabled(anyBoolean());
        verify(player, never()).sendPacketImmediately(any());
        verify(player, never()).getSession();
    }
}
