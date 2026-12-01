package app.xingshu.installer;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import static org.junit.Assert.*;

public class ChannelPacketCaptureTest {
    @Test
    public void extractsVivoAndBilibiliPeTokensFromMsdkAuthorizeExchange() {
        String vivoTok = "01PVivoPacketCapturedToken1234567890abcdefghijklmnopqrstuvwxyzABCDEF";
        String reqBody = "app_id=110001935&channel=test_junhai&os=android&login_type=2&userId=vivo_u123";
        String respJson = "{\"ret\":\"1\",\"msg\":\"success\",\"content\":{\"authorize_code\":\"ac_vivo_999\","
            + "\"user_name\":\"c:vivo_bot7\",\"data\":{\"accessToken\":\"" + vivoTok + "\"}}}";

        BnSdkTokenExtractor.ChannelToken tok = MsdkPacketInspector.inspectExchange(
            "/account/authorize", reqBody, respJson, ""
        );
        assertNotNull(tok);
        assertEquals("VIVO", tok.platform);
        assertEquals("110001935", tok.appId);
        assertEquals("vivo渠道", tok.label);
        assertEquals("c:vivo_bot7", tok.userId);
        assertEquals(vivoTok, tok.sdkToken);
        assertTrue(tok.nativeSupported);

        // Bilibili Android PE (110001940) is classified as nativeSupported
        String biliTok = "01PBiliPeCapturedToken1234567890abcdefghijklmnopqrstuvwxyzABCDEFGH";
        BnSdkTokenExtractor.ChannelToken bili = MsdkPacketInspector.inspectExchange(
            "/account/authorize", "app_id=110001940&os=android",
            "{\"ret\":\"1\",\"content\":{\"data\":{\"accessToken\":\"" + biliTok + "\"}}}", ""
        );
        assertNotNull(bili);
        assertEquals("BILIBILI", bili.platform);
        assertEquals("110001940", bili.appId);
        assertTrue(bili.nativeSupported);

        // Temporary _sh token must be rejected
        String shTok = "01PTempChannelToken1234567890abcdefghijklmnopqrstuvwxyzABCDE_sh";
        assertNull(MsdkPacketInspector.inspectExchange(
            "/account/authorize", reqBody,
            "{\"ret\":\"1\",\"content\":{\"data\":{\"accessToken\":\"" + shTok + "\"}}}", ""
        ));
    }

