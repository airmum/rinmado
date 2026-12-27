package app.rinmado.palette;

import android.app.Activity;
import android.appwidget.*;
import android.content.*;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Process;
import java.util.*;
import static app.rinmado.palette.BoardGrid.Tile;

/** Keep only explicitly allocated ids. Never delete an id inferred from a provider name. */
public final class HostedWidgets {
    static final int BIND=830,CONFIG=831;
    static final String OWNED="board.owned";
    final WidgetHostBoard board;
    final AppWidgetManager manager;
    final AppWidgetHost host;
    final Map<Integer,AppWidgetHostView> views=new HashMap<>();
    private static final Set<Integer> pending=new HashSet<>();
    private static final Set<HostedWidgets> editors=new HashSet<>();
    private final Set<Integer> draftIds=new HashSet<>();
    private int current=-1,setupRequest;
    private boolean abandonedSetup,configured;
    void startEdit(){editors.add(this);}
    void finishEdit(Set<Integer> expired){
        var candidates=new HashSet<>(expired);
        candidates.addAll(draftIds);
        pending.removeAll(draftIds);
        draftIds.clear();
        editors.remove(this);
        removeUnused(candidates);
    }
    private ComponentName provider;
    private boolean listening;
    HostedWidgets(WidgetHostBoard board){
        this(board,new AppWidgetHost(board.getA(),1849));
    }
    HostedWidgets(WidgetHostBoard board,AppWidgetHost host){
        this.board=board;
        manager=AppWidgetManager.getInstance(board.getA());
        this.host=host;
    }
    static int id(String key){return BoardGrid.widgetId(key);}
    boolean waiting(){return current!=-1;}
    void listen(boolean active) {
        if(listening==active)return;
        try{
            if(active)host.startListening();else {host.stopListening();views.clear();}
            listening=active;
        }catch(RuntimeException ignored){listening=false;}
    }
    void close(boolean savedForRecreation){
        configured=false;listen(false);views.clear();
        if(savedForRecreation){
            // The replacement activity takes over the IDs from its saved state.
            editors.remove(this);
        }else{
            cancel();finishEdit(Set.of());
        }
    }
    void discard(){
        if(setupRequest==0)cancel();
        else abandonedSetup=true;
        finishEdit(Set.of());
    }
    Bundle saveState(){
        var state=new Bundle();
        state.putInt("id",current);
        state.putInt("request",setupRequest);
        state.putString("provider",provider==null?null:provider.flattenToString());
        state.putBoolean("abandoned",abandonedSetup);
        state.putBoolean("configured",configured);
        state.putIntArray("draft",draftIds.stream().mapToInt(Integer::intValue).toArray());
        return state;
    }
    boolean restoreState(Bundle state){
        if(state==null)return false;
        int id=state.getInt("id",-1),request=state.getInt("request");
        String name=state.getString("provider");
        var component=name==null?null:ComponentName.unflattenFromString(name);
        var drafts=state.getIntArray("draft");
        boolean ready=state.getBoolean("configured");
        if(drafts==null || id < -1 || (id==-1 ? request!=0 || name!=null || ready
            : component==null || (ready ? request!=0 : (request!=BIND && request!=CONFIG))))return false;
        try{
            var owned=board.getPrefs().getStringSet(OWNED,Set.of());
            if(id!=-1 && (!owned.contains(Integer.toString(id))
                || ((ready || request==CONFIG) && info(id,component.flattenToString())==null)))return false;
            for(int draft:drafts)
                if(draft<0 || draft==id || !owned.contains(Integer.toString(draft)))return false;
            for(var other:editors){
                if(id!=-1 && (other.current==id || other.draftIds.contains(id)))return false;
                for(int draft:drafts)if(other.current==draft || other.draftIds.contains(draft))return false;
            }
        }catch(RuntimeException unreadable){return false;}
        current=id;setupRequest=request;provider=component;
        abandonedSetup=state.getBoolean("abandoned");configured=ready;
        if(id!=-1)pending.add(id);
        for(int draft:drafts){draftIds.add(draft);pending.add(draft);}
        return true;
    }
    // Candidates are specific to this transaction. An unknown owned id might
    // belong to a previous edit or to a placement this instance has not read.
    private void removeUnused(Set<Integer> candidates){
        removeUnused(candidates,-1);
    }
    private void removeUnused(Set<Integer> candidates,int freshAllocation){
        if(candidates.isEmpty())return;
        var keep=new HashSet<>(pending);
        try{
            for(String key:BoardViewModel.PLACEMENTS){
                String saved=board.getPrefs().getString(key,null);
                if(saved!=null)keep.addAll(BoardGrid.decode(saved).widgetIds());
            }
            for(var editor:editors){
                keep.addAll(BoardGrid.decode(editor.board.getOriginal()).widgetIds());
                keep.addAll(editor.board.getData().widgetIds());
            }
        }catch(RuntimeException unreadable){return;}
        Set<String> owned;
        try{owned=new HashSet<>(board.getPrefs().getStringSet(OWNED,Set.of()));}
        catch(ClassCastException unreadable){return;}
        boolean changed=false;
        for(int n:candidates){
            String key=Integer.toString(n);
            if(keep.contains(n)||(n!=freshAllocation && !owned.contains(key)))continue;
            try{
                host.deleteAppWidgetId(n);views.remove(n);owned.remove(key);changed=true;
            }catch(RuntimeException ignored){}
        }
        if(changed)board.getPrefs().edit().putStringSet(OWNED,owned).apply();
    }
    void begin(AppWidgetProviderInfo p){
        if(!board.getEditing() || waiting())return;
        try{
            var owned=new HashSet<>(board.getPrefs().getStringSet(OWNED,Set.of()));
            int allocated=host.allocateAppWidgetId();
            if(allocated<=0){fail();return;}
            owned.add(Integer.toString(allocated));
            boolean recorded=false;
            try{
                recorded=board.getPrefs().edit().putStringSet(OWNED,owned).commit();
            }finally{
                // A failed commit may or may not update the in-process preferences.
                // Only this new, still unbound ID can be reclaimed without a stored record.
                if(!recorded)removeUnused(Set.of(allocated),allocated);
            }
            if(!recorded){fail();return;}
            current=allocated;
            provider=p.provider;
            pending.add(current);
            if(manager.bindAppWidgetIdIfAllowed(current,provider))configure();
            else{
                setupRequest=BIND;
                board.getA().startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,current)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,provider),BIND);
            }
        }catch(RuntimeException e){fail();}
    }
    private AppWidgetProviderInfo info(int id,String name){
        var p=manager.getAppWidgetInfo(id);
        return p!=null && p.provider.flattenToString().equals(name) && Process.myUserHandle().equals(p.getProfile())?p:null;
    }
    void result(int request,int result,Intent data){
        if(!waiting() || request!=setupRequest)return;
        setupRequest=0;
        if(result!=Activity.RESULT_OK || abandonedSetup || !board.getEditing() ||
            (data!=null && data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,current)!=current)){cancel();return;}
        try{
            if(request==BIND)configure();else markConfigured();
        }catch(RuntimeException e){fail();}
    }
    private void configure(){
        var p=info(current,provider.flattenToString());
        if(p==null){fail();return;}
        if(p.configure==null)markConfigured();
        else{
            setupRequest=CONFIG;
            host.startAppWidgetConfigureActivityForResult(board.getA(),current,0,CONFIG,null);
        }
    }
    private void markConfigured(){
        // Android can deliver the result before the recreated editor has measured its grid.
        configured=true;
        completeAfterLayout();
    }
    void completeAfterLayout(){
        if(configured)board.getA().getWindow().getDecorView().post(()->{
            try{placeConfigured();}catch(RuntimeException e){fail();}
        });
    }
    private void placeConfigured(){
        if(!configured || !board.getEditing() || board.getCell()<=0)return;
        configured=false;
        String name=provider.flattenToString();
        var p=info(current,name);
        if(p==null){fail();return;}
        String k="widget:"+current+":"+name;
        for(int h=1;h<=12;h++)for(int w=1;w<=board.columns();w++){
            var tile=new Tile(k,0,0,w,h);
            if(allowed(tile,p,true) && board.add(k,w,h)){
                draftIds.add(current);current=-1;provider=null;return;
            }
        }
        board.warn("必要な大きさの空きがありません");cancel();
    }
    private void fail(){board.warn("ウィジェットを追加できませんでした");cancel();}
    private void cancel(){
        if(current<0)return;
        int n=current;current=-1;setupRequest=0;abandonedSetup=false;configured=false;provider=null;pending.remove(n);
        removeUnused(Set.of(n));
    }
    private Rect padding(AppWidgetProviderInfo p){
        return AppWidgetHostView.getDefaultPaddingForWidget(board.getA(),p.provider,null);
    }
    boolean reflow(Tile t,BoardGrid next){
        try{
            var p=info(id(t.key()),t.key().split(":",3)[2]);
            int width=t.w()*(board.getGridWidth()/next.columns)-board.gap();
            int height=t.h()*board.dp(next.heightDp)-board.gap();
            return p!=null && allowed(width,height,p,false);
        }catch(RuntimeException e){return false;}
    }
    private boolean allowed(Tile t,AppWidgetProviderInfo p,boolean initial){
        return allowed(board.width(t),board.height(t),p,initial);
    }
    private boolean allowed(int width,int height,AppWidgetProviderInfo p,boolean initial){
        var pad=padding(p);
        boolean rx=(p.resizeMode&1)!=0, ry=(p.resizeMode&2)!=0;
        int w=width-pad.left-pad.right, h=height-pad.top-pad.bottom;
        return w>=Math.max(1,!rx||initial?p.minWidth:Math.min(p.minWidth,p.minResizeWidth))
            && h>=Math.max(1,!ry||initial?p.minHeight:Math.min(p.minHeight,p.minResizeHeight))
            && (!rx || p.maxResizeWidth<=0 || w<=p.maxResizeWidth)
            && (!ry || p.maxResizeHeight<=0 || h<=p.maxResizeHeight);
    }
    String name(Tile tile){
        try{
            var p=info(id(tile.key()),tile.key().split(":",3)[2]);
            if(p!=null)return p.loadLabel(board.getA().getPackageManager());
        }catch(RuntimeException ignored){}
        return "他社製ウィジェット";
    }
    int axes(Tile tile){
        if(!tile.key().startsWith("widget:"))return AppWidgetProviderInfo.RESIZE_BOTH;
        try{
            var p=info(id(tile.key()),tile.key().split(":",3)[2]);
            return p==null?0:p.resizeMode;
        }catch(RuntimeException ignored){return 0;}
    }
    boolean resize(Tile t,Tile old){
        if(old.w()==t.w()&&old.h()==t.h())return true;
        try {
            var p=info(id(t.key()),t.key().split(":",3)[2]);
            return p!=null && (old.w()==t.w() || (p.resizeMode&1)!=0)
                && (old.h()==t.h() || (p.resizeMode&2)!=0) && allowed(t,p,false);
        }catch(RuntimeException e){return false;}
    }
    AppWidgetHostView view(Tile tile, int width, int height, boolean preview){
        try{
            int n=id(tile.key());
            var p=info(n,tile.key().split(":",3)[2]);
            if(p==null || !allowed(width,height,p,false))return null;
            var view=views.get(n);
            if(view==null || view.getParent()!=null){view=host.createView(board.getA(),n,p);views.put(n,view);}
            // AppWidgetHostView subtracts its own padding when notifying the provider.
            float scale=board.getA().getResources().getDisplayMetrics().density;
            int w=Math.round(width/scale);
            int h=Math.round(height/scale);
            String key=w+"x"+h;
            if(!preview && !board.getEditing() && !key.equals(view.getTag())){
                view.updateAppWidgetSize(new Bundle(),List.of(new android.util.SizeF(w,h)));view.setTag(key);
            }
            return view;
        }catch(RuntimeException e){return null;}
    }
}
