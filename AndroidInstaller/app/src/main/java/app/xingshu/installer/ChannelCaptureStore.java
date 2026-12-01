package app.xingshu.installer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory thread-safe bus between {@link ChannelPacketCaptureVpnService} and UI controllers.
 * Captured SDK tokens are kept strictly in RAM and never written to disk or logcat.
 */
final class ChannelCaptureStore {
    interface Listener {
        void onCaptureStateChanged();
    }

    private static final Object LOCK = new Object();
    private static final Map<String, BnSdkTokenExtractor.ChannelToken> TOKENS = new LinkedHashMap<>();
    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private static volatile boolean running = false;
    private static volatile String statusText = "";
    private static volatile int inspectedRequests = 0;

    private ChannelCaptureStore() { }

    static void addListener(Listener listener) {
        if (listener != null) LISTENERS.addIfAbsent(listener);
    }

    static void removeListener(Listener listener) {
        if (listener != null) LISTENERS.remove(listener);
    }

    static boolean isRunning() {
        return running;
    }

    static String statusText() {
        return statusText;
    }

    static int inspectedRequests() {
        return inspectedRequests;
    }

    static void setRunning(boolean active, String status) {
        synchronized (LOCK) {
            running = active;
            if (status != null) statusText = status;
            if (active) inspectedRequests = 0;
        }
        notifyListeners();
    }

    static void setStatus(String status) {
        synchronized (LOCK) {
            statusText = status == null ? "" : status;
        }
        notifyListeners();
    }

    static void recordInspectedRequest() {
        synchronized (LOCK) {
            inspectedRequests++;
        }
        notifyListeners();
    }

    static void addCapturedToken(BnSdkTokenExtractor.ChannelToken token) {
        if (token == null || token.sdkToken == null || token.sdkToken.isEmpty()) return;
        synchronized (LOCK) {
            String key = token.platform + ":" + token.appId;
            TOKENS.remove(key);
            TOKENS.put(key, token);
            statusText = "已通过通用抓包捕获「" + token.label + "」登录票据，可直接登录星枢或绑定 QQ。";
        }
        notifyListeners();
    }

    static List<BnSdkTokenExtractor.ChannelToken> snapshotTokens() {
        synchronized (LOCK) {
            List<BnSdkTokenExtractor.ChannelToken> list = new ArrayList<>(TOKENS.values());
            java.util.Collections.reverse(list);
            return list;
        }
    }

    static void clearTokens() {
        synchronized (LOCK) {
            TOKENS.clear();
        }
        notifyListeners();
    }

    private static void notifyListeners() {
        for (Listener listener : LISTENERS) {
            try {
                listener.onCaptureStateChanged();
            } catch (Exception ignored) { }
        }
    }
}
