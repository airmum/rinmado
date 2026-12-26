package app.rinmado.palette;

import java.util.*;

/** One stable logical grid for both panes. Screen size never rewrites the saved cells. */
public final class BoardGrid {
    static final int COLS = 4, ROWS = 10000, MAX_ITEMS = 512;
    final int columns;
    final int heightDp;
    BoardGrid(){this(4,76);}
    BoardGrid(int columns,int height){
        if(columns<3 || columns>6 || height<56 || height>112)throw new IllegalArgumentException();
        this.columns=columns;this.heightDp=height;
    }
    public record Tile(String key,int x,int y,int w,int h) {
        Tile at(int x,int y,int w,int h) { return new Tile(key,x,y,w,h); }
        boolean fits(int cols) {
            return w>=1 && h>=1 && w<=cols && h<=12 && x>=0 && y>=0 && x<=cols-w && y<=ROWS-h
                && !key.isBlank() && !key.contains("\n") && !key.contains("\t");
        }
        boolean overlaps(Tile t) {
            return x<t.x+t.w && t.x<x+w && y<t.y+t.h && t.y<y+h;
        }
    }
    final List<Tile> items = new ArrayList<>();
    static int widgetId(String key) {
        if(!key.startsWith("widget:"))return -1;
        try{return Integer.parseInt(key.split(":",3)[1]);}
        catch(IllegalArgumentException | IndexOutOfBoundsException ignored){return -1;}
    }
    Set<Integer> widgetIds(){
        var ids=new HashSet<Integer>();
        for(var tile:items){
            int id=widgetId(tile.key());
            if(id>=0)ids.add(id);
        }
        return ids;
    }
    // A cover screen hides built-in controls. Collapse their leading rows only,
    // keeping intentionally empty space and the shared logical coordinates.
    int coverStart(int skip) {
        int first=ROWS;
        for(var t:items) if(t.y>=skip && t.key.startsWith("widget:")) first=Math.min(first,t.y);
        int row=skip;
        while(row<first){
            int end=row;
            for(var t:items) if(t.y<=row && !t.key.startsWith("widget:")) end=Math.max(end,t.y+t.h);
            if(end==row)break;
            row=Math.min(first,end);
        }
        return row;
    }
    int depth(){
        int rows=0;
        for(var t:items)rows=Math.max(rows,t.y+t.h);
        return rows;
    }
    Tile snapped(int i,float x,float y,int cw,int ch){
        var t=items.get(i);
        int col=Math.max(0,Math.min(columns-t.w(),Math.round(x/Math.max(cw,1)-t.w()/2f)));
        int row=Math.max(0,Math.min(ROWS-t.h(),Math.round(y/Math.max(ch,1)-t.h()/2f)));
        return t.at(col,row,t.w(),t.h());
    }
    static final int MOVE=0, LEFT=1, RIGHT=2, TOP=4, BOTTOM=8;
    private static int clamp(int n,int min,int max){return Math.max(min,Math.min(n,max));}
    // Always work from the grab point and original tile, never accumulated rounded steps.
    Tile drag(Tile start,int edges,int dx,int dy){
        int l=start.x, r=l+start.w, top=start.y, bottom=top+start.h;
        if(edges==MOVE)return start.at(clamp(l+dx,0,columns-start.w),clamp(top+dy,0,ROWS-start.h),start.w,start.h);
        if((edges&LEFT)!=0)l=clamp(l+dx,0,r-1);
        else if((edges&RIGHT)!=0)r=clamp(r+dx,l+1,columns);
        if((edges&TOP)!=0)top=clamp(top+dy,Math.max(0,bottom-12),bottom-1);
        else if((edges&BOTTOM)!=0)bottom=clamp(bottom+dy,top+1,Math.min(ROWS,top+12));
        return start.at(l,top,r-l,bottom-top);
    }
    boolean vacant(int index,Tile tile){
        if (!tile.fits(columns) || index<0 || index>items.size() || index>=MAX_ITEMS) return false;
        for(int i=0;i<items.size();i++)
            if(i!=index && items.get(i).overlaps(tile)) return false;
        return true;
    }
    // Swap only exact, equally sized cells. A resize can never push a neighbour.
    int swapTarget(int index, Tile next) {
        if(index<0 || index>=items.size()) return -1;
        Tile old=items.get(index);
        if(!old.key.equals(next.key) || old.w!=next.w || old.h!=next.h) return -1;
        for(int i=0;i<items.size();i++){
            Tile other=items.get(i);
            if(i!=index && other.x==next.x && other.y==next.y && other.w==next.w && other.h==next.h) return i;
        }
        return -1;
    }
    boolean place(int index, Tile next) {
        int swap=swapTarget(index,next);
        if(swap<0) return put(index,next);
        Tile old=items.get(index), other=items.get(swap);
        items.set(swap,other.at(old.x,old.y,old.w,old.h));
        items.set(index,next);
        return true;
    }
    boolean put(int index,Tile tile){
        if(!vacant(index,tile))return false;
        if(index==items.size()) items.add(tile);
        else items.set(index,tile);
        return true;
    }
    boolean add(String key,int w,int h) {
        if(w<1 || h<1 || w>columns || h>12 || items.size()>=MAX_ITEMS)return false;
        int last=Math.min(ROWS-h,depth());
        for(int y=0;y<=last;y++) for(int x=0;x<columns;x++)
            if(put(items.size(),new Tile(key,x,y,w,h))) return true;
        return false;
    }
    BoardGrid reflow(int next,int height){
        var out=new BoardGrid(next,height);
        for(var t:items){
            int left=Math.min(next-1,Math.round(t.x()*next/(float)columns));
            int right=Math.round((t.x()+t.w())*next/(float)columns);
            int width=Math.max(1,right-left);
            int y=t.y();
            while(true){
                var candidate=t.at(left,y,width,t.h());
                if(!candidate.fits(next))throw new IllegalArgumentException();
                int below=y;
                for(var other:out.items)if(candidate.overlaps(other))below=Math.max(below,other.y()+other.h());
                if(below==y){out.items.add(candidate);break;}
                y=below;
            }
        }
        return out;
    }
    String encode() {
        var out = new StringBuilder("grid3:"+columns+":"+heightDp);
        for(Tile t:items) out.append("\n").append(t.key).append("\t").append(t.x).append("\t")
            .append(t.y).append("\t").append(t.w).append("\t").append(t.h);
        return out.toString();
    }
    static BoardGrid decode(String data) {
        String[] rows=data.split("\n",-1);
        if(rows.length>1+MAX_ITEMS)throw new IllegalArgumentException();
        BoardGrid grid;
        if(rows[0].equals("grid1"))grid=new BoardGrid();
        else{
            String[] header=rows[0].split(":",-1);
            if(header.length!=3 || !header[0].equals("grid3"))throw new IllegalArgumentException();
            grid=new BoardGrid(Integer.parseInt(header[1]),Integer.parseInt(header[2]));
        }
        for(int i=1;i<rows.length;i++) {
            String[] f=rows[i].split("\t",-1);
            if(f.length!=5 || !grid.put(i-1,new Tile(f[0],Integer.parseInt(f[1]),Integer.parseInt(f[2]),
                Integer.parseInt(f[3]),Integer.parseInt(f[4])))) throw new IllegalArgumentException();
        }
        return grid;
    }
    static BoardGrid homeDefault() {
        var grid=new BoardGrid(3,76);
        for(String key:List.of("light","sound"))grid.add(key,1,1);
        grid.add("notices",3,1);
        return grid;
    }
    static BoardGrid initial() {
        var grid=new BoardGrid();
        grid.add("clock",4,2);
        grid.add("agenda",2,1);
        grid.add("notices",2,1);
        grid.add("light",2,1);
        grid.add("sound",2,1);
        grid.add("camera",1,1);
        grid.add("settings",1,1);
        return grid;
    }
}
