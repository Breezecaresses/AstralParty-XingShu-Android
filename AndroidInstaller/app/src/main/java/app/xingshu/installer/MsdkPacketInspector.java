package app.xingshu.installer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Transparent HTTP/1.1 stream relay and passive BnSdk {@code /account/authorize} token extractor.
 * Relays exact verbatim bytes between the game client and official {@code m-sdk.feimogames.com}
 * while inspecting an in-memory decoded copy for {@code app_id} and {@code accessToken}.
 */
final class MsdkPacketInspector {
    private static final int MAX_HEADER_BYTES = 64 * 1024;
    private static final int MAX_INSPECT_BODY_BYTES = 256 * 1024;
    private static final int MAX_RELAY_BODY_BYTES = 2 * 1024 * 1024;

    private static final Pattern JSON_TOKEN_PATTERN = Pattern.compile(
        "(?i)\"access_?token\"\\s*:\\s*\"([A-Za-z0-9_.=-]{40,4096})\""
    );
    private static final Pattern JSON_APP_ID_PATTERN = Pattern.compile(
        "(?i)\"app_?id\"\\s*:\\s*\"?([0-9]{6,16})\"?"
    );
    private static final Pattern JSON_USER_NAME_PATTERN = Pattern.compile(
        "(?i)\"(?:user_name|user_id|userId|uid)\"\\s*:\\s*\"([^\"]{1,64})\""
    );

    interface TokenCallback {
        void onRequestInspected(String path);
        void onTokenCaptured(BnSdkTokenExtractor.ChannelToken token);
    }

    static final class HttpMessage {
        final String startLine;
        final Map<String, String> headers;
        final byte[] rawHeaderBytes;
        final byte[] rawBodyBytes;
        final byte[] decodedBodyBytes;
        final boolean chunked;

        HttpMessage(String startLine, Map<String, String> headers, byte[] rawHeaderBytes,
                    byte[] rawBodyBytes, byte[] decodedBodyBytes, boolean chunked) {
            this.startLine = startLine;
            this.headers = headers;
            this.rawHeaderBytes = rawHeaderBytes;
            this.rawBodyBytes = rawBodyBytes;
            this.decodedBodyBytes = decodedBodyBytes;
            this.chunked = chunked;
        }
    }

    private MsdkPacketInspector() { }

    static void relayHttpStream(
        InputStream clientIn,
        OutputStream clientOut,
        InputStream upstreamIn,
        OutputStream upstreamOut,
        String fallbackAppId,
        TokenCallback callback
    ) throws IOException {
        for (int exchanges = 0; exchanges < 32; exchanges++) {
            HttpMessage req = readHttpMessage(clientIn, true, "");
            if (req == null) return;

            upstreamOut.write(req.rawHeaderBytes);
            if (req.rawBodyBytes.length > 0) {
                upstreamOut.write(req.rawBodyBytes);
            }
            upstreamOut.flush();

            String method = extractMethod(req.startLine);
            String path = extractPath(req.startLine);
            if (callback != null) {
                callback.onRequestInspected(path);
            }

            HttpMessage resp = readHttpMessage(upstreamIn, false, method);
            if (resp == null) return;

            clientOut.write(resp.rawHeaderBytes);
            if (resp.rawBodyBytes.length > 0) {
                clientOut.write(resp.rawBodyBytes);
            }
            clientOut.flush();

            try {
                if (shouldInspect(path, resp.decodedBodyBytes)) {
                    byte[] reqUnzipped = gunzipIfNeeded(req.decodedBodyBytes, req.headers.get("content-encoding"));
                    byte[] respUnzipped = gunzipIfNeeded(resp.decodedBodyBytes, resp.headers.get("content-encoding"));
                    String reqText = new String(reqUnzipped, StandardCharsets.UTF_8);
                    String respText = new String(respUnzipped, StandardCharsets.UTF_8);
                    BnSdkTokenExtractor.ChannelToken tok = inspectExchange(path, reqText, respText, fallbackAppId);
                    if (tok != null && callback != null) {
                        callback.onTokenCaptured(tok);
                    }
                }
            } catch (Exception ignored) { }

            if (isConnectionClose(req.headers) || isConnectionClose(resp.headers)) {
                return;
            }
        }
    }

