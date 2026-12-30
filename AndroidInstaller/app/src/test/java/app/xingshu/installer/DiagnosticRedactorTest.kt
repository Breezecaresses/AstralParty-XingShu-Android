package app.xingshu.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same cases as the desktop launcher's rules, plus what only a phone writes. */
class DiagnosticRedactorTest {
    private fun hide(text: String) = DiagnosticRedactor().hide(text)

    private fun check(vararg cases: Pair<String, String>) = cases.forEach { (line, kept) -> assertEquals(kept, hide(line)) }

    @Test
    fun everyWayToWriteASecretIsHidden() {
        check(
            "token=abc123def, state=ok" to "token=[已遮], state=ok",
            "access_token: abc123def next" to "access_token: [已遮] next",
            """{"accessToken":"abc \"x\" 1","n":1}""" to """{"accessToken":"[已遮]","n":1}""",
            """body="{\"session_token\":\"abc1\",\"n\":1}"""" to """body="{\"session_token\":\"[已遮]\",\"n\":1}"""",
            "token=one1 token=two2 token=three3" to "token=[已遮] token=[已遮] token=[已遮]",
            "Authorization: Bearer abc.def-123" to "Authorization: [已遮]",
            "sent Bearer abcdef123456 to it" to "sent Bearer [已遮] to it",
            "Cookie: sid=1; other=2; third=3" to "Cookie: [已遮]",
            """headers {"cookie": "a=1; b=2", "accept": "x"}""" to """headers {"cookie": "[已遮]", "accept": "x"}""",
            "登录口令：hunter2" to "登录口令：[已遮]",
            "secret=Some(\"abc\")" to "secret=Some(\"[已遮]\")",
            "GET https://name:pw@example.com/a?code=zz9&version=3.3.0&key=yy8#frag=1 done" to
                "GET https://[已遮]@example.com/a?code=[已遮]&version=3.3.0&key=[已遮] done",
            "(https://example.com/open?CuUBEigwMTEyNmRlNjA5YmY5)" to "(https://example.com/open?[已遮])",
        )
        assertFalse(hide("got eyJhbGciOi.eyJzdWIiOiIx.c2lnbmF0dXJl").contains("eyJ"))
        assertFalse(hide("got Zk3fP0aQx8LmN2vB7tYw5sRd9HjC").contains("Zk3f"))
    }

    @Test
    fun aPlayerKeepsOneCodeHoweverTheLineIsWritten() {
        val r = DiagnosticRedactor()
        r.learn("RuntimeIdentity: gamePid=4321, playerId=7654321, Name='小测试', platformId=STEAM_CN")
        r.learn("玩家 7654322 (二号) 手牌清空(0张)")
        assertEquals(
            "RuntimeIdentity: gamePid=4321, playerId=玩家A, Name='玩家A', platformId=STEAM_CN",
            r.hide("RuntimeIdentity: gamePid=4321, playerId=7654321, Name='小测试', platformId=STEAM_CN"),
        )
        assertEquals("playerId=玩家A playerId=玩家B playerId=玩家A", r.hide("playerId=7654321 playerId=7654322 playerId=7654321"))
        assertEquals("""{"playerId":玩家B,"displayName":"玩家B"}""", r.hide("""{"playerId":7654322,"displayName":"\u4e8c\u53f7"}"""))
        assertEquals("RoomId-房间A RoomPlayer:玩家A,玩家B,玩家C", r.hide("RoomId-654321 RoomPlayer:7654321,7654322,98765"))
        assertEquals("玩家A 离开了，编号 玩家B", r.hide("小测试 离开了，编号 7654322"))
        assertEquals(13, r.hidden)
    }

    @Test
    fun runtimeLogLinesAreCovered() {
        val r = DiagnosticRedactor()
        assertEquals(
            "RUNTIME_IDENTITY_UPDATE received on conn=c1: playerId=玩家A, displayName=Some(\"玩家A\"), platformId=Some(\"STEAM_CN\")",
            r.hide("RUNTIME_IDENTITY_UPDATE received on conn=c1: playerId=7654321, displayName=Some(\"It's \\\"me\\\"\"), platformId=Some(\"STEAM_CN\")"),
        )
        assertEquals(
            "updated: internalRoomId=Some(房间A), spectatorCode=Some(\"观战码A\"), matchState=Playing, localPlayerId=Some(玩家A)",
            r.hide("updated: internalRoomId=Some(654321), spectatorCode=Some(\"AB12CD3\"), matchState=Playing, localPlayerId=Some(7654321)"),
        )
        assertEquals("Skipping entry skipped_player_id=玩家B room_id=房间A", r.hide("Skipping entry skipped_player_id=7654322 room_id=654321"))
        assertEquals("old=Some(玩家A) -> new=玩家B", r.hide("old=Some(7654321) -> new=7654322"))
        assertEquals("Queued replayId=回放A (mapType=3)", r.hide("Queued replayId=1797000000000001 (mapType=3)"))
        assertEquals("logged in as '玩家C' (Session: 1)", r.hide("logged in as '某人' (Session: 1)"))
        assertEquals(
            "结算截图: XingShu_Settlement_20261230_Room房间A.png",
            r.hide("结算截图: XingShu_Settlement_20261230_Room654321.png"),
        )
    }

    @Test
    fun userFoldersAreHiddenInEverySpelling() {
        check(
            """at C:\Users\张三\AppData\Local\x.log""" to """at C:\Users\<用户>\AppData\Local\x.log""",
            """at c:\users\Zhang San\AppData""" to """at c:\users\<用户>\AppData""",
            "C:/Users/张三/AppData/LocalLow" to "C:/Users/<用户>/AppData/LocalLow",
            """{"path":"C:\\Users\\张三\\AppData"}""" to """{"path":"C:\\Users\\<用户>\\AppData"}""",
            """{"path":"C:\\Users\\\u5f20\u4e09\\AppData"}""" to """{"path":"C:\\Users\\\<用户>\\AppData"}""",
            """\\?\C:\Users\张三 不存在""" to """\\?\C:\Users\<用户> 不存在""",
            """C:\Users\Public\Documents""" to """C:\Users\Public\Documents""",
            """C:\Users\Li Si\OneDrive - 幸福大学\图片\XingShu\a.png""" to """C:\Users\<用户>\OneDrive - [已遮]\图片\XingShu\a.png""",
            """D:\OneDrive\图片\a.png""" to """D:\OneDrive\图片\a.png""",
        )
        val r = DiagnosticRedactor()
        r.knowUser("Zhangsan1")
        r.knowUser("ab")
        assertEquals("owner <用户>; ab zhangsan12", r.hide("owner zhangsan1; ab zhangsan12"))
        r.learn("""C:\Users\王小明\x""")
        assertEquals("由 <用户> 打开", r.hide("由 王小明 打开"))
    }

    @Test
    fun addressesMailAndPhonesAreHidden() {
        check(
            "from 203.0.113.7:7878 to 127.0.0.1:25890" to "from <IP>:7878 to 127.0.0.1:25890",
            "https://8.8.8.8/x and fe80::1c2d:3e4f" to "https://<IP>/x and <IP>",
            "mail a.b+c@example.com, call 13800001111" to "mail <邮箱>, call <手机号>",
            "steam 76561190000000001" to "steam <编号>",
            "已连接本机无线调试 (192.168.31.5:37123)" to "已连接本机无线调试 (<IP>:37123)",
        )
    }

    @Test
    fun aPhoneCannotBeToldFromItsSerial() {
        check(
            "设备: R5CR30ABCDE" to "设备: [已遮]",
            "目标设备: 1234567890ABCDEF" to "目标设备: [已遮]",
            "设备: 未选择" to "设备: 未选择",
            "设备: adb-R5CR30ABCDE-abcDEF._adb-tls-connect._tcp" to "设备: [已遮]",
            "connected to adb-R5CR30ABCDE-abcDEF._adb-tls-connect._tcp" to "connected to [已遮]._adb-tls-connect._tcp",
            "adb.exe: device 'R5CR30ABCDE' not found" to "adb.exe: device '[已遮]' not found",
            "R5CR30ABCDE\tdevice" to "[已遮]\tdevice",
            "R5CR30ABCDE     device product:dm1q model:SM_S9110" to "[已遮]     device product:dm1q model:SM_S9110",
            "Direct3D device lost" to "Direct3D device lost",
            "图形设备: NVIDIA" to "图形设备: NVIDIA",
            "Build.SERIAL=R5CR30ABCDE, android_id=9774d56d682e549c" to "Build.SERIAL=[已遮], android_id=[已遮]",
            "[ro.serialno]: [R5CR30ABCDE]" to "[ro.serialno]: [[已遮]]",
            "imei: 860000000000001, oaid=ab-12" to "imei: [已遮], oaid=[已遮]",
        )
        val r = DiagnosticRedactor()
        r.knowSecret("9774d56d682e549c")
        r.knowSecret("unknown")
        assertEquals("id [已遮] is unknown", r.hide("id 9774D56D682E549C is unknown"))
    }

    @Test
    fun whatTheGameItselfMayPrintIsHidden() {
        check(
            "SendMsg=========晚上来打吗，我家在那边" to "SendMsg=========[已遮]",
            "#BattleData#玩家：初始化玩家Test_Nick_7654321" to "#BattleData#玩家：初始化玩家玩家A_玩家A",
            "未找到换位申请数据：申请人=7654321，被申请人=7654322。" to "未找到换位申请数据：申请人=玩家A，被申请人=玩家B。",
            "当前角色Id7654321, 找不到玩家数据" to "当前角色Id玩家A, 找不到玩家数据",
            "7654321player[0]" to "玩家Aplayer[0]",
            "sender=7654321 recipient=7654322 state=ok" to "sender=玩家A recipient=玩家B state=ok",
            "teammate=7654321" to "teammate=玩家A",
        )
    }

    @Test
    fun whatThisLauncherLogsAboutAccountsIsHidden() {
        check(
            "已登录星枢平台账号：小明明 (UID 12)" to "已登录星枢平台账号：玩家A (UID 玩家A)",
            "已同步登录：Tester_01 (UID 7654321)" to "已同步登录：玩家A (UID 玩家A)",
            "已从游戏内跳转（UID 7654321），可完成账号云端同步。" to "已从游戏内跳转（UID 玩家A），可完成账号云端同步。",
            "请加 QQ 群 1080908767" to "请加 QQ 群 1080908767",
            "我的QQ号：123456789" to "我的QQ号：<编号>",
            "已登录星枢平台账号：小:明 (UID 12)" to "已登录星枢平台账号：玩家A (UID 玩家A)",
            "已注册并登录星枢平台账号：a：b: c (UID 12)" to "已注册并登录星枢平台账号：玩家A (UID 玩家A)",
        )
        val r = DiagnosticRedactor()
        r.knowPlayer("7654321", "小明明", "")
        assertEquals("欢迎 玩家A，编号 玩家A", r.hide("欢迎 小明明，编号 7654321"))
    }

    @Test
    fun aSystemBuildIsNotAnAddress() {
        listOf(
            "手机厂商：OnePlus / OnePlus，系统版本：PHB110_14.0.0.201(CN01U01)",
            "手机厂商：vivo / vivo，系统版本：PD2324_A_14.1.10.0.W10.V000L1",
        ).forEach { assertEquals(it, hide(it)) }
        check(
            "host_203.0.113.7" to "host_<IP>",
            "系统版本：PHB110_14.0.0.201，从 203.0.113.7 来" to "系统版本：PHB110_14.0.0.201，从 <IP> 来",
        )
    }

    @Test
    fun aKeyIsFoundBehindAnyRunOfLetters() {
        check(
            "a".repeat(100) + "token=abc123" to "a".repeat(100) + "token=[已遮]",
            "这".repeat(100) + "口令：abc123" to "这".repeat(100) + "口令：[已遮]",
            "x9token => abc123" to "x9token => [已遮]",
        )
    }

    @Test
    fun manyKeysOnOneLongLineTakeLittleTime() {
        val started = System.nanoTime()
        hide("a".repeat(DiagnosticRedactor.MAX_LINE))
        hide("ab=".repeat(DiagnosticRedactor.MAX_LINE / 3))
        hide("a" + "\\".repeat(DiagnosticRedactor.MAX_LINE - 2) + "=")
        hide(" ".repeat(DiagnosticRedactor.MAX_LINE - 1) + "=")
        assertTrue(System.nanoTime() - started < 5_000_000_000L)
    }

    @Test
    fun versionsTimesAndFingerprintsStayReadable() {
        listOf(
            "授权通道：Shizuku(true, mode=直连模式 (UID 2000), ping=true)",
            "授权通道：Shizuku(true, mode=直连模式 (UID 0), ping=true)",
            "Shizuku 直连授权通道已就绪（UID 2000）。",
            "[2026-12-30 14:12:33.123] XingShu.Runtime, Version=1.0.0.0, Culture=neutral, PublicKeyToken=null",
            "游戏 3.3.0.234 / 资源 234，启动器 0.3.10，驱动 Driver: 32.0.15.7652",
            "sha256 9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
            "HOOKS_MVID:0f8fad5b-d9cb-469f-a165-70867728950e",
            "[Canvas.Instance] Index=3, Name='UICanvas', RenderMode=ScreenSpaceOverlay",
            "[EventSystem.Dump] Reason=ActiveSceneChanged_3e4cf0123456789abcdef0123456789a; ScanScope=Active",
            "E:/Game/AstralParty_CN_Data/StreamingAssets/aa/StandaloneWindows64/Defaults2/Assets34/scene.bundle",
            "[SceneLoaded] Name=Home, BuildIndex=-1, Mode=Single",
            "ready; enabled=True; replay=False; cards=5; room=0; epoch=1797000000",
            "HostName='[XingShu] Utility Runtime', PID=23456",
            "TCP security gate PASSED for PID=123456: image=AstralParty_CN.exe",
            "at BnSdk.Utils.LuckyBaiYinMobileConfigOptions.CompiledExpressionsDuplicateName (System.String x)",
            "starengine_BuildPC_CN_TAPTAP_20261214/CN_TAPTAP_V3.2.1",
            "[HandDock] nativeModalHidden=True; window=FightWindow",
            "真的要退出吗? 是",
            "手机：23127PN0CC / Android 15 (API 35)",
            "官方插件目标组件：1.0.0-android-preview9.11（适配游戏 3.3.0 · 来源 remote）",
            "选中渠道包名：com.feimo.astralparty.bilibili",
        ).forEach { assertEquals(it, hide(it)) }
    }

    @Test
    fun aLineTooLongToReadIsLeftOut() {
        val long = "7654321,".repeat(DiagnosticRedactor.MAX_LINE / 8 + 1)
        assertEquals("前\r\n${DiagnosticRedactor.TOO_LONG}\r\n后\n", hide("前\r\n$long\r\n后\n"))
    }

    @Test
    fun longLinesWithoutAnyKeyDoNotStall() {
        val started = System.nanoTime()
        hide("x1".repeat(30_000) + ":" + "\n" + "a@".repeat(30_000))
        assertTrue("一行很长时不能卡住", System.nanoTime() - started < 10_000_000_000L)
    }

    @Test
    fun hidingTwiceChangesNothing() {
        val once = hide("playerId=7654321, displayName=Some(\"小测试\") room_id=654321 token=abc")
        assertEquals("playerId=玩家A, displayName=Some(\"玩家A\") room_id=房间A token=[已遮]", once)
        assertEquals(once, hide(once))
    }

    @Test
    fun lettersGoOnAfterZ() {
        assertEquals(listOf("A", "Z", "AA", "AB", "ZZ", "AAA"), listOf(0, 25, 26, 27, 701, 702).map(DiagnosticRedactor::letters))
    }
}
