package app.xingshu.installer;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class ManualCoreBundleValidationTest {
    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void acceptsValidUnityFsHeaderAtValidSize() throws Exception {
        File valid = temp.newFile("candidate.__data");
        try (FileOutputStream out = new FileOutputStream(valid)) {
            out.write("UnityFS\0".getBytes(StandardCharsets.US_ASCII));
            out.write(new byte[600 * 1024]);
        }
        InstallerEngine.validateManualUnityFsHeader(valid);
    }

    @Test
    public void rejectsTooSmallAndNonUnityFsFiles() throws Exception {
        File tiny = temp.newFile("tiny.__data");
        try (FileOutputStream out = new FileOutputStream(tiny)) {
            out.write("UnityFS\0".getBytes(StandardCharsets.US_ASCII));
            out.write(new byte[1024]);
        }
        try {
            InstallerEngine.validateManualUnityFsHeader(tiny);
            Assert.fail("Expected small file to be rejected");
        } catch (IOException expected) {
            Assert.assertTrue(expected.getMessage().contains("体积"));
        }

        File zipFile = temp.newFile("wrong.zip");
        try (FileOutputStream out = new FileOutputStream(zipFile)) {
            out.write(new byte[] { 'P', 'K', 3, 4, 0, 0, 0, 0 });
            out.write(new byte[600 * 1024]);
        }
        try {
            InstallerEngine.validateManualUnityFsHeader(zipFile);
            Assert.fail("Expected non-UnityFS file to be rejected");
        } catch (IOException expected) {
            Assert.assertTrue(expected.getMessage().contains("UnityFS"));
        }
    }
}
