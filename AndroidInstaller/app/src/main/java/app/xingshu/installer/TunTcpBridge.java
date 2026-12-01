package app.xingshu.installer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Minimal RFC-compliant IPv4 + TCP userspace bridge that maps TUN TCP streams destined for
 * {@code m-sdk.feimogames.com:443} onto a local loopback TLS server socket.
 * Because the VPN routes only {@code m-sdk.feimogames.com/32}, no non-SDK traffic enters here.
 */
final class TunTcpBridge {
    static final int FLAG_FIN = 0x01;
    static final int FLAG_SYN = 0x02;
    static final int FLAG_RST = 0x04;
    static final int FLAG_PSH = 0x08;
    static final int FLAG_ACK = 0x10;

    private static final int MSS = 1360;
    private static final int MAX_OOO_SEGMENTS = 32;
    private static final long IDLE_TIMEOUT_MS = 45_000L;

    interface PacketWriter {
        void writePacket(byte[] packet, int len) throws IOException;
    }

    private final int localTlsPort;
    private final PacketWriter writer;
    private final Object writeLock = new Object();
    private final ConcurrentHashMap<String, TcpSession> sessions = new ConcurrentHashMap<>();
    private final ExecutorService pumpPool = Executors.newCachedThreadPool();
    private final AtomicInteger ipIdGen = new AtomicInteger(new Random().nextInt(0x7FFF));
    private final Random seqRandom = new Random();
    private volatile boolean closed = false;

    TunTcpBridge(int localTlsPort, PacketWriter writer) {
        this.localTlsPort = localTlsPort;
        this.writer = writer;
    }

    void handleIncomingPacket(byte[] pkt, int len) {
        if (closed || pkt == null || len < 40) return;
        int version = (pkt[0] >>> 4) & 0x0F;
        if (version != 4) return;
        int ihl = (pkt[0] & 0x0F) * 4;
        if (ihl < 20 || len < ihl + 20) return;
        int totalLen = ((pkt[2] & 0xFF) << 8) | (pkt[3] & 0xFF);
        if (totalLen < ihl + 20 || totalLen > len) {
            totalLen = Math.min(len, Math.max(ihl + 20, totalLen));
        }
        int proto = pkt[9] & 0xFF;
        if (proto != 6) return; // TCP only

        int srcIp = readInt32(pkt, 12);
        int dstIp = readInt32(pkt, 16);
        int srcPort = readUint16(pkt, ihl);
        int dstPort = readUint16(pkt, ihl + 2);
        long seq = readUint32(pkt, ihl + 4);
        long ack = readUint32(pkt, ihl + 8);
        int tcpHdrLen = ((pkt[ihl + 12] >>> 4) & 0x0F) * 4;
        if (tcpHdrLen < 20 || ihl + tcpHdrLen > totalLen) return;
        int flags = pkt[ihl + 13] & 0xFF;
        int payloadOff = ihl + tcpHdrLen;
        int payloadLen = totalLen - payloadOff;

        String key = sessionKey(srcIp, srcPort, dstIp, dstPort);

        if ((flags & FLAG_RST) != 0) {
            TcpSession existing = sessions.remove(key);
            if (existing != null) existing.closeQuietly();
            return;
        }

        // Only bridge HTTPS port 443; reply RST to unexpected ports so client fails fast.
        if (dstPort != 443) {
            if ((flags & FLAG_SYN) != 0) {
                sendControlPacket(dstIp, dstPort, srcIp, srcPort, 0L, (seq + 1L) & 0xFFFFFFFFL, FLAG_RST | FLAG_ACK);
            }
            return;
        }

        if ((flags & FLAG_SYN) != 0 && (flags & FLAG_ACK) == 0) {
            TcpSession prev = sessions.remove(key);
            if (prev != null) prev.closeQuietly();

            reapIdleSessions();
            TcpSession created = new TcpSession(key, srcIp, srcPort, dstIp, dstPort, (seq + 1L) & 0xFFFFFFFFL);
            sessions.put(key, created);
            if (!created.connectAndSendSynAck()) {
                sessions.remove(key, created);
                created.closeQuietly();
                sendControlPacket(dstIp, dstPort, srcIp, srcPort, 0L, (seq + 1L) & 0xFFFFFFFFL, FLAG_RST | FLAG_ACK);
            }
            return;
        }

        TcpSession session = sessions.get(key);
        if (session == null) {
            if ((flags & FLAG_ACK) != 0) {
                sendControlPacket(dstIp, dstPort, srcIp, srcPort, ack, seq, FLAG_RST);
            }
            return;
        }

        session.onClientSegment(seq, flags, pkt, payloadOff, payloadLen);
    }