    static boolean shouldInspect(String path, byte[] decodedRespBody) {
        if (path != null) {
            String low = path.toLowerCase(Locale.ROOT);
            if (low.contains("/account/authorize") || low.contains("authorize") || low.contains("login")) {
                return true;
            }
        }
        if (decodedRespBody != null && decodedRespBody.length > 0 && decodedRespBody.length <= MAX_INSPECT_BODY_BYTES) {
            String preview = new String(decodedRespBody, StandardCharsets.ISO_8859_1);
            if (preview.contains("accessToken") || preview.contains("access_token")) {
                return true;
            }
        }
        return false;
    }

    static BnSdkTokenExtractor.ChannelToken inspectExchange(
        String requestPath,
        String requestBody,
        String responseBody,
        String fallbackAppId
    ) {
        if (responseBody == null || responseBody.trim().isEmpty()) return null;

        String appId = firstNonEmpty(
            extractFormParam(requestBody, "app_id"),
            extractFormParam(requestBody, "appid"),
            extractQueryParam(requestPath, "app_id"),
            extractQueryParam(requestPath, "appid"),
            extractJsonRegex(requestBody, JSON_APP_ID_PATTERN),
            extractJsonRegex(responseBody, JSON_APP_ID_PATTERN),
            fallbackAppId
        );

        String accessToken = "";
        String userId = "";

        String trimmedResp = responseBody.trim();
        if (trimmedResp.startsWith("{")) {
            try {
                Map<String, Object> root = MiniJson.parseObject(trimmedResp);
                Object contentObj = root.get("content");
                if (contentObj instanceof Map<?, ?>) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> content = (Map<String, Object>) contentObj;
                    userId = firstNonEmpty(
                        MiniJson.stringField(content, "user_name"),
                        MiniJson.stringField(content, "user_id"),
                        MiniJson.stringField(content, "uid")
                    );
                    Object dataObj = content.get("data");
                    if (dataObj instanceof Map<?, ?>) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> data = (Map<String, Object>) dataObj;
                        accessToken = firstNonEmpty(
                            MiniJson.stringField(data, "accessToken"),
                            MiniJson.stringField(data, "access_token")
                        );
                    }
                    if (accessToken.isEmpty()) {
                        accessToken = firstNonEmpty(
                            MiniJson.stringField(content, "accessToken"),
                            MiniJson.stringField(content, "access_token")
                        );
                    }
                }
                if (accessToken.isEmpty()) {
                    Object dataObj = root.get("data");
                    if (dataObj instanceof Map<?, ?>) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> data = (Map<String, Object>) dataObj;
                        accessToken = firstNonEmpty(
                            MiniJson.stringField(data, "accessToken"),
                            MiniJson.stringField(data, "access_token")
                        );
                    }
                }
                if (accessToken.isEmpty()) {
                    accessToken = firstNonEmpty(
                        MiniJson.stringField(root, "accessToken"),
                        MiniJson.stringField(root, "access_token")
                    );
                }
            } catch (Exception ignored) { }
        }

        if (accessToken.isEmpty()) {
            accessToken = extractJsonRegex(responseBody, JSON_TOKEN_PATTERN);
        }
        if (accessToken.isEmpty() || accessToken.length() < 40 || accessToken.endsWith("_sh")) {
            return null;
        }

        if (userId.isEmpty()) {
            userId = firstNonEmpty(
                extractJsonRegex(responseBody, JSON_USER_NAME_PATTERN),
                extractFormParam(requestBody, "userId"),
                extractFormParam(requestBody, "user_id"),
                extractFormParam(requestBody, "uid")
            );
        }
        return BnSdkTokenExtractor.classifyApp(appId, userId, accessToken);
    }

    static String extractFormParam(String body, String key) {
        if (body == null || body.isEmpty() || key == null || key.isEmpty()) return "";
        String[] pairs = body.split("&");
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = pair.substring(0, eq).trim();
            if (k.equalsIgnoreCase(key)) {
                String rawVal = pair.substring(eq + 1).trim();
                try {
                    return URLDecoder.decode(rawVal, "UTF-8").trim();
                } catch (Exception ignored) {
                    return rawVal;
                }
            }
        }
        return "";
    }

    static String extractQueryParam(String path, String key) {
        if (path == null) return "";
        int q = path.indexOf('?');
        if (q < 0 || q + 1 >= path.length()) return "";
        return extractFormParam(path.substring(q + 1), key);
    }

    static byte[] gunzipIfNeeded(byte[] body, String contentEncoding) {
        if (body == null || body.length < 2) return body == null ? new byte[0] : body;
        boolean headerGzip = contentEncoding != null && contentEncoding.toLowerCase(Locale.ROOT).contains("gzip");
        boolean magicGzip = (body[0] == (byte) 0x1f && body[1] == (byte) 0x8b);
        if (!headerGzip && !magicGzip) return body;
        try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(body));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = gis.read(buf)) > 0) {
                int take = Math.min(n, MAX_INSPECT_BODY_BYTES - total);
                if (take > 0) {
                    out.write(buf, 0, take);
                    total += take;
                }
                if (total >= MAX_INSPECT_BODY_BYTES) break;
            }
            return out.toByteArray();
        } catch (IOException ignored) {
            return body;
        }
    }

    static HttpMessage readHttpMessage(InputStream in, boolean isRequest, String requestMethod) throws IOException {
        ByteArrayOutputStream headerBuf = new ByteArrayOutputStream(512);
        int state = 0; // matches \r\n\r\n
        while (headerBuf.size() < MAX_HEADER_BYTES) {
            int b = in.read();
            if (b == -1) {
                if (headerBuf.size() == 0) return null;
                throw new EOFException("Unexpected EOF while reading HTTP headers");
            }
            headerBuf.write(b);
            if (state == 0 && b == '\r') state = 1;
            else if (state == 1 && b == '\n') state = 2;
            else if (state == 2 && b == '\r') state = 3;
            else if (state == 3 && b == '\n') break;
            else state = (b == '\r') ? 1 : 0;
        }
        byte[] rawHeaderBytes = headerBuf.toByteArray();
        String headerText = new String(rawHeaderBytes, StandardCharsets.ISO_8859_1);
        String[] lines = headerText.split("\r\n");
        if (lines.length == 0 || lines[0].trim().isEmpty()) {
            throw new IOException("Empty HTTP start line");
        }
        String startLine = lines[0].trim();
        Map<String, String> headers = new LinkedHashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) continue;
            String k = lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String v = lines[i].substring(colon + 1).trim();
            headers.put(k, v);
        }

        if (!isRequest) {
            int statusCode = parseStatusCode(startLine);
            if ("HEAD".equalsIgnoreCase(requestMethod)
                || (statusCode >= 100 && statusCode < 200)
                || statusCode == 204
                || statusCode == 304) {
                return new HttpMessage(startLine, headers, rawHeaderBytes, new byte[0], new byte[0], false);
            }
        }

        String te = headers.get("transfer-encoding");
        if (te != null && te.toLowerCase(Locale.ROOT).contains("chunked")) {
            ByteArrayOutputStream rawBody = new ByteArrayOutputStream();
            ByteArrayOutputStream decodedBody = new ByteArrayOutputStream();
            readChunkedBody(in, rawBody, decodedBody);
            return new HttpMessage(startLine, headers, rawHeaderBytes, rawBody.toByteArray(), decodedBody.toByteArray(), true);
        }

        String clStr = headers.get("content-length");
        if (clStr != null && !clStr.isEmpty()) {
            int cl;
            try {
                cl = Integer.parseInt(clStr.trim());
            } catch (NumberFormatException e) {
                throw new IOException("Invalid Content-Length: " + clStr);
            }
            if (cl < 0 || cl > MAX_RELAY_BODY_BYTES) {
                throw new IOException("Unsupported Content-Length: " + cl);
            }
            byte[] body = readExactly(in, cl);
            return new HttpMessage(startLine, headers, rawHeaderBytes, body, body, false);
        }

        if (isRequest) {
            return new HttpMessage(startLine, headers, rawHeaderBytes, new byte[0], new byte[0], false);
        }

        // Response without Content-Length or chunked: read until EOF (Connection: close semantics)
        ByteArrayOutputStream eofBody = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (eofBody.size() + n > MAX_RELAY_BODY_BYTES) {
                throw new IOException("HTTP response exceeds size cap");
            }
            eofBody.write(buf, 0, n);
        }
        byte[] body = eofBody.toByteArray();
        return new HttpMessage(startLine, headers, rawHeaderBytes, body, body, false);
    }

    private static void readChunkedBody(InputStream in, ByteArrayOutputStream rawOut, ByteArrayOutputStream decodedOut) throws IOException {
        while (true) {
            byte[] sizeLineBytes = readCrlfLine(in);
            rawOut.write(sizeLineBytes);
            String sizeLine = new String(sizeLineBytes, StandardCharsets.ISO_8859_1).trim();
            int semi = sizeLine.indexOf(';');
            if (semi >= 0) sizeLine = sizeLine.substring(0, semi).trim();
            int chunkSize;
            try {
                chunkSize = Integer.parseInt(sizeLine, 16);
            } catch (NumberFormatException e) {
                throw new IOException("Invalid chunk size: " + sizeLine);
            }
            if (chunkSize < 0 || rawOut.size() + chunkSize > MAX_RELAY_BODY_BYTES) {
                throw new IOException("Chunk size out of range: " + chunkSize);
            }
            if (chunkSize == 0) {
                while (true) {
                    byte[] trailer = readCrlfLine(in);
                    rawOut.write(trailer);
                    if (trailer.length <= 2) break; // empty CRLF ends trailers
                }
                return;
            }
            byte[] chunkData = readExactly(in, chunkSize);
            byte[] crlf = readExactly(in, 2);
            rawOut.write(chunkData);
            rawOut.write(crlf);
            if (decodedOut.size() < MAX_INSPECT_BODY_BYTES) {
                int take = Math.min(chunkData.length, MAX_INSPECT_BODY_BYTES - decodedOut.size());
                decodedOut.write(chunkData, 0, take);
            }
        }
    }

    private static byte[] readCrlfLine(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(64);
        int prev = -1;
        while (out.size() < 4096) {
            int b = in.read();
            if (b == -1) throw new EOFException("Unexpected EOF in chunked body");
            out.write(b);
            if (prev == '\r' && b == '\n') {
                return out.toByteArray();
            }
            prev = b;
        }
        throw new IOException("Chunk line too long");
    }

    private static byte[] readExactly(InputStream in, int len) throws IOException {
        byte[] buf = new byte[len];
        int off = 0;
        while (off < len) {
            int n = in.read(buf, off, len - off);
            if (n < 0) throw new EOFException("Unexpected EOF reading HTTP body");
            off += n;
        }
        return buf;
    }

    private static String extractMethod(String startLine) {
        int sp = startLine.indexOf(' ');
        return sp > 0 ? startLine.substring(0, sp) : "";
    }

    private static String extractPath(String startLine) {
        int sp1 = startLine.indexOf(' ');
        if (sp1 < 0) return "";
        int sp2 = startLine.indexOf(' ', sp1 + 1);
        return sp2 > sp1 ? startLine.substring(sp1 + 1, sp2) : startLine.substring(sp1 + 1);
    }

    private static int parseStatusCode(String startLine) {
        int sp1 = startLine.indexOf(' ');
        if (sp1 < 0) return 0;
        int sp2 = startLine.indexOf(' ', sp1 + 1);
        String code = sp2 > sp1 ? startLine.substring(sp1 + 1, sp2) : startLine.substring(sp1 + 1);
        try {
            return Integer.parseInt(code.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static boolean isConnectionClose(Map<String, String> headers) {
        String conn = headers.get("connection");
        return conn != null && conn.toLowerCase(Locale.ROOT).contains("close");
    }

    private static String extractJsonRegex(String text, Pattern pattern) {
        if (text == null || text.isEmpty()) return "";
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }
}
