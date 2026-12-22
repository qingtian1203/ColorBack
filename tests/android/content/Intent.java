package android.content;
public class Intent {
    public static final int FLAG_RECEIVER_REGISTERED_ONLY = 0x40000000;
    public final String action;
    public String pkg,key;
    public int flags,code;
    public Intent(String action) { this.action=action; }
    public Intent setPackage(String pkg) { this.pkg=pkg; return this; }
    public Intent addFlags(int f) { flags|=f; return this; }
    public Intent putExtra(String key,int value) { this.key=key; code=value; return this; }
}