    @Test
    public void relaysGzipChunkedHttpResponseVerbatimAndExtractsToken() throws Exception {
        String tok = "01PGzipChunkedToken1234567890abcdefghijklmnopqrstuvwxyzABCDEFGHIJK";
        String reqForm = "app_id=110001935&os=android&login_type=2";
        String rawReq = "POST /account/authorize HTTP/1.1\r\n"
            + "Host: m-sdk.feimogames.com\r\n"
            + "Content-Length: " + reqForm.length() + "\r\n"
            + "Connection: close\r\n\r\n"
            + reqForm;

        String json = "{\"ret\":\"1\",\"content\":{\"user_name\":\"c:u_gzip\",\"data\":{\"accessToken\":\"" + tok + "\"}}}";
        ByteArrayOutputStream gz = new ByteArrayOutputStream();
        try (GZIPOutputStream gos = new GZIPOutputStream(gz)) {
            gos.write(json.getBytes(StandardCharsets.UTF_8));
        }
        byte[] gzBytes = gz.toByteArray();
        ByteArrayOutputStream rawResp = new ByteArrayOutputStream();
        String respHdr = "HTTP/1.1 200 OK\r\n"
            + "Content-Type: application/json\r\n"
            + "Content-Encoding: gzip\r\n"
            + "Transfer-Encoding: chunked\r\n"
            + "Connection: close\r\n\r\n";
        rawResp.write(respHdr.getBytes(StandardCharsets.ISO_8859_1));
        rawResp.write((Integer.toHexString(gzBytes.length) + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
        rawResp.write(gzBytes);
        rawResp.write("\r\n0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));

        ByteArrayOutputStream toUpstream = new ByteArrayOutputStream();
        ByteArrayOutputStream toClient = new ByteArrayOutputStream();
        AtomicReference<BnSdkTokenExtractor.ChannelToken> captured = new AtomicReference<>();

        MsdkPacketInspector.relayHttpStream(
            new ByteArrayInputStream(rawReq.getBytes(StandardCharsets.ISO_8859_1)),
            toClient,
            new ByteArrayInputStream(rawResp.toByteArray()),
            toUpstream,
            "",
            new MsdkPacketInspector.TokenCallback() {
                @Override public void onRequestInspected(String path) { }
                @Override public void onTokenCaptured(BnSdkTokenExtractor.ChannelToken token) {
                    captured.set(token);
                }
            }
        );

        assertArrayEquals(rawReq.getBytes(StandardCharsets.ISO_8859_1), toUpstream.toByteArray());
        assertArrayEquals(rawResp.toByteArray(), toClient.toByteArray());
        assertNotNull(captured.get());
        assertEquals("VIVO", captured.get().platform);
        assertEquals(tok, captured.get().sdkToken);
    }

    @Test
    public void generatesValidSelfSignedTlsContextAcceptedByTrustAllClient() throws Exception {
        SSLContext serverCtx = LocalCertGenerator.createServerSslContext("m-sdk.feimogames.com");
        try (SSLServerSocket server = (SSLServerSocket) serverCtx.getServerSocketFactory()
                .createServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            int port = server.getLocalPort();
            AtomicReference<String> serverSeen = new AtomicReference<>();
            Thread t = new Thread(() -> {
                try (SSLSocket s = (SSLSocket) server.accept()) {
                    byte[] b = new byte[16];
                    int n = s.getInputStream().read(b);
                    serverSeen.set(new String(b, 0, n, StandardCharsets.UTF_8));
                    s.getOutputStream().write("PONG".getBytes(StandardCharsets.UTF_8));
                    s.getOutputStream().flush();
                } catch (Exception ignored) { }
            });
            t.start();

            SSLContext clientCtx = SSLContext.getInstance("TLS");
            clientCtx.init(null, new TrustManager[] {
                new X509TrustManager() {
                    @Override public void checkClientTrusted(X509Certificate[] c, String a) { }
                    @Override public void checkServerTrusted(X509Certificate[] c, String a) { }
                    @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                }
            }, new SecureRandom());

            try (SSLSocket client = (SSLSocket) clientCtx.getSocketFactory().createSocket("127.0.0.1", port)) {
                client.setSoTimeout(5000);
                client.getOutputStream().write("PING".getBytes(StandardCharsets.UTF_8));
                client.getOutputStream().flush();
                byte[] resp = new byte[16];
                int n = client.getInputStream().read(resp);
                assertEquals("PONG", new String(resp, 0, n, StandardCharsets.UTF_8));
            }
            t.join(3000);
            assertEquals("PING", serverSeen.get());
        }
    }

    @Test
    public void tunTcpBridgeCompletesHandshakeAndEchoesPayloadWithValidChecksums() throws Exception {
        try (ServerSocket echoServer = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            int port = echoServer.getLocalPort();
            Thread echoThread = new Thread(() -> {
                try (Socket s = echoServer.accept()) {
                    InputStream in = s.getInputStream();
                    OutputStream out = s.getOutputStream();
                    byte[] buf = new byte[64];
                    int n = in.read(buf);
                    if (n > 0) {
                        out.write(buf, 0, n);
                        out.flush();
                    }
                } catch (Exception ignored) { }
            });
            echoThread.start();

            List<byte[]> outbound = new CopyOnWriteArrayList<>();
            CountDownLatch gotEcho = new CountDownLatch(1);
            AtomicReference<String> echoedText = new AtomicReference<>();

            TunTcpBridge bridge = new TunTcpBridge(port, (pkt, len) -> {
                byte[] copy = new byte[len];
                System.arraycopy(pkt, 0, copy, 0, len);
                // Verify IPv4 header checksum == 0 when recomputed over header including checksum field
                assertEquals(0, TunTcpBridge.ipv4Checksum(copy, 0, 20));
                int tcpLen = len - 20;
                assertEquals(0, TunTcpBridge.tcpChecksum(copy, 0, 20, tcpLen));
                outbound.add(copy);

                int tcpHdrLen = ((copy[32] >>> 4) & 0x0F) * 4;
                int payOff = 20 + tcpHdrLen;
                if (len > payOff) {
                    echoedText.set(new String(copy, payOff, len - payOff, StandardCharsets.UTF_8));
                    gotEcho.countDown();
                }
            });

            int clientIp = 0x0AE9E902; // 10.233.233.2
            int serverIp = 0x088D1685; // 8.141.22.133
            byte[] syn = TunTcpBridge.buildIpv4TcpPacket(
                clientIp, 51234, serverIp, 443,
                1000L, 0L, TunTcpBridge.FLAG_SYN, 65535, null, 0, 0, false, 1
            );
            bridge.handleIncomingPacket(syn, syn.length);

            assertFalse("Expected SYN-ACK", outbound.isEmpty());
            byte[] synAck = outbound.get(0);
            int synAckFlags = synAck[33] & 0xFF;
            assertEquals(TunTcpBridge.FLAG_SYN | TunTcpBridge.FLAG_ACK, synAckFlags);
            long serverSeq = (TunTcpBridge.readUint32(synAck, 24) + 1L) & 0xFFFFFFFFL;

            byte[] msg = "HELLO-MSDK".getBytes(StandardCharsets.UTF_8);
            byte[] dataPkt = TunTcpBridge.buildIpv4TcpPacket(
                clientIp, 51234, serverIp, 443,
                1001L, serverSeq, TunTcpBridge.FLAG_PSH | TunTcpBridge.FLAG_ACK, 65535,
                msg, 0, msg.length, false, 2
            );
            bridge.handleIncomingPacket(dataPkt, dataPkt.length);

            assertTrue("Expected echoed payload through TUN bridge", gotEcho.await(5, TimeUnit.SECONDS));
            assertEquals("HELLO-MSDK", echoedText.get());

            bridge.close();
            echoThread.join(3000);
        }
    }

    @Test
    public void detectsRestrictiveRetailLogLevels() {
        assertTrue(InstallerEngine.isRestrictiveLogLevel("E"));
        assertTrue(InstallerEngine.isRestrictiveLogLevel("W"));
        assertTrue(InstallerEngine.isRestrictiveLogLevel("S"));
        assertFalse(InstallerEngine.isRestrictiveLogLevel("I"));
        assertFalse(InstallerEngine.isRestrictiveLogLevel(""));
        assertTrue(InstallerEngine.isVerboseOrDebugLogLevel("V"));
        assertTrue(InstallerEngine.isVerboseOrDebugLogLevel("D"));
        assertFalse(InstallerEngine.isVerboseOrDebugLogLevel("E"));
    }
}
