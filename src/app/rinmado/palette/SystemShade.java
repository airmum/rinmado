package app.rinmado.palette;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

/** Invoked only from an explicit gesture in the foreground activity. No event subscription. */
public final class SystemShade extends AccessibilityService {
    private static SystemShade connected;
    @Override protected void onServiceConnected(){connected=this;}
    private void detach(){if(connected==this)connected=null;}
    @Override public boolean onUnbind(Intent intent){detach();return super.onUnbind(intent);}
    @Override public void onDestroy(){detach();super.onDestroy();}
    @Override public void onAccessibilityEvent(AccessibilityEvent ignored){}
    @Override public void onInterrupt(){}
    static boolean available(){return connected!=null;}
    static boolean open(){
        var service=connected;
        if(service==null)return false;
        try{return service.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);}
        catch(RuntimeException unavailable){return false;}
    }
}
