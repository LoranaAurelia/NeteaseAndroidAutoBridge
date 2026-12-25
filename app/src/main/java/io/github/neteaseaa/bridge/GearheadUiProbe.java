package io.github.neteaseaa.bridge;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** On-demand, bounded view-tree diagnostics; never hooks drawing or polls frames. */
final class GearheadUiProbe {
    private static final int MAX_NODES = 500;
    private static final int MAX_DEPTH = 20;
    private static final List<WeakReference<Activity>> ACTIVITIES = new ArrayList<>();
    private static final List<WeakReference<View>> ROOT_VIEWS = new ArrayList<>();

    private GearheadUiProbe() {}

    static void install(Context context) {
        try {
            Class<?> viewRootClass = XposedHelpers.findClass("android.view.ViewRootImpl", null);
            XposedBridge.hookAllMethods(viewRootClass, "setView", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable() || param.args.length == 0
                            || !(param.args[0] instanceof View)) return;
                    View root = (View) param.args[0];
                    synchronized (ROOT_VIEWS) {
                        ROOT_VIEWS.add(new WeakReference<>(root));
                        if (ROOT_VIEWS.size() > 32) {
                            ROOT_VIEWS.removeIf(reference -> reference.get() == null);
                        }
                    }
                }
            });
            XposedBridge.log("NeteaseAA: Gearhead window-root probe ready");
        } catch (Throwable failure) {
            XposedBridge.log("NeteaseAA: window-root probe unavailable: " + failure);
        }
        XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                Activity activity = (Activity) param.thisObject;
                synchronized (ACTIVITIES) {
                    ACTIVITIES.add(new WeakReference<>(activity));
                    if (ACTIVITIES.size() > 32) {
                        ACTIVITIES.removeIf(reference -> reference.get() == null);
                    }
                }
                XposedBridge.log("NeteaseAA: Gearhead activity resumed "
                        + activity.getClass().getName());
            }
        });
        IntentFilter filter = new IntentFilter(Protocol.ACTION_GEARHEAD_UI_PROBE);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ignored, Intent intent) {
                dump();
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
        XposedBridge.log("NeteaseAA: Gearhead on-demand UI probe ready");
    }

    private static void dump() {
        synchronized (ROOT_VIEWS) {
            XposedBridge.log("NeteaseAA: UI probe window roots=" + ROOT_VIEWS.size());
            int dumped = 0;
            for (WeakReference<View> reference : ROOT_VIEWS) {
                View root = reference.get();
                if (root == null || !root.isAttachedToWindow()) continue;
                XposedBridge.log("NeteaseAA: UI probe window root="
                        + GearheadHook.describe(root));
                walk(root, 0, new int[] {0});
                if (++dumped >= 8) break;
            }
        }
        synchronized (ACTIVITIES) {
            XposedBridge.log("NeteaseAA: UI probe activities=" + ACTIVITIES.size());
            for (WeakReference<Activity> reference : ACTIVITIES) {
                Activity activity = reference.get();
                if (activity == null || activity.isDestroyed()) continue;
                View root = activity.getWindow() == null
                        ? null : activity.getWindow().getDecorView();
                XposedBridge.log("NeteaseAA: UI probe activity="
                        + activity.getClass().getName() + " root="
                        + GearheadHook.describe(root));
                if (root != null) walk(root, 0, new int[] {0});
            }
        }
    }

    private static void walk(View view, int depth, int[] count) {
        if (depth > MAX_DEPTH || count[0] >= MAX_NODES) return;
        count[0]++;
        String description = GearheadHook.describe(view);
        XposedBridge.log("NeteaseAA: UI probe depth=" + depth
                + " visible=" + (view.getVisibility() == View.VISIBLE)
                + " size=" + view.getWidth() + "x" + view.getHeight()
                + " view=" + description);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount() && count[0] < MAX_NODES; i++) {
                walk(group.getChildAt(i), depth + 1, count);
            }
        }
    }
}