    void close() {
        closed = true;
        for (TcpSession s : sessions.values()) {
            s.closeQuietly();
        }
        sessions.clear();
        pumpPool.shutdownNow();
    }

    private void reapIdleSessions() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, TcpSession>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, TcpSession> e = it.next();
            if (e.getValue().isExpired(now)) {
                it.remove();
                e.getValue().closeQuietly();
            }
        }
    }

    private void writeTunPacket(byte[] packet, int len) throws IOException {
        synchronized (writeLock) {
            if (!closed) {
                writer.writePacket(packet, len);
            }
        }
    }

    private void sendControlPacket(int srcIp, int srcPort, int dstIp, int dstPort, long seq, long ack, int flags) {
        byte[] pkt = buildIpv4TcpPacket(srcIp, srcPort, dstIp, dstPort, seq, ack, flags, 65535, null, 0, 0, false, nextIpId());
        try {
            writeTunPacket(pkt, pkt.length);
        } catch (IOException ignored) { }
    }

    private int nextIpId() {
        return ipIdGen.incrementAndGet() & 0xFFFF;
    }

    private static String sessionKey(int srcIp, int srcPort, int dstIp, int dstPort) {
        return srcIp + ":" + srcPort + "->" + dstIp + ":" + dstPort;
    }

    private final class TcpSession {
        final String key;
        final int clientIp;
        final int clientPort;
        final int serverIp;
        final int serverPort;
        final TreeMap<Long, byte[]> ooo = new TreeMap<>();

        long clientNextSeq;
        long serverSeq;
        Socket loopback;
        OutputStream loopbackOut;
        boolean clientFinReceived;
        boolean serverFinSent;
        volatile boolean sessionClosed;
        volatile long lastActivityMs = System.currentTimeMillis();

        TcpSession(String key, int clientIp, int clientPort, int serverIp, int serverPort, long clientNextSeq) {
            this.key = key;
            this.clientIp = clientIp;
            this.clientPort = clientPort;
            this.serverIp = serverIp;
            this.serverPort = serverPort;
            this.clientNextSeq = clientNextSeq;
            this.serverSeq = seqRandom.nextInt() & 0x7FFFFFFFL;
        }

        boolean isExpired(long now) {
            return sessionClosed || (now - lastActivityMs > IDLE_TIMEOUT_MS);
        }

        synchronized boolean connectAndSendSynAck() {
            try {
                Socket s = new Socket();
                s.setTcpNoDelay(true);
                s.connect(new InetSocketAddress("127.0.0.1", localTlsPort), 5000);
                this.loopback = s;
                this.loopbackOut = s.getOutputStream();

                byte[] synAck = buildIpv4TcpPacket(
                    serverIp, serverPort, clientIp, clientPort,
                    serverSeq, clientNextSeq,
                    FLAG_SYN | FLAG_ACK, 65535, null, 0, 0, true, nextIpId()
                );
                serverSeq = (serverSeq + 1L) & 0xFFFFFFFFL;
                writeTunPacket(synAck, synAck.length);

                pumpPool.execute(this::pumpFromLoopback);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        synchronized void onClientSegment(long seq, int flags, byte[] pkt, int payloadOff, int payloadLen) {
            if (sessionClosed) return;
            lastActivityMs = System.currentTimeMillis();

            boolean needAck = false;
            if (payloadLen > 0) {
                int diff = (int) (seq - clientNextSeq);
                if (diff == 0) {
                    writeToLoopback(pkt, payloadOff, payloadLen);
                    clientNextSeq = (clientNextSeq + payloadLen) & 0xFFFFFFFFL;
                    drainOoo();
                    needAck = true;
                } else if (diff < 0) {
                    int overlap = -diff;
                    if (overlap < payloadLen) {
                        int rem = payloadLen - overlap;
                        writeToLoopback(pkt, payloadOff + overlap, rem);
                        clientNextSeq = (clientNextSeq + rem) & 0xFFFFFFFFL;
                        drainOoo();
                    }
                    needAck = true;
                } else {
                    if (ooo.size() < MAX_OOO_SEGMENTS) {
                        byte[] copy = new byte[payloadLen];
                        System.arraycopy(pkt, payloadOff, copy, 0, payloadLen);
                        ooo.put(seq, copy);
                    }
                    needAck = true;
                }
            }

            if ((flags & FLAG_FIN) != 0 && !clientFinReceived) {
                long finSeq = (seq + payloadLen) & 0xFFFFFFFFL;
                if (finSeq == clientNextSeq) {
                    clientFinReceived = true;
                    clientNextSeq = (clientNextSeq + 1L) & 0xFFFFFFFFL;
                    needAck = true;
                    try {
                        if (loopback != null && !loopback.isOutputShutdown()) {
                            loopback.shutdownOutput();
                        }
                    } catch (IOException ignored) { }
                }
            }

            if (needAck) {
                byte[] ackPkt = buildIpv4TcpPacket(
                    serverIp, serverPort, clientIp, clientPort,
                    serverSeq, clientNextSeq,
                    FLAG_ACK, 65535, null, 0, 0, false, nextIpId()
                );
                try {
                    writeTunPacket(ackPkt, ackPkt.length);
                } catch (IOException e) {
                    closeAndRemove();
                }
            }

            if (clientFinReceived && serverFinSent) {
                closeAndRemove();
            }
        }

        private void drainOoo() {
            while (!ooo.isEmpty()) {
                byte[] next = ooo.remove(clientNextSeq);
                if (next == null) break;
                writeToLoopback(next, 0, next.length);
                clientNextSeq = (clientNextSeq + next.length) & 0xFFFFFFFFL;
            }
        }

        private void writeToLoopback(byte[] data, int off, int len) {
            try {
                if (loopbackOut != null) {
                    loopbackOut.write(data, off, len);
                    loopbackOut.flush();
                }
            } catch (IOException e) {
                sendResetAndClose();
            }
        }

        private void pumpFromLoopback() {
            byte[] buf = new byte[MSS];
            try {
                Socket s = loopback;
                if (s == null) return;
                InputStream in = s.getInputStream();
                while (!closed && !sessionClosed) {
                    int n = in.read(buf);
                    if (n < 0) break;
                    if (n == 0) continue;
                    synchronized (this) {
                        if (sessionClosed) break;
                        lastActivityMs = System.currentTimeMillis();
                        byte[] seg = buildIpv4TcpPacket(
                            serverIp, serverPort, clientIp, clientPort,
                            serverSeq, clientNextSeq,
                            FLAG_PSH | FLAG_ACK, 65535, buf, 0, n, false, nextIpId()
                        );
                        serverSeq = (serverSeq + n) & 0xFFFFFFFFL;
                        writeTunPacket(seg, seg.length);
                    }
                }
                synchronized (this) {
                    if (!sessionClosed && !serverFinSent) {
                        serverFinSent = true;
                        byte[] fin = buildIpv4TcpPacket(
                            serverIp, serverPort, clientIp, clientPort,
                            serverSeq, clientNextSeq,
                            FLAG_FIN | FLAG_ACK, 65535, null, 0, 0, false, nextIpId()
                        );
                        serverSeq = (serverSeq + 1L) & 0xFFFFFFFFL;
                        writeTunPacket(fin, fin.length);
                    }
                }
            } catch (IOException ignored) {
                sendResetAndClose();
            }
        }

        private synchronized void sendResetAndClose() {
            if (!sessionClosed) {
                sendControlPacket(serverIp, serverPort, clientIp, clientPort, serverSeq, clientNextSeq, FLAG_RST | FLAG_ACK);
            }
            closeAndRemove();
        }

        private void closeAndRemove() {
            sessions.remove(key, this);
            closeQuietly();
        }

        void closeQuietly() {
            sessionClosed = true;
            Socket s = loopback;
            if (s != null) {
                try { s.close(); } catch (IOException ignored) { }
            }
        }
    }

    static byte[] buildIpv4TcpPacket(
        int srcIp,
        int srcPort,
        int dstIp,
        int dstPort,
        long seq,
        long ack,
        int flags,
        int window,
        byte[] payload,
        int payloadOff,
        int payloadLen,
        boolean includeMssOption,
        int ipId
    ) {
        int ipHdrLen = 20;
        int tcpHdrLen = includeMssOption ? 24 : 20;
        int totalLen = ipHdrLen + tcpHdrLen + payloadLen;
        byte[] pkt = new byte[totalLen];

        // IPv4 header
        pkt[0] = 0x45; // Version 4, IHL 5
        pkt[1] = 0x00;
        writeUint16(pkt, 2, totalLen);
        writeUint16(pkt, 4, ipId);
        pkt[6] = 0x40; // Don't Fragment
        pkt[7] = 0x00;
        pkt[8] = 64;   // TTL
        pkt[9] = 6;    // TCP
        writeInt32(pkt, 12, srcIp);
        writeInt32(pkt, 16, dstIp);
        int ipSum = ipv4Checksum(pkt, 0, ipHdrLen);
        writeUint16(pkt, 10, ipSum);

        // TCP header
        int t = ipHdrLen;
        writeUint16(pkt, t, srcPort);
        writeUint16(pkt, t + 2, dstPort);
        writeUint32(pkt, t + 4, seq);
        writeUint32(pkt, t + 8, ack);
        pkt[t + 12] = (byte) ((tcpHdrLen / 4) << 4);
        pkt[t + 13] = (byte) (flags & 0xFF);
        writeUint16(pkt, t + 14, window);
        // checksum at t+16, urgent at t+18
        if (includeMssOption) {
            pkt[t + 20] = 2;
            pkt[t + 21] = 4;
            writeUint16(pkt, t + 22, MSS);
        }
        if (payload != null && payloadLen > 0) {
            System.arraycopy(payload, payloadOff, pkt, ipHdrLen + tcpHdrLen, payloadLen);
        }
        int tcpSum = tcpChecksum(pkt, 0, ipHdrLen, tcpHdrLen + payloadLen);
        writeUint16(pkt, t + 16, tcpSum);
        return pkt;
    }

    static int ipv4Checksum(byte[] buf, int off, int len) {
        long sum = 0;
        int i = off;
        int end = off + len;
        while (i + 1 < end) {
            sum += ((buf[i] & 0xFF) << 8) | (buf[i + 1] & 0xFF);
            i += 2;
        }
        if (i < end) {
            sum += (buf[i] & 0xFF) << 8;
        }
        while ((sum >>> 16) != 0) {
            sum = (sum & 0xFFFF) + (sum >>> 16);
        }
        return (int) (~sum & 0xFFFF);
    }

    static int tcpChecksum(byte[] buf, int ipOff, int ipHdrLen, int tcpLen) {
        long sum = 0;
        // Pseudo header: srcIp (4), dstIp (4), 0x00, proto=6, tcpLen (2)
        sum += readUint16(buf, ipOff + 12);
        sum += readUint16(buf, ipOff + 14);
        sum += readUint16(buf, ipOff + 16);
        sum += readUint16(buf, ipOff + 18);
        sum += 6;
        sum += tcpLen;

        int i = ipOff + ipHdrLen;
        int end = i + tcpLen;
        while (i + 1 < end) {
            sum += ((buf[i] & 0xFF) << 8) | (buf[i + 1] & 0xFF);
            i += 2;
        }
        if (i < end) {
            sum += (buf[i] & 0xFF) << 8;
        }
        while ((sum >>> 16) != 0) {
            sum = (sum & 0xFFFF) + (sum >>> 16);
        }
        return (int) (~sum & 0xFFFF);
    }

    static int readUint16(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    static int readInt32(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24)
            | ((b[off + 1] & 0xFF) << 16)
            | ((b[off + 2] & 0xFF) << 8)
            | (b[off + 3] & 0xFF);
    }

    static long readUint32(byte[] b, int off) {
        return readInt32(b, off) & 0xFFFFFFFFL;
    }

    private static void writeUint16(byte[] b, int off, int val) {
        b[off] = (byte) ((val >>> 8) & 0xFF);
        b[off + 1] = (byte) (val & 0xFF);
    }

    private static void writeInt32(byte[] b, int off, int val) {
        b[off] = (byte) ((val >>> 24) & 0xFF);
        b[off + 1] = (byte) ((val >>> 16) & 0xFF);
        b[off + 2] = (byte) ((val >>> 8) & 0xFF);
        b[off + 3] = (byte) (val & 0xFF);
    }

    private static void writeUint32(byte[] b, int off, long val) {
        writeInt32(b, off, (int) (val & 0xFFFFFFFFL));
    }
}
