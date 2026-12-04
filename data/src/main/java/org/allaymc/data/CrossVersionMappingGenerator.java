package org.allaymc.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import lombok.extern.slf4j.Slf4j;
import org.allaymc.api.utils.hash.HashUtils;
import org.allaymc.server.network.ProtocolInfo;
import org.allaymc.server.network.protocol.ProtocolMappingLoader;
import org.allaymc.updater.block.BlockStateUpdaters;
import org.allaymc.updater.item.ItemStateUpdaters;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.cloudburstmc.nbt.NbtUtils;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/**
 * {@code CrossVersionMappingGenerator} builds precomputed cross-version block
 * state hash delta maps and item rename/fallback tables from historical
 * {@code BedrockData} snapshots and Allay's {@code StateUpdater} migrations.
 * Rather than hand-maintaining inverse downgrade rules for every legacy
 * protocol, it runs {@code BlockStateUpdaters} and {@code ItemStateUpdaters}
 * forward over each historical palette, projects newly added constant-default
 * state properties back onto the upgraded set, and falls back to curated rules
 * in {@code downgrade_fallbacks.json} for blocks and items absent in the target
 * version.
 *
 * <p>
 * Every generated block delta map stores only entries where the client hash
 * differs from the latest baseline hash and asserts that 100% of emitted client
 * hashes exist in the target version's real {@code block_palette.nbt}. Item
 * mappings assert that every renamed identifier and fallback identifier exists
 * in the target version's {@code items.json}. The server loads these compact
 * artifacts at runtime without bundling historical palettes or running
 * {@code StateUpdater} on startup.
 */
@Slf4j
public final class CrossVersionMappingGenerator {

    /**
     * {@code UNKNOWN_BLOCK_NAME} identifies the Bedrock unknown block whose
     * runtime hash is fixed to {@code -2} instead of FNV-1a hashing its NBT.
     */
    private static final String UNKNOWN_BLOCK_NAME = "minecraft:unknown";
    /**
     * {@code MAX_FALLBACK_DEPTH} caps cascading fallback rule evaluation so a
     * cyclic fallback configuration terminates and falls back to the default.
     */
    private static final int MAX_FALLBACK_DEPTH = 16;

    /**
     * {@code GSON} serializes item mapping JSON artifacts with deterministic
     * indentation and unescaped characters so regenerated diffs stay readable.
     */
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    /**
     * {@code LATEST_SNAPSHOT} names the {@code BedrockData} snapshot directory
     * matching Allay's current server vanilla feature baseline.
     */
    private static final String LATEST_SNAPSHOT = "1.26.60.6";

    /**
     * Ordered epoch specifications mapping each deduplicated runtime epoch name
     * to its source {@code BedrockData} snapshot and whether block and/or item
     * mapping artifacts should be emitted for that epoch.
     */
    private static final List<EpochSpec> EPOCHS = List.of(
            new EpochSpec("v766", "1.21.50.10", true, true),
            new EpochSpec("v818", "1.21.90.4", true, true),
            new EpochSpec("v819", "1.21.93.1", false, true),
            new EpochSpec("v827", "1.21.100.7", true, true),
            new EpochSpec("v844", "1.21.111.1", true, true),
            new EpochSpec("v898", "1.21.130.4", false, true),
            new EpochSpec("v944", "1.26.12.2", true, true),
            new EpochSpec("v975", "1.26.20.4", true, true),
            new EpochSpec("v1001", "1.26.33.1", true, true),
            new EpochSpec("v2168", "1.26.40.8", true, true),
            new EpochSpec("v2193", "1.26.50.5", true, true)
    );

