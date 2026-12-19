package app.xingshu.installer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RunningProcessDetectionTest {
    private static final String PKG = "com.feimo.astralparty";

    @Test
    public void localInstallerMainArgsNeverTriggerFalsePositive() {
        String psOut = ""
            + "USER           PID  PPID        VSZ    RSS WCHAN            ADDR S NAME\n"
            + "shell        20100 20050      14000   3200 0                   0 S sh\n"
            + "shell        20101 20100    2145600  68000 0                   0 R app_process64\n"
            + "u0_a312      18900   987   14200000 120000 0                   0 S app.xingshu.installer\n";
        String psArgs = ""
            + "  PID ARGS\n"
            + "20100 /system/bin/sh -c CLASSPATH=/data/local/tmp/xingshu-phone/current/installer.apk app_process /system/bin app.xingshu.installer.LocalInstallerMain inspect com.feimo.astralparty\n"
            + "20101 app_process /system/bin app.xingshu.installer.LocalInstallerMain inspect com.feimo.astralparty\n"
            + "20102 /system/bin/dumpsys package com.feimo.astralparty\n"
            + "20103 /system/bin/pidof com.feimo.astralparty\n"
            + "18900 app.xingshu.installer\n";

        assertFalse(InstallerEngine.isPackageRunning(psOut, psArgs, "", PKG, 20101));
        // Even if selfPid is unknown (-1), argv[0] check alone must never match LocalInstallerMain or sh.
        assertFalse(InstallerEngine.isPackageRunning(psOut, psArgs, "", PKG, -1));
    }

    @Test
    public void standardPsWithFullCommandLineNeverMatchesArgs() {
        String psOut = ""
            + "USER           PID  PPID        VSZ    RSS WCHAN            ADDR S CMD\n"
            + "shell        20100 20050      14000   3200 0                   0 S sh -c LocalInstallerMain inspect com.feimo.astralparty\n"
            + "shell        20101 20100    2145600  68000 0                   0 R app_process /system/bin app.xingshu.installer.LocalInstallerMain apply com.feimo.astralparty\n";

        assertFalse(InstallerEngine.isPackageRunning(psOut, "", "", PKG, -1));
    }

    @Test
    public void detectsRunningGameInStandardPsAndTruncatedAndroid17PsArgs() {
        String standardPs = ""
            + "USER           PID  PPID        VSZ    RSS WCHAN            ADDR S NAME\n"
            + "u0_a355      24510   987   18200000 940000 0                   0 S com.feimo.astralparty\n";
        assertTrue(InstallerEngine.isPackageRunning(standardPs, "", "", PKG, 20101));

        String truncatedPs = ""
            + "USER           PID  PPID        VSZ    RSS WCHAN            ADDR S NAME\n"
            + "u0_a355      24510   987   18200000 940000 0                   0 S com.feimo.astra\n";
        String fullPsArgs = ""
            + "  PID ARGS\n"
            + "24510 com.feimo.astralparty\n"
            + "20101 app_process /system/bin app.xingshu.installer.LocalInstallerMain inspect com.feimo.astralparty\n";
        assertTrue(InstallerEngine.isPackageRunning(truncatedPs, fullPsArgs, "", PKG, 20101));

        // Subprocess (e.g. :unity or :push) also matches exact pkg + ':'.
        String subProcArgs = "  PID ARGS\n24511 com.feimo.astralparty:push\n";
        assertTrue(InstallerEngine.isPackageRunning(truncatedPs, subProcArgs, "", PKG, 20101));

        // Plain -o ARGS (without PID column) also works.
        String argsOnly = "ARGS\ncom.feimo.astralparty\n";
        assertTrue(InstallerEngine.isPackageRunning(truncatedPs, argsOnly, "", PKG, 20101));

        // pidof fallback works while ignoring selfPid.
        assertTrue(InstallerEngine.isPackageRunning(truncatedPs, "", "24510", PKG, 20101));
        assertFalse(InstallerEngine.isPackageRunning(truncatedPs, "", "20101", PKG, 20101));
    }

    @Test
    public void siblingPackageWithSamePrefixDoesNotMatch() {
        String psOut = ""
            + "USER           PID  PPID        VSZ    RSS WCHAN            ADDR S NAME\n"
            + "u0_a360      25001   987   18200000 940000 0                   0 S com.feimo.astralparty.bilibili\n";
        String psArgs = "  PID ARGS\n25001 com.feimo.astralparty.bilibili\n";

        assertFalse(InstallerEngine.isPackageRunning(psOut, psArgs, "", PKG, 20101));
        assertTrue(InstallerEngine.isPackageRunning(psOut, psArgs, "", "com.feimo.astralparty.bilibili", 20101));
    }
}
