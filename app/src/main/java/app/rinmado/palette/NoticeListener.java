package app.rinmado.palette;

import android.app.*;
import android.content.*;
import android.os.*;
import android.service.notification.*;
import java.util.*;

/** The service retains no notifications. The foreground UI pulls an allowed snapshot. */
public final class NoticeListener extends NotificationListenerService {
    static final String ENABLED="notice.enabled", AUTO="notice.auto", LEVEL="notice.level:";
    static final String SHOW_MUTED="notice.showDuringMute", ADVANCE="notice.autoAdvance";
    static final String MIGRATED="notice.levelsMigrated";
    private static NoticeListener live;

    // Do not opt in apps that haven't been enumerated. Write defaults once per package,
    // so changing the preference for future installations never affects current ones.
    static int level(SharedPreferences p,String pkg) {
        int level=p.getInt(LEVEL+pkg,0);
        return level==1 || level==2 ? level : 0;
    }
    static final String BODY = "notice.showBody";
    // The global switch caps the value before any notification extras are read.
    static int displayLevel(SharedPreferences p, String pkg) {
        int saved = level(p, pkg);
        return p.getBoolean(BODY, true) ? saved : Math.min(1, saved);
    }
    static final String VERSION = "notice.levelsVersion";
    static boolean includeNew(SharedPreferences p, Set<String> installed) {
        Map<String, Object> changes = defaults(p.getAll(), installed);
        if (changes.isEmpty()) return false;
        var edit = p.edit();
        changes.forEach((key, value) -> {
            if (value instanceof Boolean flag) edit.putBoolean(key, flag);
            else edit.putInt(key, (Integer) value);
        });
        edit.apply();
        return changes.keySet().stream().anyMatch(key -> key.startsWith(LEVEL));
    }

