package app.rinmado.palette;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import static app.rinmado.palette.BoardGrid.*;

/** An edit gesture never changes the draft until a valid ACTION_UP. */
final class WidgetCanvas extends FrameLayout {
    private final WidgetBoard owner;
    private final PaletteActivity a;
    private final BoardGrid grid;
    private final int cell, line, skip, slop;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean editing;
    private Tile start, target;
    private int index = -1, edges, axes;
    private float downX, downY, fingerX, fingerY;
    private boolean dragging, handoff;
    private float pickupX,pickupY,pickupScroll,edgeFingerY;
    private String problem;

    WidgetCanvas(WidgetBoard owner, int skip) {
        this(owner,skip,owner.data.depth(),false);
    }
    WidgetCanvas(WidgetBoard owner, int skip, int depth, boolean externalOnly) {
        super(owner.a);
        this.owner = owner;
        a = owner.a;
        grid = owner.data;
        editing = owner.editing;
        this.skip = skip;
        cell = Math.max(1,owner.cell);
        line = a.dp(grid.heightDp);
        slop = ViewConfiguration.get(a).getScaledTouchSlop();
        setMinimumHeight(Math.max(0,depth-skip+(editing?6:0))*line);
        setWillNotDraw(!editing);
        for(int i=0;i<grid.items.size();i++){
            var t=grid.items.get(i);
            if(t.y()<skip||externalOnly&&!t.key().startsWith("widget:"))continue;
            var box=new Card(i);
            var face=t.key().startsWith("widget:")?owner.host.view(t):owner.face(t);
            box.setBackground(a.round(a.paper,16));

            final int id=i;
            if(editing){
                // The host reuses AppWidgetHostViews after editing. Hide only this draft wrapper.
                var preview=new FrameLayout(a);
                preview.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                preview.addView(face,new LayoutParams(-1,-1));
                box.addView(preview,new LayoutParams(-1,-1));
                box.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
                box.setFocusable(true);
                box.setContentDescription(owner.name(t)+"、"+(t.x()+1)+"列目、"+(t.y()+1)+"行目、幅"+t.w()+"、高さ"+t.h());
                box.setOnClickListener(v->select(id));
            }else{
                box.addView(face,new LayoutParams(-1,-1));
                box.setOnLongClickListener(v->{
                    owner.selectForEdit(id,a.page);
                    return true;
                });
            }
            var params=new LayoutParams(owner.width(t),owner.height(t));
            params.leftMargin=t.x()*cell+a.dp(4);
            params.topMargin=(t.y()-skip)*line+a.dp(4);
            addView(box,params);
        }
        if(editing && owner.selected>=0)select(owner.selected);
    }

