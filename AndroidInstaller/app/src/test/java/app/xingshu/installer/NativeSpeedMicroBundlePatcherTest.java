package app.xingshu.installer;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class NativeSpeedMicroBundlePatcherTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void lz4RoundTripCoversEdgeAndMixedBlocks() throws Exception {
        byte[][] samples = new byte[][] {
            new byte[0],
            new byte[] { 42 },
            "HelloSpeedMicro".getBytes(StandardCharsets.UTF_8),
            buildRepetitive(4096),
            buildRepetitive(65536),
            buildRandom(32768, 20261207L),
            buildMixed(196608, 777123L),
        };
        for (byte[] sample : samples) {
            byte[] compressed = NativeSpeedMicroBundlePatcher.lz4CompressBlock(sample, 0, sample.length);
            byte[] restored = NativeSpeedMicroBundlePatcher.lz4DecompressBlock(compressed, 0, compressed.length, sample.length);
            assertArrayEquals("LZ4 round-trip mismatch for size=" + sample.length, sample, restored);
        }
    }

    @Test
    public void catalogVersionComparisonHandlesFutureOfficialUpdates() {
        assertEquals("3.3.0", NativeSpeedMicroBundlePatcher.extractCatalogVersion("catalog_3.3.0.json"));
        assertEquals("3.10.2", NativeSpeedMicroBundlePatcher.extractCatalogVersion("catalog_3.10.2.json"));
        assertEquals("", NativeSpeedMicroBundlePatcher.extractCatalogVersion("settings.json"));

        assertTrue(NativeSpeedMicroBundlePatcher.compareCatalogVersion("3.3.1", "3.3.0") > 0);
        assertTrue(NativeSpeedMicroBundlePatcher.compareCatalogVersion("3.10.0", "3.4.9") > 0);
        assertTrue(NativeSpeedMicroBundlePatcher.compareCatalogVersion("4.0.0", "3.99.99") > 0);
        assertEquals(0, NativeSpeedMicroBundlePatcher.compareCatalogVersion("3.3.0", "3.3.0"));
        assertTrue(NativeSpeedMicroBundlePatcher.compareCatalogVersion("3.3.0", "3.3.1") < 0);
    }

    @Test
    public void invalidInputsFailSafelyWithoutThrowingUnhandledErrors() throws Exception {
        assertEquals(DotNetSpeedBootstrapPatcher.STATE_VANILLA, DotNetSpeedBootstrapPatcher.inspect(null));
        assertEquals(DotNetSpeedBootstrapPatcher.STATE_VANILLA, DotNetSpeedBootstrapPatcher.inspect(new byte[16]));
        boolean threw = false;
        try {
            DotNetSpeedBootstrapPatcher.patch(new byte[16]);
        } catch (java.io.IOException expected) {
            threw = true;
        }
        assertTrue("Expected IOException when patching invalid PE bytes", threw);

        File fake = tmp.newFile("bad.__data");
        try (FileOutputStream out = new FileOutputStream(fake)) {
            out.write("not a unityfs bundle".getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(NativeSpeedMicroBundlePatcher.BUNDLE_MISSING, NativeSpeedMicroBundlePatcher.inspectBundleFile(fake));
        assertEquals(NativeSpeedMicroBundlePatcher.BUNDLE_MISSING, NativeSpeedMicroBundlePatcher.inspectBundleFile(new File(tmp.getRoot(), "missing.__data")));
        assertNull(NativeSpeedMicroBundlePatcher.locateActiveAssemblyBundle(tmp.newFolder("empty_files")));
    }

    @Test
    public void speedMicroPayloadMetadataAndBackupRootAreValid() throws Exception {
        assertTrue(PayloadSpec.SPEED_MICRO_SHA256.matches("[a-f0-9]{64}"));
        assertTrue(PayloadSpec.SPEED_MICRO_SIZE >= 2048L && PayloadSpec.SPEED_MICRO_SIZE <= 256L * 1024L);
        File root = GamePackageCatalog.speedMicroRoot("com.feimo.astralparty");
        assertEquals("/data/local/tmp/xingshu-installer/com.feimo.astralparty/speed-micro", root.getPath().replace('\\', '/'));
    }

    private static byte[] buildRepetitive(int size) {
        byte[] out = new byte[size];
        byte[] pattern = "AstralParty.Runtime.dll::Core.GameManager::GameStart\0".getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < size; i++) {
            out[i] = pattern[i % pattern.length];
        }
        return out;
    }

    private static byte[] buildRandom(int size, long seed) {
        byte[] out = new byte[size];
        new Random(seed).nextBytes(out);
        return out;
    }

    private static byte[] buildMixed(int size, long seed) {
        byte[] out = new byte[size];
        Random rng = new Random(seed);
        int pos = 0;
        while (pos < size) {
            int run = Math.min(size - pos, 64 + rng.nextInt(512));
            if (rng.nextBoolean()) {
                byte v = (byte) rng.nextInt(256);
                for (int i = 0; i < run; i++) out[pos + i] = (byte) (v + (i & 3));
            } else {
                for (int i = 0; i < run; i++) out[pos + i] = (byte) rng.nextInt(256);
            }
            pos += run;
        }
        return out;
    }
}