    /**
     * Generates cross-version protocol block and item mapping resources from
     * {@code BedrockData} into {@code data/resources/protocol_mappings}.
     * Callers may override input or output paths with {@code --bedrock-data=},
     * {@code --fallbacks=}, and {@code --output=}; unrecognized arguments throw
     * {@code IllegalArgumentException}.
     */
    public static void main(String[] args) throws IOException {
        Path bedrockDataDir = Path.of("../BedrockData");
        Path fallbacksFile = Path.of("data/resources/unpacked/downgrade_fallbacks.json");
        Path outputDir = Path.of("data/resources/protocol_mappings");

        for (String arg : args) {
            if (arg.startsWith("--bedrock-data=")) {
                bedrockDataDir = Path.of(arg.substring("--bedrock-data=".length()));
            } else if (arg.startsWith("--fallbacks=")) {
                fallbacksFile = Path.of(arg.substring("--fallbacks=".length()));
            } else if (arg.startsWith("--output=")) {
                outputDir = Path.of(arg.substring("--output=".length()));
            } else {
                throw new IllegalArgumentException("Unknown argument: " + arg);
            }
        }

        var fallbacks = FallbackRules.load(fallbacksFile);
        var latestStates = loadPalette(bedrockDataDir.resolve(LATEST_SNAPSHOT).resolve("block_palette.nbt"));
        var latestItems = loadItemNames(bedrockDataDir.resolve(LATEST_SNAPSHOT).resolve("items.json"));
        int latestBlockVersion = ProtocolInfo.BLOCK_STATE_UPDATER.getVersion();
        int latestItemVersion = ProtocolInfo.ITEM_STATE_UPDATER.getVersion();

        Path blocksDir = outputDir.resolve("blocks");
        Path itemsDir = outputDir.resolve("items");
        Files.createDirectories(blocksDir);
        Files.createDirectories(itemsDir);

        for (var epoch : EPOCHS) {
            Path snapshotDir = bedrockDataDir.resolve(epoch.snapshot());
            var oldStates = loadPalette(snapshotDir.resolve("block_palette.nbt"));
            var oldItems = loadItemNames(snapshotDir.resolve("items.json"));

            if (epoch.emitBlocks()) {
                var blockDelta = generateBlockDelta(latestStates, oldStates, latestBlockVersion, fallbacks);
                Path blockFile = blocksDir.resolve(epoch.name() + ".bin.gz");
                writeBlockDelta(blockFile, blockDelta);
                log.info(
                        "Generated {} ({}): {} delta entries ({} bytes)",
                        blockFile, epoch.snapshot(), blockDelta.size(), Files.size(blockFile)
                );
            }

            if (epoch.emitItems()) {
                var itemMapping = generateItemMapping(latestItems, oldItems, latestItemVersion, fallbacks);
                Path itemFile = itemsDir.resolve(epoch.name() + ".json");
                writeItemMapping(itemFile, itemMapping);
                log.info(
                        "Generated {} ({}): {} renamed, {} fallbacks ({} bytes)",
                        itemFile, epoch.snapshot(), itemMapping.renamed().size(), itemMapping.fallbacks().size(), Files.size(itemFile)
                );
            }
        }
    }

    /**
     * Computes a sorted map of {@code serverHash -> clientHash} for every state
     * in {@code latestStates} whose hash differs from {@code oldStates}. All
     * emitted target hashes are verified to belong to {@code oldStates} before
     * returning, throwing {@code IllegalStateException} if any state cannot
     * resolve to a valid target hash.
     *
     * <p>
     * Resolution runs five ordered stages: exact hash identity, direct
     * {@code BlockStateUpdaters} inverse lookup, constant-default property
     * projection, closest-attribute matching for expanded property domains, and
     * cascading fallback resolution for newly introduced block types.
     */
    static NavigableMap<Integer, Integer> generateBlockDelta(
            List<NbtMap> latestStates,
            List<NbtMap> oldStates,
            int latestBlockVersion,
            FallbackRules fallbacks
    ) {
        var oldHashes = new HashSet<Integer>(oldStates.size() * 2);
        var oldDefaultHashByName = new HashMap<String, Integer>();
        var upgradedToOld = new HashMap<Integer, Integer>(oldStates.size() * 2);
        var upgradedByName = new HashMap<String, List<UpgradedEntry>>();

        for (NbtMap oldNbt : oldStates) {
            NbtMap oldCanon = canonical(oldNbt);
            int oldHash = hashState(oldCanon);
            oldHashes.add(oldHash);
            oldDefaultHashByName.putIfAbsent(oldCanon.getString("name"), oldHash);

            NbtMap upgraded = BlockStateUpdaters.updateBlockState(oldNbt, latestBlockVersion);
            NbtMap upCanon = canonical(upgraded);
            int upHash = hashState(upCanon);
            upgradedToOld.putIfAbsent(upHash, oldHash);
            upgradedByName
                    .computeIfAbsent(upCanon.getString("name"), k -> new ArrayList<>())
                    .add(new UpgradedEntry(upCanon, oldHash));
        }

        // Precompute properties that take a single constant value across all
        // upgraded states of each block (typically newly added connection/corner properties).
        var constantPropsByName = computeConstantProperties(upgradedByName);
        var delta = new TreeMap<Integer, Integer>();

        for (NbtMap latestNbt : latestStates) {
            NbtMap canon = canonical(latestNbt);
            int serverHash = hashState(canon);

            if (oldHashes.contains(serverHash)) {
                continue;
            }

            Integer clientHash = resolveBlockClientHash(
                    canon,
                    serverHash,
                    upgradedToOld,
                    upgradedByName,
                    constantPropsByName,
                    oldDefaultHashByName,
                    fallbacks
            );
            if (clientHash == null || !oldHashes.contains(clientHash)) {
                throw new IllegalStateException(
                        "Failed to resolve valid client hash for block state " + canon + " -> " + clientHash
                );
            }
            if (clientHash != serverHash) {
                delta.put(serverHash, clientHash);
            }
        }

        return delta;
    }