    // The restore preview and live enumeration must use the same migration and opt-in policy.
    static Map<String, Object> defaults(Map<String, ?> saved, Set<String> installed) {
        var changes = new HashMap<String, Object>();
        if (installed.isEmpty()) return changes;
        boolean first = !Boolean.TRUE.equals(saved.get(MIGRATED));
        boolean legacy = first && List.of("notice.apps", "notice.known", "notice.bodyMode",
            "notice.text", "notice.hiddenBody").stream().anyMatch(saved::containsKey);
        boolean upgrade = !(saved.get(VERSION) instanceof Integer version) || version < 2;
        var hidden = saved.get("notice.hiddenBody") instanceof Set<?> set ? set : Set.of();
        var apps = saved.get("notice.apps") instanceof Set<?> set ? set : Set.of();
        // A legacy "name only" may be an explicit decision. Never widen an existing level.
        if (upgrade) changes.put(VERSION, 2);
        int fallback = Boolean.FALSE.equals(saved.get(AUTO)) ? 0 : 2;
        for (String pkg : installed) {
            if (saved.containsKey(LEVEL + pkg)) continue;
            int value = legacy ? PreviewPolicy.migrate(apps.contains(pkg), hidden.contains(pkg)) : fallback;
            changes.put(LEVEL + pkg, value);
        }
        // Launcher enumeration can omit a disabled or temporarily unavailable package.
        if (legacy) {
            var known = saved.get("notice.known") instanceof Set<?> set ? set : Set.of();
            for (var group : List.of(known, hidden)) for (var item : group) {
                if (!(item instanceof String pkg) || saved.containsKey(LEVEL + pkg)) continue;
                int level = PreviewPolicy.migrate(apps.contains(pkg), hidden.contains(pkg));
                if (level < 2) changes.put(LEVEL + pkg, level);
            }
        }
        if (first) changes.put(MIGRATED, true);
        return changes;
    }
    static final Set<Runnable> observers = new HashSet<>();
    public record Item(String id,String pkg,long time,String name,String title,String text,String fullText,String reason,
                boolean canOpen,boolean clearable,boolean canReply) {
        @Override public String toString(){return "NoticeItem";}
    }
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
    @Override public void onListenerDisconnected() {
        if(live==this) {
            live=null;
            // Access may be revoked with no foreground observer. A temporary disconnect
            // while access remains granted must not erase preferences.
            var prefs=getSharedPreferences("rinmado",0);
            if(prefs.getBoolean(NoticeLearning.ENABLED,false) && !permitted(this))
                NoticeLearning.revoked(prefs);
            changed();
        }
    }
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
    // Cap only the strip and collapsed preview. Preserve whole characters including
    // emoji sequences. Expanded content remains in this foreground snapshot only.
    static String preview(String text) {
        if(text.length()<=120)return text;
        var chars=android.icu.text.BreakIterator.getCharacterInstance(Locale.ROOT);
        chars.setText(text);
        int end=chars.next(120);
        return end==android.icu.text.BreakIterator.DONE || end==text.length()?text:text.substring(0,end)+"…";
    }
    private Item read(StatusBarNotification n,RankingMap ranks) {
        return read(n,ranks,null);
    }
    private Item read(StatusBarNotification n,RankingMap ranks,Map<String,Integer> importance) {
        var prefs=getSharedPreferences("rinmado",0);
        var pkg=n.getPackageName();
        int level=displayLevel(prefs,pkg);
        if(level==0 || !android.os.Process.myUserHandle().equals(n.getUser()) || n.isOngoing())return null;
        var info=n.getNotification();
        var rank=new Ranking();
        if((info.flags & (Notification.FLAG_GROUP_SUMMARY|Notification.FLAG_FOREGROUND_SERVICE))!=0
            || info.visibility==Notification.VISIBILITY_SECRET || ranks==null || !ranks.getRanking(n.getKey(),rank)
            || rank.getImportance()<NotificationManager.IMPORTANCE_LOW
            || (!rank.matchesInterruptionFilter() && !prefs.getBoolean(SHOW_MUTED,false))) return null;
        try {
            var pm=getPackageManager();
            var name=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();
            String title="", text="";
            if(level==2 && info.extras!=null){
                if(!ready(this))return null;
                title=info.extras.getCharSequence(Notification.EXTRA_TITLE,"").toString();
                text=info.extras.getCharSequence(Notification.EXTRA_BIG_TEXT,"").toString();
                if(text.isBlank())text=info.extras.getCharSequence(Notification.EXTRA_TEXT,"").toString();
                if(text.isBlank()){text=title;title="";}
                if(text.equals(title))title="";
            }
            String reason = text.isBlank() ? (!prefs.getBoolean(BODY, true)
                ? "通知設定で本文を非表示にしています" : PreviewPolicy.hiddenReason(level)) : "";
            var action=info.contentIntent;
            boolean can=action!=null && action.isActivity() && pkg.equals(action.getCreatorPackage())
                && action.getCreatorUid()==n.getUid();
            var item=new Item(n.getKey(),pkg,n.getPostTime(),name,title,preview(text),text,reason,can,n.isClearable(),replyTarget(n)!=null);
            if(importance!=null)importance.put(n.getKey(),rank.getImportance());
            return item;
        } catch(Exception ignored){return null;}
    }
    // Re-read the action from the OS at send time. Never keep a PendingIntent in the UI.
    private record ReplyTarget(PendingIntent intent, RemoteInput input) {}
    private static ReplyTarget replyTarget(StatusBarNotification n) {
        var actions=n.getNotification().actions;
        if(actions==null)return null;
        for(var action:actions){
            if(action==null || action.actionIntent==null || action.getRemoteInputs()==null)continue;
            var target=action.actionIntent;
            if(target.isImmutable() || target.getCreatorUid()!=n.getUid()
                || !n.getPackageName().equals(target.getCreatorPackage()))continue;
            for(var input:action.getRemoteInputs()){
                if(input!=null && input.getAllowFreeFormInput())return new ReplyTarget(target,input);
            }
        }
        return null;
    }
    static boolean reply(Context c,Item shown,String message) {
        if(!shown.canReply || message.isBlank() || !ready(c))return false;
        try {
            for(var n:live.getActiveNotifications(new String[]{shown.id})){
                if(!shown.equals(live.read(n,live.getCurrentRanking())))continue;
                var target=replyTarget(n);
                if(target==null || !ready(c))return false;
                var values=new Bundle();
                values.putCharSequence(target.input.getResultKey(),message);
                var fill=new Intent();
                RemoteInput.addResultsToIntent(new RemoteInput[]{target.input},fill,values);
                target.intent.send(c,0,fill);
                return true;
            }
        }catch(Exception ignored){}
        return false;
    }
    static boolean snooze(Context c,Item shown,long durationMillis) {
        if(!shown.clearable || durationMillis<=0 || !shown.equals(current(c,shown)))return false;
        try {
            live.snoozeNotification(shown.id,durationMillis);
            return true;
        }catch(RuntimeException ignored){return false;}
    }
    static List<Item> snapshot(Context c) {
        return snapshot(c,null);
    }
    static List<Item> snapshot(Context c,Map<String,Integer> importance) {
        var result=new ArrayList<Item>();
        if(!ready(c)) return result;
        try {
            var ranks=live.getCurrentRanking();
            for(var n:live.getActiveNotifications()) {
                var item=live.read(n,ranks,importance);
                if(item!=null) result.add(item);
            }
            result.sort(Comparator.comparingLong(Item::time).reversed().thenComparing(Item::id));
            return ready(c)?result:List.of();
        } catch(RuntimeException ignored){return List.of();}
    }
    static Item current(Context c,Item shown) {
        if(!ready(c))return null;
        try {
            for(var n:live.getActiveNotifications(new String[]{shown.id})) {
                var current=live.read(n,live.getCurrentRanking());
                if(shown.equals(current) && ready(c))return current;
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
                if(!ready(c))break;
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
                if(!item.equals(live.read(n,live.getCurrentRanking())) || !ready(a))continue;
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
