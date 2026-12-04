package org.allaymc.server.network.protocol.v1001;

import org.allaymc.api.utils.hash.HashUtils;
import org.allaymc.api.world.WorldData;
import org.allaymc.server.network.protocol.ProtocolData;
import org.allaymc.server.network.protocol.v975.PacketEncoder_v975;
import org.cloudburstmc.protocol.bedrock.data.clock.InitializeRegistryData;
import org.cloudburstmc.protocol.bedrock.data.clock.SyncStateData;
import org.cloudburstmc.protocol.bedrock.data.clock.SyncWorldClockStateData;
import org.cloudburstmc.protocol.bedrock.data.clock.TimeMarkerData;
import org.cloudburstmc.protocol.bedrock.data.clock.WorldClockData;
import org.cloudburstmc.protocol.bedrock.packet.SyncWorldClocksPacket;

import java.util.List;

/**
 * {@code PacketEncoder_v1001} replaces legacy {@code SetTimePacket} time
 * updates with {@code SyncWorldClocksPacket} payloads for protocol v1001
 * (MCBE 1.26.30) and newer clients while inheriting all other encodings from
 * {@code PacketEncoder_v975}.
 *
 * <p>
 * Starting in v1001, Bedrock clients drive sky time and daylight-cycle pause
 * state from the built-in {@code "minecraft:overworld"} world clock rather than
 * {@code SetTimePacket}. The first time sync for a connection emits
 * {@code InitializeRegistryData} carrying the vanilla Overworld clock ID,
 * current time, pause state, and six vanilla day-cycle time markers; subsequent
 * updates emit compact {@code SyncStateData} packets referencing the same clock
 * ID.
 */
public class PacketEncoder_v1001 extends PacketEncoder_v975 {
    // OVERWORLD_CLOCK_NAME and OVERWORLD_CLOCK_ID identify the built-in Overworld
    // world clock recognized by 1.26.30+ Bedrock clients when binding
    // SyncWorldClocksPacket state to the day-night cycle.
    /** Canonical identifier name for the built-in Overworld world clock. */
    public static final String OVERWORLD_CLOCK_NAME = "minecraft:overworld";
    /** 64-bit FNV-1 hash of {@link #OVERWORLD_CLOCK_NAME}. */
    public static final long OVERWORLD_CLOCK_ID = HashUtils.fnv1_64(OVERWORLD_CLOCK_NAME);

    /**
     * Vanilla day-cycle time markers registered with the built-in Overworld
     * clock during initial registry synchronization. Each marker ID is derived
     * from its canonical name via 64-bit FNV-1 and repeats every
     * {@code TIME_FULL} ticks.
     */
    static final List<TimeMarkerData> OVERWORLD_TIME_MARKERS = List.of(
            createTimeMarker("minecraft:sunrise", WorldData.TIME_SUNRISE),
            createTimeMarker("minecraft:night", WorldData.TIME_NIGHT),
            createTimeMarker("minecraft:noon", WorldData.TIME_NOON),
            createTimeMarker("minecraft:midnight", WorldData.TIME_MIDNIGHT),
            createTimeMarker("minecraft:day", WorldData.TIME_DAY),
            createTimeMarker("minecraft:sunset", WorldData.TIME_SUNSET)
    );

    /**
     * Creates a repeating daily {@code TimeMarkerData} entry whose marker ID is
     * the 64-bit FNV-1 hash of {@code name} and whose period is
     * {@link WorldData#TIME_FULL}.
     */
    private static TimeMarkerData createTimeMarker(String name, int time) {
        return new TimeMarkerData(HashUtils.fnv1_64(name), name, time, WorldData.TIME_FULL);
    }

    /**
     * Creates the v1001 encoder using the supplied protocol data. The parent
     * constructor retains that exact bundle and builds definition lookups;
     * callers must supply the data prepared for the selected protocol.
     */
    public PacketEncoder_v1001(ProtocolData data) {
        super(data);
    }

    /**
     * Creates a fresh {@code SyncWorldClocksPacket} synchronizing the vanilla
     * Overworld clock with the supplied time-of-day and pause flag. Setting
     * {@code initializeRegistry} to {@code true} emits
     * {@code InitializeRegistryData} with the six vanilla day-cycle time
     * markers; setting it to {@code false} emits {@code SyncStateData}.
     */
    @Override
    public SyncWorldClocksPacket encodeTime(int timeOfDay, boolean paused, boolean initializeRegistry) {
        var packet = new SyncWorldClocksPacket();
        // v1001+ clients ignore SyncStateData until InitializeRegistryData has
        // registered the Overworld clock and its built-in time markers.
        if (initializeRegistry) {
            packet.setData(new InitializeRegistryData(List.of(new WorldClockData(
                    OVERWORLD_CLOCK_ID,
                    OVERWORLD_CLOCK_NAME,
                    timeOfDay,
                    paused,
                    OVERWORLD_TIME_MARKERS
            ))));
        } else {
            packet.setData(new SyncStateData(List.of(new SyncWorldClockStateData(
                    OVERWORLD_CLOCK_ID,
                    timeOfDay,
                    paused
            ))));
        }
        return packet;
    }
}
