package eu.faircode.netguard;

/*
    This file is part of NetGuard.

    NetGuard is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    NetGuard is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with NetGuard.  If not, see <http://www.gnu.org/licenses/>.

    Copyright 2015-2026 by Marcel Bokhorst (M66B)
*/

// JNI host for the NetGard native engine (app/src/main/jni/netguard).
// The native code resolves Java_eu_faircode_netguard_ServiceSinkhole_*
// symbols by name and calls back into this class (isAddressAllowed,
// logPacket, dnsResolved, isDomainBlocked, getUidQ, accountUsage,
// nativeExit, nativeError, protect). The native method declarations and
// the getUidQ implementation below are copied from NetGard's
// ServiceSinkhole.java; the callback defaults are no-ops (null/false)
// for the features that have no counterpart in this app (packet log
// database, DNS cache, hosts file). The subclass in this app
// (FirewallVpnService) overrides isAddressAllowed/accountUsage/
// nativeExit with this app's per-uid Wi-Fi/mobile and IP rules.
import android.annotation.TargetApi;
import android.net.ConnectivityManager;
import android.net.VpnService;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import java.net.InetSocketAddress;

public class ServiceSinkhole extends VpnService {
    private static final String TAG = "NetGuard.ServiceSinkhole";

    private static final boolean NATIVE_LOADED;

    static {
        boolean loaded;
        try {
            System.loadLibrary("netguard");
            loaded = true;
        } catch (Throwable t) {
            // A missing/broken native library must never take the whole
            // process down: this class backs the exported VPN service,
            // so a class-init failure here crashes the app at launch
            // whenever the firewall auto-starts.
            Log.e(TAG, "Failed to load native library 'netguard'", t);
            loaded = false;
        }
        NATIVE_LOADED = loaded;
    }

    protected static boolean isNativeLoaded() {
        return NATIVE_LOADED;
    }

    protected long jniContext = 0;
    protected final Object jniLock = new Object();

    protected native long jni_init(int sdk);

    protected native void jni_start(long context, int loglevel);

    protected native void jni_run(long context, int tun, boolean fwd53, int rcode);

    protected native void jni_stop(long context);

    protected native void jni_clear(long context);

    protected native int jni_get_mtu();

    protected native int[] jni_get_stats(long context);

    // Addition in this app for live traffic polling (see netguard.c)
    protected native long jni_get_traffic(long context);

    protected native void jni_done(long context);

    // Helper for Kotlin subclasses: Kotlin reports "Constructor of the
    // inner class 'Builder' can only be called with a receiver of the
    // containing class" for VpnService.Builder() called from a
    // VpnService subclass, so the Builder is created here in Java.
    protected Builder newVpnBuilder() {
        return new Builder();
    }

    // Copied from NetGard ServiceSinkhole.onCreate (native init part)
    protected void createJniContext() {
        if (!NATIVE_LOADED) {
            Log.e(TAG, "Native library unavailable; skipping JNI init");
            return;
        }
        if (jniContext != 0) {
            Log.w(TAG, "Create with context=" + jniContext);
            jni_stop(jniContext);
            synchronized (jniLock) {
                jni_done(jniContext);
                jniContext = 0;
            }
        }

        jniContext = jni_init(Build.VERSION.SDK_INT);
        Log.i(TAG, "Created context=" + jniContext);
    }

    // Copied from NetGard ServiceSinkhole.onDestroy (native part)
    protected void destroyJniContext() {
        Log.i(TAG, "Destroy context=" + jniContext);
        synchronized (jniLock) {
            if (jniContext != 0) {
                jni_done(jniContext);
                jniContext = 0;
            }
        }
    }

    // Called from native code
    public Allowed isAddressAllowed(Packet packet) {
        return null;
    }

    // Called from native code
    public void accountUsage(Usage usage) {
    }

    // Called from native code
    public void logPacket(Packet packet) {
    }

    // Called from native code
    public void dnsResolved(ResourceRecord rr) {
    }

    // Called from native code
    public boolean isDomainBlocked(String name) {
        return false;
    }

    // Called from native code
    public void nativeExit(String reason) {
        Log.w(TAG, "Native exit reason=" + reason);
    }

    // Called from native code
    public void nativeError(int error, String message) {
        Log.w(TAG, "Native error " + error + ": " + message);
    }

    // Called from native code (copied from NetGard ServiceSinkhole.getUidQ)
    @TargetApi(Build.VERSION_CODES.Q)
    protected int getUidQ(int version, int protocol, String saddr, int sport, String daddr, int dport) {
        if (protocol != 6 /* TCP */ && protocol != 17 /* UDP */)
            return Process.INVALID_UID;

        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null)
            return Process.INVALID_UID;

        InetSocketAddress local = new InetSocketAddress(saddr, sport);
        InetSocketAddress remote = new InetSocketAddress(daddr, dport);

        int uid = cm.getConnectionOwnerUid(protocol, local, remote);
        // Debug level: getUidQ runs for every new TCP/UDP session.
        Log.d(TAG, "Get uid local=" + local + " remote=" + remote + " uid=" + uid);
        return uid;
    }
}
