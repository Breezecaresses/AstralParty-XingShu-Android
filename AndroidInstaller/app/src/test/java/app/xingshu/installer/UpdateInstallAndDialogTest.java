package app.xingshu.installer;

import org.junit.Test;
import static org.junit.Assert.*;

public class UpdateInstallAndDialogTest {
    @Test
    public void updateApkProviderAcceptsReadOnlyModesAndRejectsWrites() {
        assertTrue(UpdateApkProvider.isAllowedReadMode("r"));
        assertTrue(UpdateApkProvider.isAllowedReadMode("rt"));
        assertTrue(UpdateApkProvider.isAllowedReadMode("R"));
        assertFalse(UpdateApkProvider.isAllowedReadMode("w"));
        assertFalse(UpdateApkProvider.isAllowedReadMode("rw"));
        assertFalse(UpdateApkProvider.isAllowedReadMode("wa"));
        assertFalse(UpdateApkProvider.isAllowedReadMode("rwt"));
        assertFalse(UpdateApkProvider.isAllowedReadMode(""));
        assertFalse(UpdateApkProvider.isAllowedReadMode(null));
    }

    @Test
    public void formatUpdateNotesCleansMarkdownAndPreservesContent() {
        String raw = "# 星枢 v0.4.2\n\n> 适配 `3.3.0`\n\n### 1. 修复弹窗\n- **可滚动**：不再遮挡按钮\n- **OPPO 适配**：改用 PackageInstaller 会话";
        String formatted = XingShuMobileAppKt.formatUpdateNotesForDisplay(raw);
        assertFalse(formatted.contains("##"));
        assertFalse(formatted.contains("**"));
        assertFalse(formatted.contains("`"));
        assertTrue(formatted.contains("星枢 v0.4.2"));
        assertTrue(formatted.contains("• 可滚动：不再遮挡按钮"));
        assertTrue(formatted.contains("• OPPO 适配：改用 PackageInstaller 会话"));
    }
}
