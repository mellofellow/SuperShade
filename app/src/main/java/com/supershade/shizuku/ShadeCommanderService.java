package com.supershade.shizuku;

import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;
import androidx.annotation.Keep;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Keep
public class ShadeCommanderService extends IShadeCommander.Stub {

    @Keep
    public ShadeCommanderService() {
    }

    @Keep
    public ShadeCommanderService(Context context) {
    }

    @Override
    public boolean exec(String[] cmd) {
        try {
            Process process = new ProcessBuilder(cmd).start();
            try {
                return process.waitFor() == 0;
            } finally {
                process.getInputStream().close();
                process.getErrorStream().close();
                process.getOutputStream().close();
                process.destroy();
            }
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public String execForOutput(String[] cmd) {
        try {
            Process process = new ProcessBuilder(cmd).start();
            try {
                BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    if (sb.length() > 0) sb.append("\n");
                    sb.append(line);
                }
                return sb.toString().trim();
            } finally {
                process.getInputStream().close();
                process.getErrorStream().close();
                process.getOutputStream().close();
                process.destroy();
            }
        } catch (Exception e) {
            return "";
        }
    }

    // Returns 0 on success, >0 tethering error code, -1 exception, -2 timeout
    @Override
    public int stopWifiTethering() {
        try {
            IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String.class)
                    .invoke(null, "tethering");
            Object connector = Class.forName("android.net.ITetheringConnector$Stub")
                    .getMethod("asInterface", IBinder.class)
                    .invoke(null, binder);

            CountDownLatch latch = new CountDownLatch(1);
            AtomicInteger result = new AtomicInteger(-2);
            Binder receiver = new Binder() {
                @Override
                protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                        throws RemoteException {
                    if (code != IBinder.FIRST_CALL_TRANSACTION) {
                        return super.onTransact(code, data, reply, flags);
                    }
                    data.enforceInterface("android.net.IIntResultListener");
                    result.set(data.readInt());
                    latch.countDown();
                    return true;
                }
            };

            Class<?> listenerClass = Class.forName("android.net.IIntResultListener");
            Object listener = Proxy.newProxyInstance(
                    listenerClass.getClassLoader(),
                    new Class<?>[] { listenerClass },
                    (proxy, method, args) ->
                            method.getName().equals("asBinder") ? receiver : null);

            Class.forName("android.net.ITetheringConnector")
                    .getMethod("stopTethering", int.class, String.class, String.class, listenerClass)
                    .invoke(connector, 0 /* Wi-Fi */, "com.android.shell", null, listener);

            latch.await(3, TimeUnit.SECONDS);
            return result.get();
        } catch (Exception e) {
            Log.e("SuperShade", "stopWifiTethering failed", e);
            return -1;
        }
    }
   
    public void destroy() {
        System.exit(0);
    }
}
