package app.xingshu.installer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Universal non-Root / non-Shizuku / non-ADB channel ticket capture service.
 *
 * <p>Uses Android's standard {@link VpnService} with a narrow {@code /32} split route for ONLY
 * {@code m-sdk.feimogames.com} and {@link VpnService.Builder#addAllowedApplication(String)} for
 * installed Astral Party channel packages. All other apps, channel SDKs (vivo/OPPO/Xiaomi/Bilibili/
 * TapTap/4399/Huawei), DNS, CDN assets, and game TCP traffic bypass the VPN completely.
 */
public final class ChannelPacketCaptureVpnService extends VpnService {
    static final String ACTION_START = "app.xingshu.installer.action.START_CAPTURE";
    static final String ACTION_STOP = "app.xingshu.installer.action.STOP_CAPTURE";
    static final String EXTRA_PREFERRED_PACKAGE = "preferred_package";

    private static final String TAG = "XingShuVpnCapture";
    private static final String MSDK_HOST = "m-sdk.feimogames.com";
    private static final String MSDK_FALLBACK_IP = "8.141.22.133";
    private static final String NOTIF_CHANNEL_ID = "xingshu_packet_capture";
    private static final int NOTIF_ID = 4201;

    private final Object lifecycleLock = new Object();
    private volatile boolean stopping = false;
    private volatile String fallbackAppId = "";
    private volatile String primaryUpstreamIp = MSDK_FALLBACK_IP;

    private ParcelFileDescriptor tunInterface;
    private ServerSocket localTlsServer;
    private TunTcpBridge tcpBridge;
    private ExecutorService relayPool;
    private Thread tunReaderThread;
    private Thread acceptThread;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            stopCapture("通用抓包已停止。");
            return START_NOT_STICKY;
        }
        String preferredPkg = intent != null ? intent.getStringExtra(EXTRA_PREFERRED_PACKAGE) : "";
        fallbackAppId = BnSdkTokenExtractor.appIdForPackage(preferredPkg);
        startForegroundNotification("正在初始化冰鸟登录接口抓包…");
        ChannelCaptureStore.setRunning(true, "正在开启全机型通用抓包通道…");

        new Thread(() -> startCaptureInternal(preferredPkg), "xingshu-vpn-boot").start();
        return START_NOT_STICKY;
    }

    @Override
    public void onRevoke() {
        stopCapture("系统已收回 VPN 权限，通用抓包已停止。");
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        stopCapture(null);
        super.onDestroy();
    }

    private void startCaptureInternal(String preferredPkg) {
        synchronized (lifecycleLock) {
            teardownLocked();
            stopping = false;
        }

        try {
            List<String> msdkIps = resolveMsdkIpv4s();
            primaryUpstreamIp = msdkIps.get(0);

            SSLContext serverSsl = LocalCertGenerator.createServerSslContext(MSDK_HOST);
            SSLServerSocket sslServer = (SSLServerSocket) serverSsl.getServerSocketFactory()
                .createServerSocket(0, 32, InetAddress.getByName("127.0.0.1"));
            int localPort = sslServer.getLocalPort();

            Builder builder = new Builder();
            builder.setSession("星枢通用抓包");
            builder.setMtu(1500);
            builder.addAddress("10.233.233.2", 32);
            for (String ip : msdkIps) {
                builder.addRoute(ip, 32);
            }

            List<String> installedGames = detectInstalledGamePackages(preferredPkg);
            if (fallbackAppId.isEmpty() && installedGames.size() == 1) {
                fallbackAppId = BnSdkTokenExtractor.appIdForPackage(installedGames.get(0));
            }

            int allowedCount = 0;
            for (String pkg : installedGames) {
                try {
                    builder.addAllowedApplication(pkg);
                    allowedCount++;
                } catch (PackageManager.NameNotFoundException ignored) { }
            }
            if (allowedCount == 0) {
                try {
                    builder.addDisallowedApplication(getPackageName());
                } catch (PackageManager.NameNotFoundException ignored) { }
            }

            ParcelFileDescriptor tun = builder.establish();
            if (tun == null) {
                try { sslServer.close(); } catch (IOException ignored) { }
                ChannelCaptureStore.setRunning(false, "未能建立本地 VPN 抓包通道，请确认已允许系统 VPN 授权后重试。");
                stopSelfSafe();
                return;
            }

            FileOutputStream tunOut = new FileOutputStream(tun.getFileDescriptor());
            TunTcpBridge bridge = new TunTcpBridge(localPort, (pkt, len) -> tunOut.write(pkt, 0, len));
            ExecutorService pool = Executors.newCachedThreadPool();

            synchronized (lifecycleLock) {
                if (stopping) {
                    bridge.close();
                    try { sslServer.close(); } catch (IOException ignored) { }
                    try { tun.close(); } catch (IOException ignored) { }
                    pool.shutdownNow();
                    return;
                }
                tunInterface = tun;
                localTlsServer = sslServer;
                tcpBridge = bridge;
                relayPool = pool;
            }

            String scopeLabel = allowedCount > 0
                ? ("已锁定 " + allowedCount + " 个已装游戏客户端")
                : "仅监听冰鸟登录接口";
            String activeMsg = "通用抓包运行中（" + scopeLabel + "，不影响其他应用）；请切换到游戏登录进入大厅，抓到票据会自动显示。";
            ChannelCaptureStore.setRunning(true, activeMsg);
            startForegroundNotification("监听中：请打开游戏登录大厅，捕获票据后自动填入");

            acceptThread = new Thread(() -> runAcceptLoop(sslServer, pool), "xingshu-vpn-tls-accept");
            acceptThread.start();

            tunReaderThread = new Thread(() -> runTunReadLoop(tun, bridge), "xingshu-vpn-tun-read");
            tunReaderThread.start();
        } catch (Exception e) {
            stopCapture("启动通用抓包失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    private void runTunReadLoop(ParcelFileDescriptor tun, TunTcpBridge bridge) {
        byte[] buf = new byte[32768];
        try (FileInputStream in = new FileInputStream(tun.getFileDescriptor())) {
            while (!stopping) {
                int len = in.read(buf);
                if (len < 0) break;
                if (len == 0) continue;
                bridge.handleIncomingPacket(buf, len);
            }
        } catch (IOException ignored) {
            // Expected when TUN fd is closed on stopCapture().
        }
    }

    private void runAcceptLoop(ServerSocket server, ExecutorService pool) {
        while (!stopping && !server.isClosed()) {
            try {
                Socket client = server.accept();
                pool.execute(() -> handleTlsClient(client));
            } catch (IOException ignored) {
                if (stopping || server.isClosed()) break;
            }
        }
    }

    private void handleTlsClient(Socket clientSocket) {
        Socket upstreamRaw = null;
        SSLSocket upstreamSsl = null;
        String stage = "client_tls";
        try {
            clientSocket.setSoTimeout(20_000);
            clientSocket.setTcpNoDelay(true);
            if (clientSocket instanceof SSLSocket) {
                ((SSLSocket) clientSocket).startHandshake();
            }

            stage = "upstream_connect";
            upstreamRaw = new Socket();
            // Bind first so Android allocates the underlying OS fd before VpnService.protect().
            upstreamRaw.bind(new InetSocketAddress(0));
            if (!protect(upstreamRaw)) {
                Log.w(TAG, "protect(upstreamRaw) returned false; continuing on excluded app route");
            }
            upstreamRaw.setTcpNoDelay(true);
            upstreamRaw.connect(new InetSocketAddress(primaryUpstreamIp, 443), 12_000);

            stage = "upstream_tls";
            SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            upstreamSsl = (SSLSocket) factory.createSocket(upstreamRaw, MSDK_HOST, 443, true);
            upstreamSsl.setSoTimeout(20_000);
            upstreamSsl.startHandshake();

            stage = "http_relay";
            MsdkPacketInspector.relayHttpStream(
                clientSocket.getInputStream(),
                clientSocket.getOutputStream(),
                upstreamSsl.getInputStream(),
                upstreamSsl.getOutputStream(),
                fallbackAppId,
                new MsdkPacketInspector.TokenCallback() {
                    @Override
                    public void onRequestInspected(String path) {
                        ChannelCaptureStore.recordInspectedRequest();
                    }

                    @Override
                    public void onTokenCaptured(BnSdkTokenExtractor.ChannelToken token) {
                        ChannelCaptureStore.addCapturedToken(token);
                        startForegroundNotification("已捕获「" + token.label + "」票据，请返回星枢启动器完成登录或绑定");
                    }
                }
            );
        } catch (Exception e) {
            if (!stopping) {
                Log.e(TAG, "relay error at " + stage + ": " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        } finally {
            closeQuietly(upstreamSsl);
            closeQuietly(upstreamRaw);
            closeQuietly(clientSocket);
        }
    }

    private List<String> resolveMsdkIpv4s() {
        Set<String> ips = new LinkedHashSet<>();
        try {
            InetAddress[] all = InetAddress.getAllByName(MSDK_HOST);
            if (all != null) {
                for (InetAddress addr : all) {
                    if (addr instanceof Inet4Address) {
                        String host = addr.getHostAddress();
                        if (host != null && !host.isEmpty()) ips.add(host);
                    }
                }
            }
        } catch (Exception ignored) { }
        if (ips.isEmpty()) {
            ips.add(MSDK_FALLBACK_IP);
        }
        return new ArrayList<>(ips);
    }

    private List<String> detectInstalledGamePackages(String preferredPkg) {
        Set<String> found = new LinkedHashSet<>();
        PackageManager pm = getPackageManager();
        if (preferredPkg != null && GamePackageCatalog.isValidPackageName(preferredPkg)) {
            if (isPackageInstalled(pm, preferredPkg)) found.add(preferredPkg);
        }
        for (String pkg : GamePackageCatalog.KNOWN_GAME_PACKAGES) {
            if (isPackageInstalled(pm, pkg)) found.add(pkg);
        }
        return new ArrayList<>(found);
    }

    private static boolean isPackageInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void stopCapture(String finalStatus) {
        synchronized (lifecycleLock) {
            stopping = true;
            teardownLocked();
        }
        ChannelCaptureStore.setRunning(false, finalStatus);
        stopSelfSafe();
    }

    private void teardownLocked() {
        if (tcpBridge != null) {
            tcpBridge.close();
            tcpBridge = null;
        }
        if (localTlsServer != null) {
            try { localTlsServer.close(); } catch (IOException ignored) { }
            localTlsServer = null;
        }
        if (tunInterface != null) {
            try { tunInterface.close(); } catch (IOException ignored) { }
            tunInterface = null;
        }
        if (relayPool != null) {
            relayPool.shutdownNow();
            relayPool = null;
        }
    }

    private void stopSelfSafe() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) { }
        try {
            stopSelf();
        } catch (Exception ignored) { }
    }

    private void startForegroundNotification(String contentText) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel ch = new NotificationChannel(
                    NOTIF_CHANNEL_ID,
                    "星枢通用抓包取票",
                    NotificationManager.IMPORTANCE_LOW
                );
                ch.setDescription("仅本地监听《吉星派对》冰鸟登录接口，用于免 Root 提取渠道票据");
                nm.createNotificationChannel(ch);
            }

            Intent openIntent = new Intent(this, MainActivity.class);
            openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
            PendingIntent contentPi = PendingIntent.getActivity(this, 1, openIntent, piFlags);

            Intent stopIntent = new Intent(this, ChannelPacketCaptureVpnService.class);
            stopIntent.setAction(ACTION_STOP);
            PendingIntent stopPi = PendingIntent.getService(this, 2, stopIntent, piFlags);

            Notification.Builder nb = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, NOTIF_CHANNEL_ID)
                : new Notification.Builder(this);
            Notification notif = nb
                .setSmallIcon(R.mipmap.ic_xingshu)
                .setContentTitle("星枢通用抓包取票")
                .setContentText(contentText)
                .setOngoing(true)
                .setContentIntent(contentPi)
                .addAction(new Notification.Action.Builder(0, "停止抓包", stopPi).build())
                .build();

            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, notif);
            }
        } catch (Exception ignored) { }
    }

    private static void closeQuietly(Socket s) {
        if (s != null) {
            try { s.close(); } catch (IOException ignored) { }
        }
    }
}
