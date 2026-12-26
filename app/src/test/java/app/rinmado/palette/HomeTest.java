package app.rinmado.palette;

import static app.rinmado.palette.BoardGrid.Tile;
import java.util.Set;

public final class HomeTest {
    private static int count;
    private static void check(boolean ok) {
        count++;
        if(!ok)throw new AssertionError("home check "+count);
    }
    private static void invalid(String data) {
        try{BoardGrid.decode(data);throw new AssertionError(data);}catch(IllegalArgumentException e){check(true);}
    }
    public static void main(String[] args) {
        check(InputSurface.gestureInset(true,48,48,0,0,0,0,false)==48);
        check(InputSurface.gestureInset(true,48,48,0,0,14,0,false)==34);
        check(InputSurface.gestureInset(true,96,96,96,0,0,0,false)==0);
        check(InputSurface.gestureInset(true,48,48,0,490,0,0,false)==0);
        check(InputSurface.gestureInset(true,48,48,0,0,0,48,false)==0);
        check(InputSurface.gestureInset(false,48,48,0,0,0,0,false)==0);
        check(InputSurface.gestureInset(true,48,48,0,0,0,0,true)==0);
        check(InputSurface.gestureInset(true,48,65,0,0,0,0,false)==0);
        var board=new BoardGrid(6,64);
        var source=new Tile("clock",2,4,2,2);
        check(board.put(0,source));
        check(board.put(1,new Tile("audio",0,4,1,1)));
        String before=board.encode();
        var left=board.drag(source,BoardGrid.LEFT,-2,7);
        check(left.equals(source.at(0,4,4,2)) && !board.put(0,left));
        check(before.equals(board.encode()));
        check(board.drag(source,BoardGrid.RIGHT,8,0).equals(source.at(2,4,4,2)));
        check(board.drag(source,BoardGrid.TOP,0,5).equals(source.at(2,5,2,1)));
        check(board.drag(source,BoardGrid.BOTTOM,0,30).equals(source.at(2,4,2,12)));
        check(board.drag(source,BoardGrid.LEFT|BoardGrid.TOP,-1,-1).equals(source.at(1,3,3,3)));
        check(board.drag(source,BoardGrid.RIGHT|BoardGrid.BOTTOM,1,2).equals(source.at(2,4,3,4)));
        check(board.drag(source,0,-7,12345).equals(source.at(0,9998,2,2)));
        for(int mask:new int[]{0,1,2,4,8,5,6,9,10}){
            boolean valid=true;
            for(int x=-9;x<=9;x++)for(int y=-18;y<=18;y++){
                var dest=board.drag(source,mask,x,y);
                valid &= dest.fits(6) && dest.key().equals(source.key());
                if(mask==0)valid &= dest.w()==source.w() && dest.h()==source.h();
                else valid &= ((mask&1)!=0 || dest.x()==2) && ((mask&2)!=0 || dest.x()+dest.w()==4)
                    && ((mask&4)!=0 || dest.y()==4) && ((mask&8)!=0 || dest.y()+dest.h()==6);
            }
            check(valid);
        }
        check(board.put(0,board.drag(source,0,1,9)));
        check(board.encode().equals(BoardGrid.decode(board.encode()).encode()));
        check(InputSurface.restoreABC(true,false,true,true));
        check(!InputSurface.restoreABC(true,false,false,true));
        check(!InputSurface.restoreABC(true,false,true,false));
        check(!InputSurface.restoreABC(false,false,true,true));
        check(!InputSurface.restoreABC(true,true,true,true));
        for(int cols=3;cols<=6;cols++){
            var layout=new BoardGrid(cols,76);
            check(layout.add("alpha",2,1));
            check(layout.add("beta",1,1));
            String oldGrid=layout.encode();
            check(layout.snapped(0,-99,-20,90,70).equals(new Tile("alpha",0,0,2,1)));
            check(layout.snapped(0,900,70,90,70).equals(new Tile("alpha",cols-2,1,2,1)));
            check(!layout.vacant(0,new Tile("alpha",1,0,2,1)));
            check(layout.vacant(0,new Tile("alpha",0,1,2,1)));
            check(layout.encode().equals(oldGrid));
            check(layout.put(0,layout.snapped(0,900,75,90,70)));
            check(layout.encode().equals(BoardGrid.decode(layout.encode()).encode()));
        }
        check(PreviewPolicy.swipe(140,25,400));
        check(PreviewPolicy.swipe(-150,10,400));
        check(!PreviewPolicy.swipe(139,0,400));
        check(!PreviewPolicy.swipe(240,190,400));
        check(PreviewPolicy.mayDismiss(true,true,false));
        check(!PreviewPolicy.mayDismiss(false,true,false));
        check(!PreviewPolicy.mayDismiss(true,false,false));
        check(!PreviewPolicy.mayDismiss(true,true,true));
        var oldGrid=BoardGrid.decode("grid1\nclock\t0\t0\t4\t1");
        check(oldGrid.columns==4 && oldGrid.heightDp==76);
        for(String bad:new String[]{"grid3:2:76","grid3:7:56","grid3:4:55","grid3:4:113"})invalid(bad);
        for(int i=3;i<=6;i++){
            var changed=BoardGrid.initial().reflow(i,56);
            var restored=BoardGrid.decode(changed.encode());
            check(restored.columns==i && restored.heightDp==56);
            check(restored.items.size()==7 && restored.items.get(0).w()==i);
            check(restored.reflow(4,112).items.size()==7);
        }
        var original=BoardGrid.initial();
        String snapshot=original.encode();
        var draft=BoardGrid.decode(snapshot);
        check(draft.encode().equals(snapshot));
        check(draft.add("app:test/.Icon",1,1));
        check(draft.put(7,new Tile("app:test/.Icon",2,4,2,1)));
        check(!draft.put(7,new Tile("bad",2,4,3,1)));
        check(!draft.put(7,new Tile("bad",1,4,2,1)));
        check(draft.put(7,new Tile("app:test/.Icon",2,5,2,1)));
        check(!draft.add("oversize",5,1));
        check(original.encode().equals(snapshot));
        check(BoardGrid.decode(draft.encode()).encode().equals(draft.encode()));
        for(String bad:new String[]{"","grid2","grid1\n","grid1\nx\t1\t0\t0\t1","grid1\nx\t0\t0\t2147483647\t2",snapshot+"\nbad\t0\t1\t1\t1"})invalid(bad);
        var multi=new BoardGrid();
        check(multi.add("analog",2,2));
        check(multi.add("date",2,1));
        check(!multi.put(0,new Tile("analog",0,0,3,2)));
        check(multi.put(0,new Tile("analog",0,2,3,3)));
        check(multi.put(0,new Tile("analog",0,400,4,12)));
        check(!multi.put(0,new Tile("analog",0,400,4,13)));
        check(multi.depth()==412 && BoardGrid.decode(multi.encode()).items.equals(multi.items));
        check(!multi.put(0,new Tile("analog",0,9999,2,2)));
        check(multi.add("day",1,1) && multi.items.get(2).y()==0);
        var full=new BoardGrid();
        for(int j=0;j<24;j++)check(full.add("a"+j,1,1));
        check(full.add("overflow",1,1) && full.depth()==7);
        var recovered=BoardGrid.decode("grid3:4:76\nwidget:41:fixture/.Provider\t0\t0\t1\t1");
        check(recovered.widgetIds().equals(java.util.Set.of(41)));
        check(BoardGrid.initial().widgetIds().isEmpty());
        check(BoardGrid.widgetId("widget:broken")<0);
        System.out.println(count+" home grid and notification checks passed.");
    }
}