    // Observe the whole card, including nested clickable views in RemoteViews.
    private final class Card extends FrameLayout {
        private final int tileIndex;
        private float x,y,screenX,screenY;
        private boolean held;
        private final Runnable hold=this::holdCard;
        private void holdCard(){
            if(!isAttachedToWindow()||!hasWindowFocus())return;
            held=true;
            cancelLongPress();
            long now=android.os.SystemClock.uptimeMillis();
            var cancel=MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,x,y,0);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            owner.pickUp(tileIndex,screenX,screenY,a.page);
        }
        Card(int tileIndex){super(WidgetCanvas.this.a);this.tileIndex=tileIndex;}
        @Override public boolean dispatchTouchEvent(MotionEvent e){
            if(!editing){
                int action=e.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    removeCallbacks(hold);
                    held=false;x=e.getX();y=e.getY();
                    screenX=e.getRawX();screenY=e.getRawY();
                    postDelayed(hold,ViewConfiguration.getLongPressTimeout());
                }else if(action!=MotionEvent.ACTION_MOVE || Math.hypot(e.getX()-x,e.getY()-y)>slop)removeCallbacks(hold);
                if(held)return true;
            }
            return super.dispatchTouchEvent(e);
        }
        @Override protected void onDetachedFromWindow(){removeCallbacks(hold);super.onDetachedFromWindow();}
    }

    private void select(int id){
        owner.selected=id;
        axes=owner.host.axes(grid.items.get(id));
        for(int i=0;i<getChildCount();i++)getChildAt(i).setSelected(i==id);
        if(isAttachedToWindow())owner.selection();
        invalidate();
    }
    private RectF bounds(Tile t){
        float gap=a.dp(4);
        return new RectF(t.x()*cell+gap,t.y()*line+gap,(t.x()+t.w())*cell-gap,(t.y()+t.h())*line-gap);
    }
    private int handle(float x,float y){
        if(owner.selected<0)return MOVE;
        RectF r=bounds(grid.items.get(owner.selected));
        float reach=a.dp(16);
        // The full edge belongs to the selected tile, not to its neighbours.
        float outside=a.dp(4);
        if(x<r.left-outside||x>r.right+outside||y<r.top-outside||y>r.bottom+outside)return MOVE;
        float dx=Math.min(reach,r.width()*.24f),dy=Math.min(reach,r.height()*.24f);
        int h=(axes&1)==0?0:x<=r.left+dx?LEFT:x>=r.right-dx?RIGHT:0;
        int v=(axes&2)==0?0:y<=r.top+dy?TOP:y>=r.bottom-dy?BOTTOM:0;
        return h|v;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e){return editing || super.onInterceptTouchEvent(e);}
    @Override public boolean onTouchEvent(MotionEvent e){
        if(!editing)return super.onTouchEvent(e);
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            downX=e.getX();downY=e.getY();
            edges=handle(downX,downY);
            index=edges==MOVE?-1:owner.selected;
            if(index<0)for(int i=0;i<grid.items.size();i++){
                if(bounds(grid.items.get(i)).contains(downX,downY)){index=i;break;}
            }
            if(index<0)return false; // Blank space scrolls the board.
            select(index);start=target=grid.items.get(index);
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if(start==null)return true;
        if(action==MotionEvent.ACTION_CANCEL || e.getPointerCount()!=1){reset();return true;}
        move(e.getX(),e.getY(),e.getY()-scrollOffset());
        if(action==MotionEvent.ACTION_UP)drop();
        return true;
    }

    // The old home card is replaced by the editor during the long press.
    // Use the original touch displacement so switching screens doesn't move the tile.
    void beginPickup(int id,float screenX,float screenY){
        index=id;edges=MOVE;handoff=true;
        start=target=grid.items.get(id);
        var rect=bounds(start);
        downX=rect.centerX();downY=rect.centerY();
        pickupX=screenX;pickupY=screenY;pickupScroll=Float.NaN;
    }

    void continuePickup(MotionEvent event){
        int action=event.getActionMasked();
        if(start==null)return;
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_CANCEL||
            event.getPointerCount()!=1||!isAttachedToWindow()){
            reset();
            return;
        }
        if(Float.isNaN(pickupScroll))pickupScroll=scrollOffset();
        var location=new int[2];getLocationOnScreen(location);
        float x=downX+event.getRawX()-pickupX;
        float y=downY+event.getRawY()-pickupY+scrollOffset()-pickupScroll;
        move(x,y,event.getRawY()-location[1]-scrollOffset());
        if(action==MotionEvent.ACTION_UP)drop();
    }

    private void move(float x,float y,float edgeY){
        fingerX=x;fingerY=y-scrollOffset();edgeFingerY=edgeY;
        if(!dragging && Math.hypot(x-downX,y-downY)>slop){
            dragging=true;
            getChildAt(index).setAlpha(.36f);
            postOnAnimation(scrollStep);
        }
        if(dragging)update();
    }

    private void drop(){
        Tile next=target;
        String reason=problem;
        boolean changed=dragging && !start.equals(next);
        reset();
        if(changed){
            if(reason!=null || !grid.put(index,next)){
                a.say(reason==null?"この場所には配置できません":reason);
            }else{
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                a.render();
            }
        }else performClick();
    }

    @Override public boolean performClick(){super.performClick();return true;}
    private int scrollOffset(){return getParent() instanceof ScrollView s?s.getScrollY():0;}
    private int scrollDirection;
    private long nearEdgeSince;
    private final Runnable scrollStep=new Runnable(){
        @Override public void run(){
            if(!dragging||!isAttachedToWindow()||!(getParent() instanceof ScrollView sc))return;
            if(handoff && Float.isNaN(pickupScroll))return;
            if(edges!=MOVE && (edges&(TOP|BOTTOM))==0)return;
            int band=Math.min(a.dp(44),sc.getHeight()/4);
            int speed=edgeFingerY<band?-1:edgeFingerY>sc.getHeight()-band?1:0;
            long now=android.os.SystemClock.uptimeMillis();
            if(speed!=scrollDirection){scrollDirection=speed;nearEdgeSince=now;}
            if(speed!=0 && now-nearEdgeSince>=160){
                if(speed>0 && getHeight()-sc.getScrollY()<=sc.getHeight()+line && getHeight()<ROWS*line)
                    setMinimumHeight(Math.min(ROWS*line,getHeight()+4*line));
                sc.scrollBy(0,speed*a.dp(6));
                update();
            }
            postOnAnimation(this);
        }
    };
    private void update(){
        var next=grid.drag(start,edges,Math.round((fingerX-downX)/cell),
            Math.round((fingerY+scrollOffset()-downY)/line));
        if(next.equals(target))return;
        target=next;problem=owner.problem(index,target);
        owner.hint.setTextColor(problem==null?a.accent:a.danger);
        owner.hint.setText(problem!=null?problem:
            (target.x()+1)+"列目　"+(target.y()+1)+"行目\n"+target.w()+" × "+target.h());
        invalidate();
    }
    private void reset(){
        removeCallbacks(scrollStep);
        if(start!=null){
            getChildAt(index).setAlpha(1);
            if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
            if(owner.hint!=null)owner.selection();
        }
        scrollDirection=0;dragging=handoff=false;start=target=null;problem=null;invalidate();
    }
    @Override protected void onDetachedFromWindow(){removeCallbacks(scrollStep);super.onDetachedFromWindow();}

    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        if(!editing)return;
        Rect clip=c.getClipBounds();
        paint.setStyle(Paint.Style.FILL);paint.setColor(a.dim);paint.setAlpha(112);
        for(int y=clip.top/line*line;y<=clip.bottom;y+=line)
            for(int x=0;x<=grid.columns;x++)c.drawCircle(x*cell,y,a.dp(2),paint);
    }
    @Override protected void dispatchDraw(Canvas c){
        super.dispatchDraw(c);
        if(!editing||owner.selected<0)return;
        RectF r=bounds(target==null?grid.items.get(owner.selected):target);
        int color=problem==null?a.accent:a.danger;
        int radius=a.dp(15);
        if(dragging){
            paint.setStyle(Paint.Style.FILL);paint.setColor(color);paint.setAlpha(62);
            c.drawRoundRect(r,radius,radius,paint);
        }
        paint.setColor(color);paint.setStrokeWidth(a.dp(2));paint.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(r,radius,radius,paint);
        paint.setStyle(Paint.Style.FILL);
        if((axes&1)!=0){dot(c,r.left,r.centerY(),color);dot(c,r.right,r.centerY(),color);}
        if((axes&2)!=0){dot(c,r.centerX(),r.top,color);dot(c,r.centerX(),r.bottom,color);}
        if((axes&3)==3){
            int offset=a.dp(4);
            for(float x:new float[]{r.left+offset,r.right-offset})
                for(float y:new float[]{r.top+offset,r.bottom-offset})dot(c,x,y,color);
        }
    }
    private void dot(Canvas c,float x,float y,int color){
        paint.setColor(a.bg);c.drawCircle(x,y,a.dp(6),paint);
        paint.setColor(color);c.drawCircle(x,y,a.dp(4),paint);
    }
}