    /**
     * Resolves a single canonical server block state to a valid client hash in
     * the target palette. It checks direct {@code BlockStateUpdaters} matches,
     * constant-property projection, closest-attribute matching, and cascading
     * fallback rules in order, returning {@code null} only if no fallback
     * exists in {@code oldDefaultHashByName}.
     */
    private static Integer resolveBlockClientHash(
            NbtMap canon,
            int serverHash,
            Map<Integer, Integer> upgradedToOld,
            Map<String, List<UpgradedEntry>> upgradedByName,
            Map<String, Map<String, Object>> constantPropsByName,
            Map<String, Integer> oldDefaultHashByName,
            FallbackRules fallbacks
    ) {
        Integer direct = upgradedToOld.get(serverHash);
        if (direct != null) {
            return direct;
        }

        String name = canon.getString("name");
        var upgradedList = upgradedByName.get(name);
        if (upgradedList != null && !upgradedList.isEmpty()) {
            var constants = constantPropsByName.get(name);
            if (constants != null && !constants.isEmpty()) {
                Integer projected = projectConstantProperties(canon, constants, upgradedToOld);
                if (projected != null) {
                    return projected;
                }
            }
            // Fall back to the closest attribute match when an existing block's
            // property value domain expanded (for example, creaking_heart_state).
            return selectClosestAttributeMatch(canon, upgradedList);
        }

        String fallbackBlock = fallbacks.resolveBlock(name, candidate ->
                upgradedByName.containsKey(candidate) || oldDefaultHashByName.containsKey(candidate)
        );
        var fallbackUpgraded = upgradedByName.get(fallbackBlock);
        if (fallbackUpgraded != null && !fallbackUpgraded.isEmpty()) {
            return selectClosestAttributeMatch(canon, fallbackUpgraded);
        }
        return oldDefaultHashByName.get(fallbackBlock);
    }

    /**
     * Projects constant-default properties on {@code canon} to their unique
     * values observed in {@code upgradedToOld}. This helper returns the matched
     * legacy hash when at least one property changes and hits the upgraded
     * palette, or {@code null} when no property changed or the projected state
     * is absent.
     */
    private static Integer projectConstantProperties(
            NbtMap canon,
            Map<String, Object> constants,
            Map<Integer, Integer> upgradedToOld
    ) {
        var states = new TreeMap<String, Object>(canon.getCompound("states"));
        boolean changed = false;
        for (var entry : constants.entrySet()) {
            if (states.containsKey(entry.getKey()) && !Objects.equals(states.get(entry.getKey()), entry.getValue())) {
                states.put(entry.getKey(), entry.getValue());
                changed = true;
            }
        }
        if (!changed) {
            return null;
        }
        var projected = NbtMap.builder()
                .putString("name", canon.getString("name"))
                .putCompound("states", NbtMap.fromMap(states))
                .build();
        return upgradedToOld.get(hashState(projected));
    }

