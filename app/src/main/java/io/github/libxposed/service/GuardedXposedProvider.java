package io.github.libxposed.service;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Process;

/** Preserves the libxposed 102.0.0 provider protocol, with an actual Binder UID gate.
 * The admitted deployment uses a privileged LSPosed daemon; unknown app-UID
 * framework transports are deliberately not trusted to receive remote settings.
 */
public final class GuardedXposedProvider extends ContentProvider {
    // Wire method from libxposed service 102.0.0 IXposedService.aidl.
    // The internal AIDL interface is not exported on the app compile classpath.
    private static final String SEND_BINDER = "SendBinder";

    @Override public boolean onCreate() {
        var ctx = getContext();
        if (ctx == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                && ctx.getApplicationInfo().targetSdkVersion >= Build.VERSION_CODES.R) {
            RemotePreferences.shouldNotifyCleared = true;
        }
        return true;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        // Check the real Binder caller before touching attacker-controlled extras.
        int uid = Binder.getCallingUid();
        if (uid != 0 && uid != Process.SYSTEM_UID) return null;
        if (!SEND_BINDER.equals(method) || arg != null || extras == null
                || extras.size() != 1 || !extras.containsKey("binder")) return null;
        IBinder binder = extras.getBinder("binder");
        if (binder == null || !binder.isBinderAlive()) return null;
        XposedServiceHelper.onBinderReceived(binder);
        return new Bundle();
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
