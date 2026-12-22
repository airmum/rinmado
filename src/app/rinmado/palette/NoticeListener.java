package app.rinmado.palette;

import android.app.*;
import android.content.*;
import android.os.*;
import android.service.notification.*;
import java.util.*;

/** The service retains no notifications. The foreground UI pulls an allowed snapshot. */
public final class NoticeListener extends NotificationListenerService {
    static final String ENABLED="notice.enabled", APPS="notice.apps", TEXT="notice.text";
    static final String AUTO="notice.auto", KNOWN="notice.known";
    static final String QUIET="notice.quiet";
    static final boolean DEFAULT_QUIET=true;
    static final String SHOW_MUTED="notice.showDuringMute";
    static boolean includeNew(SharedPreferences p,Set<String> installed){
        if(installed.isEmpty() || !p.getBoolean(ENABLED,true))return false;
        if(PreviewPolicy.defaultsNeeded(p.contains(APPS),p.contains(KNOWN),p.contains(AUTO))){
            // Retain the legacy allow-list format so a rollback reads the same scope.
            int previousMode=mode(p);
            p.edit().putStringSet(APPS,new HashSet<>(installed)).putStringSet(KNOWN,new HashSet<>(installed))
                .putBoolean(AUTO,true).putInt(MODE,previousMode).apply();
            return true;
        }
        if(!p.getBoolean(AUTO,false))return false;
        if(!p.contains(KNOWN)){
            // No reliable baseline in this installation. Never opt existing apps in.
            p.edit().putStringSet(KNOWN,installed).apply();
            return false;
        }
        var old=new PreviewPolicy.Scope(p.getStringSet(KNOWN,Set.of()),p.getStringSet(APPS,Set.of()),
            p.getStringSet(TEXT,Set.of()),p.getStringSet(PRIVATE_APPS,Set.of()));
        var next=old.includeNew(installed);
        if(next==old)return false;
        p.edit().putStringSet(KNOWN,next.known()).putStringSet(APPS,next.selected())
            .putStringSet(TEXT,next.messages()).putStringSet(PRIVATE_APPS,next.privateApps()).apply();
        return true;
    }
    private static NoticeListener live;
    static final String HIDDEN_BODY="notice.hiddenBody";
    static final String PRIVATE_APPS="notice.allowPrivate";
    static final String MODE="notice.bodyMode";
    static int mode(SharedPreferences p){
        int choice=p.getInt(MODE,p.getStringSet(TEXT,Set.of()).isEmpty()?1:2);
        return choice>=0 && choice<=2 ? choice : 0;
    }
    static final String[] BODY_MODES={"アプリ名のみ", "ロック解除中に本文を表示（保護対象を除く）", "指定アプリの公開メッセージのみ"};
    static String bodyExplanation(int mode) {
        return switch(mode) {
            case 0 -> "通知の本文は表示しません。";
            case 2 -> "ロック解除中に、指定したアプリの公開メッセージの本文を表示します。保護対象とアプリ別の非表示設定を除きます。";
            default -> "ロック解除中は、非公開の通知も本文を表示します。保護対象とアプリ別の非表示設定を除きます。";
        };
    }
    static final Set<Runnable> observers = new HashSet<>();
    record Item(String id,String pkg,long time,String name,String text,String reason,boolean canOpen,boolean clearable) {}
    static boolean permitted(Context c) {
        try {
            return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(
                new ComponentName(c,NoticeListener.class));
        } catch(RuntimeException e) {return false;}
    }
    private boolean enabled() {return getSharedPreferences("rinmado",0).getBoolean(ENABLED,true);}
    static void reconnect(Context c) {
        if(live==null && permitted(c)) try {
            requestRebind(new ComponentName(c,NoticeListener.class));
        } catch(RuntimeException ignored) {}
    }
    static void disconnect() {
        var old=live;live=null;
        if(old!=null) try {old.requestUnbind();} catch(RuntimeException ignored) {}
        changed();
    }
    @Override public void onListenerConnected() {
        live=this;
        if(!enabled()) disconnect(); else changed();
    }
    @Override public void onListenerDisconnected() { if(live==this){live=null;changed();} }
    @Override public void onDestroy(){onListenerDisconnected();super.onDestroy();}
    @Override public void onNotificationPosted(StatusBarNotification n){changed();}
    @Override public void onNotificationRemoved(StatusBarNotification n){changed();}
    @Override public void onNotificationRankingUpdate(RankingMap ranks){changed();}
    @Override public void onInterruptionFilterChanged(int filter){changed();}
    static void changed() {
        for(var observer:List.copyOf(observers)) observer.run();
    }
    static boolean ready(Context c) {
        try {
            return live!=null && live.enabled() && permitted(c)
                && c.getSystemService(PowerManager.class).isInteractive()
                && !c.getSystemService(KeyguardManager.class).isKeyguardLocked()
                && !c.getSystemService(KeyguardManager.class).isDeviceLocked()
                && !c.getSystemService(UserManager.class).isManagedProfile();
        } catch(RuntimeException e){return false;}
    }
    private Item read(StatusBarNotification n,RankingMap ranks) {
        var prefs=getSharedPreferences("rinmado",0);
        var pkg=n.getPackageName();
        if(!android.os.Process.myUserHandle().equals(n.getUser()) || n.isOngoing()
            || !prefs.getStringSet(APPS,Set.of()).contains(pkg)) return null;
        var info=n.getNotification();
        var rank=new Ranking();
        if((info.flags & (Notification.FLAG_GROUP_SUMMARY|Notification.FLAG_FOREGROUND_SERVICE))!=0
            || info.visibility==Notification.VISIBILITY_SECRET || ranks==null || !ranks.getRanking(n.getKey(),rank)
            || !PreviewPolicy.important(rank.getImportance(),prefs.getBoolean(QUIET,DEFAULT_QUIET))
            || (!rank.matchesInterruptionFilter() && !prefs.getBoolean(SHOW_MUTED,false))) return null;
        try {
            var pm=getPackageManager();
            var name=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();
            int mode=mode(prefs);
            boolean selected=prefs.getStringSet(TEXT,Set.of()).contains(pkg);
            boolean publicNotice=info.visibility==Notification.VISIBILITY_PUBLIC;
            boolean privateNotice=info.visibility==Notification.VISIBILITY_PRIVATE;
            boolean message=Notification.CATEGORY_MESSAGE.equals(info.category)
                || Notification.CATEGORY_SOCIAL.equals(info.category) || Notification.CATEGORY_EMAIL.equals(info.category);
            boolean available=info.extras!=null && (info.extras.containsKey(Notification.EXTRA_TEXT)
                || info.extras.containsKey(Notification.EXTRA_BIG_TEXT) || info.extras.containsKey(Notification.EXTRA_TITLE));
            boolean excluded=prefs.getStringSet(HIDDEN_BODY,Set.of()).contains(pkg);
            String text="", reason=!available?"本文なし":excluded?PreviewPolicy.APP_HIDDEN:
                PreviewPolicy.hiddenReason(mode,publicNotice,message,selected);
            if(available && !excluded && (PreviewPolicy.allowBody(mode,selected,publicNotice,message)
                    || privateNotice && PreviewPolicy.privateBody(mode,
                        !excluded,!ready(this)))){
                String body=info.extras.getCharSequence(Notification.EXTRA_TEXT,"").toString();
                if(body.isBlank())body=info.extras.getCharSequence(Notification.EXTRA_BIG_TEXT,"").toString();
                String title=info.extras.getCharSequence(Notification.EXTRA_TITLE,"").toString();
                if(body.isBlank())body=title;
                text=PreviewPolicy.safeText(title,body,true,true);
                reason=body.isBlank()?"本文なし":text.isEmpty()?PreviewPolicy.PROTECTED:"";
            }
            var action=info.contentIntent;
            boolean can=action!=null && action.isActivity() && pkg.equals(action.getCreatorPackage())
                && action.getCreatorUid()==n.getUid();
            return new Item(n.getKey(),pkg,n.getPostTime(),name,text,reason,can,n.isClearable());
        } catch(Exception ignored){return null;}
    }
    static String status(Context c){
        var p=c.getSharedPreferences("rinmado",0);
        if(!p.getBoolean(ENABLED,true))return "ホームの通知は非表示です";
        if(!permitted(c))return "Androidの通知アクセスが必要です";
        if(p.getStringSet(APPS,Set.of()).isEmpty())return "通知の表示対象を設定で確認してください";
        if(live==null)return "通知サービスに再接続します";
        if(!ready(c))return "ロック解除後に確認してください";
        try{
            var active=live.getActiveNotifications();
            var ranks=live.getCurrentRanking();
            int selected=0,shown=0,bodies=0,quiet=0,muted=0;
            for(var n:active){
                if(!android.os.Process.myUserHandle().equals(n.getUser())
                    || !p.getStringSet(APPS,Set.of()).contains(n.getPackageName()))continue;
                selected++;
                var item=live.read(n,ranks);
                if(item!=null){shown++;if(!item.text.isEmpty())bodies++;}
                else{
                    var rank=new Ranking();
                    if(ranks!=null && ranks.getRanking(n.getKey(),rank)){
                        if(rank.getImportance()==NotificationManager.IMPORTANCE_LOW)quiet++;
                        if(!rank.matchesInterruptionFilter())muted++;
                    }
                }
            }
            if(shown>0)return "表示 "+shown+"件　本文あり "+bodies+"件";
            if(active.length==0)return "現在、届いている通知はありません";
            if(selected==0)return "表示対象のアプリから届いている通知はありません";
            if(muted>0 && !p.getBoolean(SHOW_MUTED,false))return "端末の通知ミュートで制限中の通知があります";
            if(quiet>0 && !p.getBoolean(QUIET,DEFAULT_QUIET))return "控えめな通知が"+quiet+"件あります。表示設定を確認";
            return "常駐・非公開・通知制限などで表示できません";
        }catch(RuntimeException unavailable){return "通知を読み込めません。接続を確認してください";}
    }
    static List<Item> snapshot(Context c) {
        var result=new ArrayList<Item>();
        if(!ready(c)) return result;
        try {
            var ranks=live.getCurrentRanking();
            for(var n:live.getActiveNotifications()) {
                var item=live.read(n,ranks);
                if(item!=null) result.add(item);
            }
            result.sort(Comparator.comparingLong(Item::time).reversed().thenComparing(Item::id));
            return result;
        } catch(RuntimeException ignored){return List.of();}
    }
    static Item current(Context c,Item shown) {
        if(!ready(c))return null;
        try {
            for(var n:live.getActiveNotifications(new String[]{shown.id})) {
                var current=live.read(n,live.getCurrentRanking());
                if(current!=null && current.id.equals(shown.id) && current.pkg.equals(shown.pkg)
                    && current.time==shown.time) return current;
            }
        }catch(RuntimeException ignored){}
        return null;
    }
    // Only clear matching, still active notifications. No cancellation of hidden groups.
    static int dismiss(Context c,List<Item> requested){
        if(requested.isEmpty() || !ready(c))return 0;
        int count=0;
        try {
            var wanted=new HashSet<>(requested);
            var keys=requested.stream().map(Item::id).toArray(String[]::new);
            var active=live.getActiveNotifications(keys);
            var ranks=live.getCurrentRanking();
            for(var n:active){
                var current=live.read(n,ranks);
                if(current==null || !PreviewPolicy.mayDismiss(wanted.contains(current),n.isClearable(),n.isOngoing()))continue;
                live.cancelNotification(n.getKey());
                count++;
            }
        }catch(RuntimeException ignored){}
        return count;
    }
    static boolean open(Activity a,Item item) {
        if(!item.canOpen || !ready(a))return false;
        try {
            for(var n:live.getActiveNotifications(new String[]{item.id})) {
                if(!item.equals(live.read(n,live.getCurrentRanking()))) continue;
                var opts=ActivityOptions.makeBasic();
                if(Build.VERSION.SDK_INT>=34) opts.setPendingIntentBackgroundActivityStartMode(
                    Build.VERSION.SDK_INT>=36?ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                    :ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                n.getNotification().contentIntent.send(a,0,null,null,null,null,opts.toBundle());
                if((n.getNotification().flags & Notification.FLAG_AUTO_CANCEL)!=0)dismiss(a,List.of(item));
                return true;
            }
        } catch(Exception ignored) {}
        return false;
    }
}