    /**
     * Returns the legacy hash of the entry in {@code candidates} sharing the
     * largest number of identical property name/value pairs with {@code canon}.
     * Callers must supply a non-empty {@code candidates} list; ties keep the
     * earliest palette entry so selection remains deterministic across runs.
     */
    private static int selectClosestAttributeMatch(NbtMap canon, List<UpgradedEntry> candidates) {
        var targetStates = canon.getCompound("states");
        UpgradedEntry best = candidates.getFirst();
        int bestScore = -1;
        for (var candidate : candidates) {
            var candidateStates = candidate.upgradedCanon().getCompound("states");
            int score = 0;
            for (var entry : targetStates.entrySet()) {
                if (Objects.equals(candidateStates.get(entry.getKey()), entry.getValue())) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best.oldHash();
    }

    /**
     * Finds properties that hold a single constant value across all upgraded
     * legacy states of each block type.
     */
    private static Map<String, Map<String, Object>> computeConstantProperties(
            Map<String, List<UpgradedEntry>> upgradedByName
    ) {
        var result = new HashMap<String, Map<String, Object>>();
        for (var entry : upgradedByName.entrySet()) {
            var list = entry.getValue();
            if (list.isEmpty()) {
                continue;
            }
            var firstStates = list.getFirst().upgradedCanon().getCompound("states");
            var constants = new HashMap<String, Object>();
            for (var prop : firstStates.entrySet()) {
                boolean allEqual = true;
                for (int i = 1; i < list.size(); i++) {
                    if (!Objects.equals(list.get(i).upgradedCanon().getCompound("states").get(prop.getKey()), prop.getValue())) {
                        allEqual = false;
                        break;
                    }
                }
                if (allEqual) {
                    constants.put(prop.getKey(), prop.getValue());
                }
            }
            if (!constants.isEmpty()) {
                result.put(entry.getKey(), constants);
            }
        }
        return result;
    }

    /**
     * Computes deterministic item rename and fallback maps between
     * {@code latestItems} and {@code oldItems} using {@code ItemStateUpdaters}
     * and {@code fallbacks}. Every emitted rename target must exist in
     * {@code oldItems}, and every fallback target must exist in both
     * {@code latestItems} and (directly or via rename) {@code oldItems}, or
     * generation fails with {@code IllegalStateException}.
     *
     * <p>
     * Historical identifiers are sorted with canonical names ahead of legacy
     * {@code minecraft:item.*} aliases so inverse rename detection prefers the
     * primary client name. Fallback targets are stored in the latest server
     * namespace so runtime lookups resolve directly against
     * {@code Registries.ITEMS} while inheriting legacy renames automatically.
     */
    static GeneratedItemMapping generateItemMapping(
            Set<String> latestItems,
            Set<String> oldItems,
            int latestItemVersion,
            FallbackRules fallbacks
    ) {
        var upgradedToOld = new HashMap<String, String>();
        // Process canonical item names before legacy "minecraft:item.*" aliases
        // so renames resolve to the primary client item identifier.
        var sortedOldItems = new ArrayList<>(oldItems);
        sortedOldItems.sort(Comparator
                .comparing((String name) -> name.startsWith("minecraft:item."))
                .thenComparing(Comparator.naturalOrder()));

        for (String oldItem : sortedOldItems) {
            var nbt = NbtMap.builder()
                    .putString("Name", oldItem)
                    .putShort("Damage", (short) 0)
                    .build();
            var upgraded = ItemStateUpdaters.updateItemState(nbt, latestItemVersion);
            String upgradedName = upgraded.getString("Name");
            if (!upgradedName.equals(oldItem)) {
                upgradedToOld.putIfAbsent(upgradedName, oldItem);
            }
        }

        var renamed = new TreeMap<String, String>();
        var fallbackMap = new TreeMap<String, String>();

        for (String latestItem : new TreeSet<>(latestItems)) {
            if (oldItems.contains(latestItem)) {
                continue;
            }
            String renamedOld = upgradedToOld.get(latestItem);
            if (renamedOld != null && oldItems.contains(renamedOld)) {
                renamed.put(latestItem, renamedOld);
                continue;
            }
            // Resolve fallback target in the latest namespace first (so items
            // like copper_chain -> iron_chain inherit iron_chain -> chain automatically).
            String fallback = fallbacks.resolveItem(latestItem, candidate ->
                    oldItems.contains(candidate) || upgradedToOld.containsKey(candidate)
            );
            String clientTarget = oldItems.contains(fallback) ? fallback : upgradedToOld.get(fallback);
            if (clientTarget == null || !oldItems.contains(clientTarget)) {
                throw new IllegalStateException(
                        "Resolved invalid item fallback for " + latestItem + ": " + fallback + " -> " + clientTarget
                );
            }
            // Store the latest-namespace fallback identifier so runtime lookup
            // resolves directly to Registries.ITEMS even when that fallback is
            // itself renamed on older protocols (e.g. iron_chain -> chain).
            String serverFallbackKey = latestItems.contains(fallback) ? fallback : clientTarget;
            if (!latestItems.contains(serverFallbackKey)) {
                throw new IllegalStateException(
                        "Resolved fallback " + serverFallbackKey + " for " + latestItem + " is absent from latest items"
                );
            }
            fallbackMap.put(latestItem, serverFallbackKey);
        }

        return new GeneratedItemMapping(renamed, fallbackMap);
    }

    /**
     * Writes a GZIP-compressed binary block hash delta table matching
     * {@link ProtocolMappingLoader}'s {@code ALBM} v1 format.
     */
    static void writeBlockDelta(Path path, NavigableMap<Integer, Integer> delta) throws IOException {
        try (var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(path))))) {
            out.writeInt(ProtocolMappingLoader.BLOCK_MAPPING_MAGIC);
            out.writeShort(ProtocolMappingLoader.BLOCK_MAPPING_VERSION);
            out.writeInt(delta.size());
            for (var entry : delta.entrySet()) {
                out.writeInt(entry.getKey());
                out.writeInt(entry.getValue());
            }
        }
    }

    /**
     * Writes an item rename and fallback mapping JSON document with sorted keys
     * for deterministic diffs.
     */
    static void writeItemMapping(Path path, GeneratedItemMapping mapping) throws IOException {
        var root = new JsonObject();
        var renamedObj = new JsonObject();
        mapping.renamed().forEach(renamedObj::addProperty);
        root.add("renamed", renamedObj);

        var fallbacksObj = new JsonObject();
        mapping.fallbacks().forEach(fallbacksObj::addProperty);
        root.add("fallbacks", fallbacksObj);

        try (var writer = new OutputStreamWriter(Files.newOutputStream(path), StandardCharsets.UTF_8)) {
            GSON.toJson(root, writer);
            writer.write('\n');
        }
    }

    /**
     * Loads the list of block-state NBT compounds from a GZIP-compressed
     * {@code block_palette.nbt} file.
     */
    static List<NbtMap> loadPalette(Path path) throws IOException {
        try (var in = NbtUtils.createGZIPReader(new BufferedInputStream(Files.newInputStream(path)))) {
            var root = (NbtMap) in.readTag();
            return root.getList("blocks", NbtType.COMPOUND);
        }
    }

    /**
     * Loads all vanilla item identifiers from a BedrockData {@code items.json}
     * object file.
     */
    static Set<String> loadItemNames(Path path) throws IOException {
        try (var reader = new InputStreamReader(Files.newInputStream(path), StandardCharsets.UTF_8)) {
            var obj = JsonParser.parseReader(reader).getAsJsonObject();
            return new LinkedHashSet<>(obj.keySet());
        }
    }

    /**
     * Normalizes a block-state NBT compound to contain only {@code name} and
     * lexicographically sorted {@code states}, matching runtime state hashing.
     */
    static NbtMap canonical(NbtMap nbt) {
        var sortedStates = new TreeMap<String, Object>(nbt.getCompound("states"));
        return NbtMap.builder()
                .putString("name", nbt.getString("name"))
                .putCompound("states", NbtMap.fromMap(sortedStates))
                .build();
    }

    /**
     * Computes the Bedrock 32-bit FNV-1a runtime block-state hash for a
     * canonical block-state compound, returning {@code -2} for
     * {@code minecraft:unknown}.
     */
    static int hashState(NbtMap canon) {
        if (UNKNOWN_BLOCK_NAME.equals(canon.getString("name"))) {
            return -2;
        }
        return HashUtils.fnv1a_32_nbt(canon);
    }

    /**
     * {@code EpochSpec} pairs a protocol epoch name with its source
     * {@code BedrockData} snapshot directory and output flags.
     *
     * @param name epoch identifier used in generated file names
     * @param snapshot relative snapshot folder inside {@code BedrockData}
     * @param emitBlocks whether to emit {@code blocks/<name>.bin.gz}
     * @param emitItems whether to emit {@code items/<name>.json}
     */
    private record EpochSpec(String name, String snapshot, boolean emitBlocks, boolean emitItems) {}

    /**
     * {@code UpgradedEntry} retains an upgraded canonical block state alongside
     * its originating legacy client block-state hash.
     *
     * @param upgradedCanon upgraded canonical block state compound
     * @param oldHash legacy block-state hash in the target client palette
     */
    private record UpgradedEntry(NbtMap upgradedCanon, int oldHash) {}

    /**
     * {@code GeneratedItemMapping} holds deterministic sorted item rename and
     * fallback maps for one protocol epoch.
     *
     * @param renamed map of latest item identifier to legacy client identifier
     * @param fallbacks map of unsupported latest item identifier to server fallback identifier
     */
    record GeneratedItemMapping(NavigableMap<String, String> renamed, NavigableMap<String, String> fallbacks) {}

    /**
     * {@code PatternRule} rewrites a matching identifier prefix or suffix to
     * produce the next cascading fallback candidate.
     *
     * @param prefix optional required prefix match
     * @param replacePrefix optional replacement prefix when {@code prefix} matches
     * @param suffix optional required suffix match
     * @param replaceSuffix optional replacement suffix when {@code suffix} matches
     * @param target optional fixed replacement identifier
     */
    record PatternRule(String prefix, String replacePrefix, String suffix, String replaceSuffix, String target) {
        /**
         * Validates that a rewrite rule does not specify conflicting prefix and
         * suffix replacements simultaneously. Ambiguous rules fail fast with
         * {@code IllegalArgumentException} instead of silently ignoring one
         * replacement during generation.
         */
        PatternRule {
            if (replacePrefix != null && replaceSuffix != null) {
                throw new IllegalArgumentException(
                        "PatternRule cannot set both replacePrefix and replaceSuffix: " + prefix + " / " + suffix
                );
            }
        }

        /**
         * Applies this rewrite rule to {@code id}, returning the rewritten
         * identifier when all configured matchers succeed. Returns {@code null}
         * when the rule does not match, has no replacement action, or produces
         * an unchanged identifier.
         */
        String apply(String id) {
            if (prefix != null && !id.startsWith(prefix)) {
                return null;
            }
            if (suffix != null && !id.endsWith(suffix)) {
                return null;
            }
            String rewritten;
            if (target != null) {
                rewritten = target;
            } else if (prefix != null && replacePrefix != null) {
                rewritten = replacePrefix + id.substring(prefix.length());
            } else if (suffix != null && replaceSuffix != null) {
                rewritten = id.substring(0, id.length() - suffix.length()) + replaceSuffix;
            } else {
                return null;
            }
            return rewritten.equals(id) ? null : rewritten;
        }
    }

    /**
     * {@code FallbackRules} resolves newly introduced block and item identifiers
     * through ordered explicit overrides and prefix/suffix patterns until a
     * candidate exists in the target version, falling back to configured default
     * identifiers.
     *
     * @param defaultBlockFallback last-resort vanilla block identifier
     * @param defaultItemFallback last-resort vanilla item identifier
     * @param blockPatterns ordered block identifier rewrite patterns
     * @param blockFallbacks explicit block fallback table
     * @param itemPatterns ordered item identifier rewrite patterns
     * @param itemFallbacks explicit item fallback table
     */
    record FallbackRules(
            String defaultBlockFallback,
            String defaultItemFallback,
            List<PatternRule> blockPatterns,
            Map<String, String> blockFallbacks,
            List<PatternRule> itemPatterns,
            Map<String, String> itemFallbacks
    ) {
        /**
         * Parses cascading block and item fallback rules from
         * {@code downgrade_fallbacks.json} into an immutable rule bundle.
         */
        static FallbackRules load(Path path) throws IOException {
            try (var reader = new InputStreamReader(Files.newInputStream(path), StandardCharsets.UTF_8)) {
                var root = JsonParser.parseReader(reader).getAsJsonObject();
                return new FallbackRules(
                        root.get("defaultBlockFallback").getAsString(),
                        root.get("defaultItemFallback").getAsString(),
                        parsePatterns(root.getAsJsonArray("blockPatterns")),
                        parseStringMap(root.getAsJsonObject("blockFallbacks")),
                        parsePatterns(root.getAsJsonArray("itemPatterns")),
                        parseStringMap(root.getAsJsonObject("itemFallbacks"))
                );
            }
        }

        /**
         * Resolves {@code blockName} through explicit block fallbacks and block
         * rewrite patterns until {@code exists} accepts a candidate. Traversal
         * stops at {@code MAX_FALLBACK_DEPTH} and returns
         * {@code defaultBlockFallback} when no rule yields an accepted target.
         */
        String resolveBlock(String blockName, java.util.function.Predicate<String> exists) {
            String current = blockName;
            // Cap cascading fallback steps so accidental rule cycles terminate
            // cleanly and fall back to defaultBlockFallback instead of looping.
            for (int depth = 0; depth < MAX_FALLBACK_DEPTH; depth++) {
                String next = nextBlockCandidate(current);
                if (next == null) {
                    break;
                }
                if (exists.test(next)) {
                    return next;
                }
                current = next;
            }
            return defaultBlockFallback;
        }

        /**
         * Resolves {@code itemName} through item fallbacks, item patterns, and
         * block rules until {@code exists} accepts a candidate. Traversal stops
         * at {@code MAX_FALLBACK_DEPTH} and returns {@code defaultItemFallback}
         * when no rule yields an accepted target.
         */
        String resolveItem(String itemName, java.util.function.Predicate<String> exists) {
            String current = itemName;
            // Cap cascading fallback steps so accidental rule cycles terminate
            // cleanly and fall back to defaultItemFallback instead of looping.
            for (int depth = 0; depth < MAX_FALLBACK_DEPTH; depth++) {
                String next = nextItemCandidate(current);
                if (next == null) {
                    break;
                }
                if (exists.test(next)) {
                    return next;
                }
                current = next;
            }
            return defaultItemFallback;
        }

        /**
         * Returns the next fallback candidate for a block identifier, checking
         * explicit entries before ordered pattern rules.
         */
        private String nextBlockCandidate(String id) {
            String explicit = blockFallbacks.get(id);
            if (explicit != null) {
                return explicit;
            }
            for (var pattern : blockPatterns) {
                String candidate = pattern.apply(id);
                if (candidate != null) {
                    return candidate;
                }
            }
            return null;
        }

        /**
         * Returns the next fallback candidate for an item identifier, checking
         * item-specific rules first and then falling back to block rules for
         * block items.
         */
        private String nextItemCandidate(String id) {
            String explicit = itemFallbacks.get(id);
            if (explicit != null) {
                return explicit;
            }
            for (var pattern : itemPatterns) {
                String candidate = pattern.apply(id);
                if (candidate != null) {
                    return candidate;
                }
            }
            return nextBlockCandidate(id);
        }

        /**
         * Parses an array of JSON pattern objects into {@link PatternRule}
         * instances in declaration order.
         */
        private static List<PatternRule> parsePatterns(com.google.gson.JsonArray array) {
            var list = new ArrayList<PatternRule>(array.size());
            for (JsonElement element : array) {
                var obj = element.getAsJsonObject();
                list.add(new PatternRule(
                        optionalString(obj, "prefix"),
                        optionalString(obj, "replacePrefix"),
                        optionalString(obj, "suffix"),
                        optionalString(obj, "replaceSuffix"),
                        optionalString(obj, "target")
                ));
            }
            return List.copyOf(list);
        }

        /**
         * Parses a flat JSON string-to-string object into an unmodifiable map.
         */
        private static Map<String, String> parseStringMap(JsonObject obj) {
            var map = new LinkedHashMap<String, String>(obj.size());
            for (var entry : obj.entrySet()) {
                map.put(entry.getKey(), entry.getValue().getAsString());
            }
            return Collections.unmodifiableMap(map);
        }

        /**
         * Returns the string member {@code key} from {@code obj} when present.
         * Absent members and explicit JSON null values return {@code null} so
         * callers treat omitted optional fields uniformly.
         */
        private static String optionalString(JsonObject obj, String key) {
            return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : null;
        }
    }
}
