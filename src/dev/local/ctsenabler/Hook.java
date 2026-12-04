package dev.local.ctsenabler;

import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import android.os.Process;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * Enables Circle to Search via long-press on the nav handle on AOSP-based ROMs.
 *  1. system_server: lets the AOSP launcher pass the ACCESS_CONTEXTUAL_SEARCH check
 *     (Launcher3 calls ContextualSearchManager but doesn't request the permission).
 *  2. Google app: reports a Pixel 9 so its server-gated Circle to Search ("omni") turns on.
 */
public class Hook implements IXposedHookLoadPackage {
    private static final String TAG = "CtsEnabler: ";
    private static final String PERM = "android.permission.ACCESS_CONTEXTUAL_SEARCH";
    private static final String[] ALLOWED_CALLERS = { "com.android.launcher3" };
    private static final String GSA = "com.google.android.googlequicksearchbox";

    private static final Map<String, String> PROPS = new HashMap<>();
    static {
        PROPS.put("ro.product.manufacturer", "Google");
        PROPS.put("ro.product.brand", "google");
        PROPS.put("ro.product.model", "Pixel 9");
        PROPS.put("ro.product.device", "tokay");
        PROPS.put("ro.product.name", "tokay");
        PROPS.put("ro.product.board", "tokay");
        PROPS.put("ro.hardware", "tokay");
        PROPS.put("ro.build.fingerprint", "google/tokay/tokay:17/CP4A.261205.008.B2/16937301:user/release-keys");
    }

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) throws Throwable {
        if ("android".equals(lpparam.packageName) && "android".equals(lpparam.processName)) {
            hookSystemServer(lpparam.classLoader);
        } else if (GSA.equals(lpparam.packageName)) {
            spoofPixel(lpparam.classLoader);
        }
    }

    private static boolean isAllowedCaller(PackageManager pm, int uid) {
        String[] pkgs = pm.getPackagesForUid(uid);
        if (pkgs == null) return false;
        for (String p : pkgs) for (String a : ALLOWED_CALLERS) if (a.equals(p)) return true;
        return false;
    }

    private static final String CSMS = "com.android.server.contextualsearch.ContextualSearchManagerService";
    private static volatile PackageManager sPm;

    /** True if the current binder caller is an allowed launcher. Must run on the binder thread. */
    private static boolean callerAllowed(Object service) {
        int uid = Binder.getCallingUid();
        if (uid == Process.myUid()) return false; // not an incoming IPC
        long id = Binder.clearCallingIdentity();
        try {
            PackageManager pm = sPm;
            if (pm == null && service != null) {
                Method m = Class.forName("com.android.server.SystemService", false,
                        service.getClass().getClassLoader()).getDeclaredMethod("getContext");
                m.setAccessible(true);
                pm = sPm = ((android.content.Context) m.invoke(service)).getPackageManager();
            }
            return pm != null && isAllowedCaller(pm, uid);
        } catch (Throwable t) {
            XposedBridge.log(t);
            return false;
        } finally {
            Binder.restoreCallingIdentity(id);
        }
    }

    private static void deoptimize(Member m) {
        try {
            XposedBridge.class.getMethod("deoptimizeMethod", Member.class).invoke(null, m);
        } catch (Throwable ignored) { /* framework without deoptimizeMethod */ }
    }

    private void hookSystemServer(ClassLoader cl) {
        // Primary: skip ContextualSearchManagerService.enforcePermission(String) for allowed callers.
        // Hooking the method itself keeps JIT from inlining it into callers.
        try {
            Class<?> svc = Class.forName(CSMS, false, cl);
            XposedHelpers.findAndHookMethod(CSMS, cl, "enforcePermission", String.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (callerAllowed(param.thisObject)) param.setResult(null);
                }
            });
            XposedHelpers.findAndHookMethod(CSMS, cl, "-$$Nest$menforcePermission", svc, String.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (callerAllowed(param.args[0])) param.setResult(null);
                }
            });
            for (Class<?> c : svc.getDeclaredClasses()) {
                for (Method m : c.getDeclaredMethods()) {
                    if (m.getName().startsWith("startContextualSearch")) deoptimize(m);
                }
            }
            XposedBridge.log(TAG + "enforcePermission hooks installed");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "enforcePermission hook failed");
            XposedBridge.log(t);
        }
        // Fallback: the permission check itself, narrowed to this one permission + allowed callers.
        try {
            XposedHelpers.findAndHookMethod("android.app.ContextImpl", cl, "checkCallingPermission",
                    String.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!PERM.equals(param.args[0])) return;
                    int uid = Binder.getCallingUid();
                    if (uid == Process.myUid()) return;
                    long id = Binder.clearCallingIdentity();
                    try {
                        PackageManager pm = ((android.content.Context) param.thisObject).getPackageManager();
                        if (isAllowedCaller(pm, uid)) param.setResult(PackageManager.PERMISSION_GRANTED);
                    } catch (Throwable t) {
                        XposedBridge.log(t);
                    } finally {
                        Binder.restoreCallingIdentity(id);
                    }
                }
            });
            XposedBridge.log(TAG + "checkCallingPermission hook installed");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "checkCallingPermission hook failed");
            XposedBridge.log(t);
        }
    }

    private void spoofPixel(ClassLoader cl) {
        try {
            XposedHelpers.setStaticObjectField(Build.class, "MANUFACTURER", PROPS.get("ro.product.manufacturer"));
            XposedHelpers.setStaticObjectField(Build.class, "BRAND", PROPS.get("ro.product.brand"));
            XposedHelpers.setStaticObjectField(Build.class, "MODEL", PROPS.get("ro.product.model"));
            XposedHelpers.setStaticObjectField(Build.class, "DEVICE", PROPS.get("ro.product.device"));
            XposedHelpers.setStaticObjectField(Build.class, "PRODUCT", PROPS.get("ro.product.name"));
            XposedHelpers.setStaticObjectField(Build.class, "BOARD", PROPS.get("ro.product.board"));
            XposedHelpers.setStaticObjectField(Build.class, "HARDWARE", PROPS.get("ro.hardware"));
            XposedHelpers.setStaticObjectField(Build.class, "FINGERPRINT", PROPS.get("ro.build.fingerprint"));

            XC_MethodHook propHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    String v = PROPS.get((String) param.args[0]);
                    if (v != null) param.setResult(v);
                }
            };
            XposedHelpers.findAndHookMethod("android.os.SystemProperties", cl, "get", String.class, propHook);
            XposedHelpers.findAndHookMethod("android.os.SystemProperties", cl, "get", String.class, String.class, propHook);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "GSA spoof failed");
            XposedBridge.log(t);
        }
    }
}
