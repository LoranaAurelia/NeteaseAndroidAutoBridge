package io.github.neteaseaa.bridge;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import de.robv.android.xposed.*;
import java.lang.reflect.*;
import java.util.*;

/** AA 182664664 only. Keep the host pager, page keys, gestures and card clipping. */
final class ComposeCards {
    private static final Map<Object, Object> models = new WeakHashMap<>();
    private static boolean logged;
    private static int observations;
    private static Class<?> type(ClassLoader loader, String name) throws Exception {
        return Class.forName(name, false, loader);
    }

    static void install(ClassLoader loader, Context context) throws Exception {
        Class<?> callback = type(loader,"agen"), composer = type(loader,"cae");
        Class<?> modifier = type(loader,"clv");
        Method view = type(loader,"dsl").getDeclaredMethod("b",callback,modifier,callback,composer,int.class,int.class);
        Object empty = modifier.getField("g").get(null);
        Object fill = type(loader,"ayq").getDeclaredMethod("c",modifier,float.class).invoke(null,empty,1f);
        Object unit = type(loader,"agas").getField("a").get(null);
        Class<?> page = type(loader,"ocg"), host = type(loader,"ocd");
        Method render = page.getMethod("invoke",Object.class,Object.class,Object.class);
        Field index = page.getField("a"), suggestion = page.getField("b"), players = page.getField("e");
        Field pager = page.getField("k"), owner = host.getField("e"), model = host.getField("f");
        Field component = type(loader,"oem").getField("b");
        Method source = type(loader,"odl").getMethod("k");
        Method value = type(loader,"ewi").getMethod("e");
        Object factory = Proxy.newProxyInstance(loader,new Class<?>[]{callback},(proxy,method,args)->{
                switch (method.getName()) {
                    case "invoke": return new LyricsOverlayView((Context)args[0]);
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    default: return "CloudMusicCardFactory";
                }
            });
        XposedBridge.hookMethod(host.getMethod("invoke",Object.class,Object.class,Object.class),new XC_MethodHook(){
            @Override protected void beforeHookedMethod(MethodHookParam p) throws Throwable {
                models.put(owner.get(p.thisObject),model.get(p.thisObject));
            }
        });
        XposedBridge.hookMethod(render,new XC_MethodHook(){
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    Object card=p.thisObject;
                    int pos=index.getInt(card);
                    if(pos==suggestion.getInt(card)) return;
                    List<?> list=(List<?>)players.get(card);
                    ComponentName app=null;
                    if (pos>=0 && pos<list.size()) {
                        app=(ComponentName)component.get(list.get(pos));
                    } else {
                        Object vm=models.get(pager.get(card));
                        if (vm!=null) app=(ComponentName)value.invoke(source.invoke(vm));
                        if (app==null && list.size()==1) app=(ComponentName)component.get(list.get(0));
                    }
                    boolean ours=app!=null && (Protocol.NETEASE_PACKAGE.equals(app.getPackageName())
                            || Protocol.BRIDGE_PACKAGE.equals(app.getPackageName()));
                    if (observations++<20) XposedBridge.log("NeteaseAA: Compose page="+pos+
                            " players="+list.size()+" cloud="+ours);
                    if (!ours || !composer.isInstance(p.args[1])) return;
                    // Host AndroidView overload. Default only the update callback.
                    view.invoke(null,factory,fill,null,p.args[1],0,4);
                    p.setResult(unit);
                } catch (Throwable error) {
                    if (!logged) {
                        logged=true;
                        XposedBridge.log("NeteaseAA: page fallback "+error);
                    }
                }
            }
        });
        XposedBridge.log("NeteaseAA: Compose adapter ready "+Application.getProcessName());
    }
}
