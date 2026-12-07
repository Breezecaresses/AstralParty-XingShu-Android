package app.xingshu.installer;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

public class NativeAntiCensorCodecTest {
    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    // Real 55-byte bootstrap.apc payload captured from official 3.3.0 client (censored: byte[5]=0x01)
    private static final byte[] REAL_APC_CENSORED = new byte[] {
            0x41, 0x50, 0x43, 0x46, 0x01, 0x01, 0x04, 0x00,
            0x01, 0x0C, 0x00, (byte) 0xE5, (byte) 0x90, (byte) 0x89, (byte) 0xE6, (byte) 0x98,
            (byte) 0x9F, (byte) 0xE6, (byte) 0xB4, (byte) 0xBE, (byte) 0xE5, (byte) 0xAF, (byte) 0xB9,
            0x02, 0x05, 0x00, 0x33, 0x2E, 0x33, 0x2E, 0x30,
            0x03, 0x05, 0x00, 0x31, 0x2E, 0x30, 0x2E, 0x30,
            0x04, 0x0D, 0x00, 0x57, 0x69, 0x6E, 0x64, 0x6F, 0x77, 0x73, 0x50, 0x6C, 0x61, 0x79, 0x65, 0x72
    };

    @Test
    public void parsesAndFlipsExistingMetadataWithoutCorruption() {
        Assert.assertEquals(Boolean.FALSE, NativeAntiCensorCodec.parseEnabled(REAL_APC_CENSORED));

        byte[] on = NativeAntiCensorCodec.encode(REAL_APC_CENSORED, true);
        Assert.assertEquals(REAL_APC_CENSORED.length, on.length);
        Assert.assertEquals(0x00, on[5]);
        Assert.assertEquals(Boolean.TRUE, NativeAntiCensorCodec.parseEnabled(on));

        byte[] off = NativeAntiCensorCodec.encode(on, false);
        Assert.assertArrayEquals(REAL_APC_CENSORED, off);
    }

    @Test
    public void synthesizesValidPayloadAndRejectsMalformedInput() {
        byte[] freshOn = NativeAntiCensorCodec.encode(null, true);
        Assert.assertEquals(Boolean.TRUE, NativeAntiCensorCodec.parseEnabled(freshOn));
        Assert.assertEquals(0x00, freshOn[5]);

        byte[] freshOff = NativeAntiCensorCodec.encode(null, false);
        Assert.assertEquals(Boolean.FALSE, NativeAntiCensorCodec.parseEnabled(freshOff));
        Assert.assertEquals(0x01, freshOff[5]);

        Assert.assertNull(NativeAntiCensorCodec.parseEnabled(null));
        Assert.assertNull(NativeAntiCensorCodec.parseEnabled(new byte[] { 0x41, 0x50, 0x43, 0x46 }));
        Assert.assertNull(NativeAntiCensorCodec.parseEnabled("BAD!".getBytes()));
        Assert.assertNull(NativeAntiCensorCodec.parseEnabled(new byte[] {
                0x41, 0x50, 0x43, 0x46, 0x01, 0x00, 0x00, 0x00, 0x7F
        }));
    }

    @Test
    public void applyToFileCreatesAndTogglesBootstrapApc() throws Exception {
        File apc = new File(temp.getRoot(), "Temp/bootstrap.apc");
        Assert.assertFalse(NativeAntiCensorCodec.readEnabled(apc));

        Assert.assertTrue(NativeAntiCensorCodec.applyToFile(apc, true));
        Assert.assertTrue(apc.isFile());
        Assert.assertTrue(NativeAntiCensorCodec.readEnabled(apc));

        Assert.assertFalse(NativeAntiCensorCodec.applyToFile(apc, false));
        Assert.assertTrue(apc.isFile());
        Assert.assertFalse(NativeAntiCensorCodec.readEnabled(apc));
    }
}
