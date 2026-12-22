package local.pma120.colorback;
import android.content.*;
import android.os.Handler;
import java.lang.reflect.Proxy;

public class TraceCheck {
    private static int checks;
    private static void ok(boolean condition) { if (!condition) throw new AssertionError("trace " + checks); checks++; }
    static String session() { return (System.currentTimeMillis()+85000) + "_" + "ab".repeat(16); }
    static SharedPreferences setting(String value) {
        return (SharedPreferences) Proxy.newProxyInstance(TraceCheck.class.getClassLoader(),new Class[]{SharedPreferences.class},
                (o,m,a)->{ if (!m.getName().equals("getString") || !a[0].equals(Trace.KEY)) throw new AssertionError(m); return value; });
    }
    public static void main(String[] args) {
        Trace t = new Trace(); Context app = new Context(); String s = session();
        for (String bad : new String[]{null, "", "invalid", "1000000000000" + s.substring(13), "9999999999999" + s.substring(13)}) {
            t.update(setting(bad)); ok(!t.active()); t.emit(app, Trace.CHAT);
        }
        Handler.advance(0); ok(app.events.isEmpty());
        t.update(setting(s)); ok(t.active());
        t.emit(app, Trace.HOME); t.update(setting("")); Handler.advance(0); ok(app.events.isEmpty());
        t.update(setting(s)); t.emit(app,-1); t.emit(app,300); t.emit(app,Trace.LIGHT); Handler.advance(0);
        ok(app.events.size()==1); Intent i=app.events.get(0);
        ok(i.pkg.equals(Trace.PKG) && i.action.equals(Trace.action(s)) && i.flags==Intent.FLAG_RECEIVER_REGISTERED_ONLY);
        ok(i.key.equals(Trace.EVENT) && i.code==Trace.LIGHT);
        ok(Trace.route(1,false)==Trace.NO_TARGET && Trace.route(1,true)==Trace.NATIVE);
        ok(Trace.route(100,false)==Trace.CANCEL && Trace.route(4,false)==Trace.APP);
        System.out.println(checks+" diagnostic boundary assertions passed");
    }
}
