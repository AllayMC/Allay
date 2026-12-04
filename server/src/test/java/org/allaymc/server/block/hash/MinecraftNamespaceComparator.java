package org.allaymc.server.block.hash;

import lombok.extern.slf4j.Slf4j;
import org.allaymc.api.utils.hash.HashUtils;
import org.allaymc.testutils.AllayTestExtension;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * {@code MinecraftNamespaceComparator} supplies lexical and FNV ordering helpers
 * for block-identifier experiments.
 *
 * @author daoge_cmd
 */
@ExtendWith(AllayTestExtension.class)
@Slf4j
public class MinecraftNamespaceComparator {
    /**
     * Compares namespaced identifiers by descending path, then descending
     * namespace. Both inputs must contain a colon; the namespace extraction can
     * throw when a path tie reaches an identifier without one.
     */
    public static int compare(String idA, String idB) {
        String childIdA = idA.substring(idA.indexOf(":") + 1);
        String childIdB = idB.substring(idB.indexOf(":") + 1);

        int childIdComparsion = childIdB.compareTo(childIdA);
        if (childIdComparsion != 0) {
            return childIdComparsion;
        }

        String namespaceA = idA.substring(0, idA.indexOf(":"));
        String namespaceB = idB.substring(0, idB.indexOf(":"));
        return namespaceB.compareTo(namespaceA);
    }

    // https://gist.github.com/SupremeMortal/5e09c8b0eb6b3a30439b317b875bc29c
    // Thank you Supreme
    /**
     * Compares the unsigned FNV-1 hashes of both identifiers' UTF-8 bytes. Equal
     * hashes compare equally even when the original identifiers differ, because
     * this helper does not apply a secondary lexical comparison.
     */
    public static int compareFNV(String idA, String idB) {
        long hash1 = HashUtils.fnv1_64(idA);
        long hash2 = HashUtils.fnv1_64(idB);
        return Long.compareUnsigned(hash1, hash2);
    }
}
