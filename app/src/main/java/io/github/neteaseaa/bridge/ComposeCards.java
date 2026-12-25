package io.github.neteaseaa.bridge;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import de.robv.android.xposed.*;
import java.lang.reflect.*;
import java.util.*;

/** DEX-resolved AA adapter. Keep the host pager, page keys, gestures and card clipping. */
final class ComposeCards {
    private static final Map<Object, Object> models = new WeakHashMap<>();
    private static boolean logged;
    private static int observations;
    private static Class<?> type(ClassLoader loader, String name) throws Exception {
        return Class.forName(name, false, loader);
    }

    static void install(ClassLoader loader, Context context, String[] m) throws Exception {
        Class<?> callback=type(loader,m[3]), composer=type(loader,m[1]), modifier=type(loader,m[2]);
        Method view=type(loader,m[23]).getDeclaredMethod(m[24],callback,modifier,callback,composer,int.class,int.class);
        Object empty=modifier.getField(m[14]).get(null);
        Object fill=type(loader,m[15]).getDeclaredMethod(m[16],modifier,float.class).invoke(null,empty,1f);
        Object unit=type(loader,m[11]).getField(m[12]).get(null);
        Class<?> page=type(loader,m[0]), host=type(loader,m[17]);
        Method render=page.getMethod("invoke",Object.class,Object.class,Object.class);
        Field index=page.getField(m[5]), suggestion=page.getField(m[4]), players=page.getField(m[6]);
        Field pager=page.getField(m[8]), owner=host.getField(m[18]), model=host.getField(m[19]);
        Field component=type(loader,m[9]).getField(m[10]);
        Method source=type(loader,m[20]).getMethod(m[21]);
        Method value=type(loader,m[22]).getMethod("e");
        if(view.getReturnType()!=void.class || !callback.isInterface() || !modifier.isInstance(fill)
                || component.getType()!=ComponentName.class || model.getType()!=source.getDeclaringClass()
                || pager.getType()!=owner.getType() || index.getType()!=int.class
                || suggestion.getType()!=int.class || !List.class.isAssignableFrom(players.getType()))
            throw new IllegalArgumentException("AA adapter signature");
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
