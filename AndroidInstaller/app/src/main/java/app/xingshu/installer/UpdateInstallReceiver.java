package app.xingshu.installer;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.lang.ref.WeakReference;

/**
 * Receives Android PackageInstaller.Session commit callbacks for self-updates.
 * Staging the verified APK directly into PackageInstaller avoids ColorOS / OEM
 * ContentProvider URI staging failures ("安装包已损坏").
 */
public final class UpdateInstallReceiver extends BroadcastReceiver {
    interface Listener {
        void onInstallSucceeded();
        void onInstallCancelled();
        void onInstallFailed(int status, String message);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile WeakReference<Activity> activeActivity = new WeakReference<>(null);
    private static volatile WeakReference<Listener> activeListener = new WeakReference<>(null);

    static void bindHost(Activity activity, Listener listener) {
        activeActivity = new WeakReference<>(activity);
        activeListener = new WeakReference<>(listener);
    }

    @SuppressWarnings("deprecation")
    private static Intent extractConfirmIntent(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
        }
        return intent.getParcelableExtra(Intent.EXTRA_INTENT);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        if (msg == null) msg = "";

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = extractConfirmIntent(intent);
            if (confirm == null) {
                notifyFailure(status, "系统安装确认页面缺失");
                return;
            }
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Activity host = activeActivity.get();
            try {
                if (host != null && !host.isFinishing() && !host.isDestroyed()) {
                    host.startActivity(confirm);
                } else {
                    context.startActivity(confirm);
                }
            } catch (Exception e) {
                notifyFailure(status, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
            return;
        }

        if (status == PackageInstaller.STATUS_SUCCESS) {
            Listener l = activeListener.get();
            if (l != null) MAIN.post(l::onInstallSucceeded);
            return;
        }

        if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            Listener l = activeListener.get();
            if (l != null) MAIN.post(l::onInstallCancelled);
            return;
        }

        notifyFailure(status, msg);
    }

    private static void notifyFailure(int status, String message) {
        Listener l = activeListener.get();
        if (l != null) {
            MAIN.post(() -> l.onInstallFailed(status, message == null ? "" : message));
        }
    }
}
