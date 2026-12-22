package app.rinmado.palette;

import android.content.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.TextView;import android.widget.LinearLayout;
import java.util.*;

/** Observe active playback only while the launcher is visible. No audio capture. */
final class MusicStrip {
    final PaletteActivity a;
    final SharedPreferences p;
    final MediaSessionManager manager;
    final ComponentName component;
    final Handler main=new Handler(Looper.getMainLooper());
    private boolean listening;
    private final List<MediaController> clients=new ArrayList<>();
    private final MediaController.Callback callback=new MediaController.Callback(){
        @Override public void onPlaybackStateChanged(PlaybackState s){update();}
        @Override public void onMetadataChanged(MediaMetadata m){update();}
        @Override public void onSessionDestroyed(){update();}
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions=this::attach;
    MusicStrip(PaletteActivity a,SharedPreferences p){
        this.a=a;this.p=p;manager=a.getSystemService(MediaSessionManager.class);
        component=new ComponentName(a,NoticeListener.class);
    }
    boolean permitted(){return p.getBoolean("player",false) && NoticeListener.ready(a);}
    void start(){
        if(!permitted()){stop();return;}
        if(listening)return;
        try{manager.addOnActiveSessionsChangedListener(sessions,component,main);listening=true;attach(manager.getActiveSessions(component));}
        catch(RuntimeException ignored){stop();}
    }
    void stop(){
        if(listening)try{manager.removeOnActiveSessionsChangedListener(sessions);}catch(RuntimeException ignored){}
        listening=false;detach();
    }
    private void detach(){
        for(var c:clients)try{c.unregisterCallback(callback);}catch(RuntimeException ignored){}
        clients.clear();
    }
    private void attach(List<MediaController> list){
        detach();
        if(listening && list!=null)for(var c:list)try{c.registerCallback(callback,main);clients.add(c);}catch(RuntimeException ignored){}
        update();
    }
    private void update(){if(listening)a.infoChanged();}
    MediaController current(){
        if(listening && permitted())for(var c:clients)try{
            var state=c.getPlaybackState();
            if(state!=null && state.getState()==PlaybackState.STATE_PLAYING)return c;
        }catch(RuntimeException ignored){}
        return null;
    }
    View view(){
        var c=current();if(c==null)return null;
        try{
            var line=new LinearLayout(a);line.setGravity(Gravity.CENTER_VERTICAL);
            var song=new TextView(a);var m=c.getMetadata();
            String title=m==null?"":m.getString(MediaMetadata.METADATA_KEY_TITLE);
            String artist=m==null?"":m.getString(MediaMetadata.METADATA_KEY_ARTIST);
            song.setText("♪   "+(TextUtils.isEmpty(title)?c.getPackageName():title)+(TextUtils.isEmpty(artist)?"":"  ·  "+artist));
            song.setTextColor(a.ink());song.setSingleLine();song.setEllipsize(TextUtils.TruncateAt.END);
            int unit=Math.round(12*a.getResources().getDisplayMetrics().density);
            line.setPadding(unit,0,0,0);line.addView(song,new LinearLayout.LayoutParams(0,-2,1));
            long flags=c.getPlaybackState().getActions();
            add(line,c,unit,"◀Ⅰ","前の曲",flags,PlaybackState.ACTION_SKIP_TO_PREVIOUS,0);
            add(line,c,unit,"Ⅱ","一時停止",flags,PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE,1);
            add(line,c,unit,"Ⅰ▶","次の曲",flags,PlaybackState.ACTION_SKIP_TO_NEXT,2);
            return line;
        }catch(RuntimeException e){return null;}
    }
    private void add(LinearLayout line,MediaController c,int unit,String symbol,String desc,long flags,long mask,int op){
        if((flags&mask)==0)return;
        var button=new TextView(a);button.setGravity(Gravity.CENTER);button.setText(symbol);button.setContentDescription(desc);
        button.setTextColor(a.tint());button.setTextSize(16);button.setOnClickListener(v->{
            if(current()!=c)return;
            try{
                var t=c.getTransportControls();
                if(op==0)t.skipToPrevious();else if(op==1)t.pause();else t.skipToNext();
            }catch(RuntimeException e){a.say("プレイヤーを操作できませんでした");}
        });line.addView(button,new LinearLayout.LayoutParams(unit*4,unit*4));
    }
}
