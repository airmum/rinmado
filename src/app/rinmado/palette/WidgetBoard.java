package app.rinmado.palette;
import android.content.*;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.Set;
import app.rinmado.palette.BoardGrid.Tile;
import static android.view.ViewGroup.LayoutParams.*;

final class WidgetBoard {
 static final String CURRENT="board.v3", PREVIOUS="board.previous3";
 static final List<String> PLACEMENTS=List.of(CURRENT,PREVIOUS,"board.v2","board.v1");
 final PaletteActivity a;
 final SharedPreferences prefs;
 final HostedWidgets host;
 boolean editing,reveal,recovering;
 PaletteActivity.Page returnPage=PaletteActivity.Page.HOME;
 int selected=-1;
 WidgetCanvas editorCanvas,pickedCanvas;
 ScrollView boardScroll;
 boolean canScroll(int direction){return boardScroll!=null&&boardScroll.canScrollVertically(direction);}
 TextView hint;
 View adjust,remove,custom;
 BoardGrid data;
 int cell,scrollY,gridWidth;
 String original;
 WidgetBoard(PaletteActivity a,SharedPreferences p){this.a=a;prefs=p;host=new HostedWidgets(this);read();}
 String saved(){return prefs.getString(CURRENT,prefs.getString("board.v2",prefs.getString("board.v1",BoardGrid.initial().encode())));}
 private BoardGrid decode(String value){
  if(value==null)return null;
  try{return BoardGrid.decode(value);}catch(IllegalArgumentException invalid){return null;}
 }
 void read(){
  original=saved();
  data=decode(original);recovering=data==null;
  if(recovering)data=decode(prefs.getString(PREVIOUS,null));
 }
 private boolean writePlacement(String next,String previous){
  String old=prefs.getString(CURRENT,null),backup=prefs.getString(PREVIOUS,null);
  if(prefs.edit().putString(PREVIOUS,previous).putString(CURRENT,next).commit())return true;
  // commit may already have changed the process's preference snapshot.
  prefs.edit().putString(CURRENT,old).putString(PREVIOUS,backup).commit();
  a.say("配置を保存できませんでした");return false;
 }
 void recover(){
  if(!recovering||data==null)return;
  String damaged=original,backup=prefs.getString(PREVIOUS,null);
  a.dialog().setTitle("前回の配置を復旧").setMessage("最後に保存した控えから配置を戻します。")
   .setNegativeButton("取消",null).setPositiveButton("復旧",(d,i)->{
    if(!saved().equals(damaged)||!java.util.Objects.equals(backup,prefs.getString(PREVIOUS,null))){
     a.say("配置が変わりました。開き直してください");return;
    }
    if(writePlacement(backup,backup)){read();a.render();}
   }).show();
 }
 int columns(){return data.columns;}
 int width(Tile t){return t.w()*cell-a.dp(8);}
 int height(Tile t){return t.h()*a.dp(data.heightDp)-a.dp(8);}
 TextView label(String title){var v=a.tx(title,14,a.ink);v.setGravity(Gravity.CENTER);v.setMaxLines(3);return v;}
 void discard(){
  editing=false;selected=-1;host.discard();read();
 }
 void closeEditor(){
  selected=-1;reveal=false;
  var destination=returnPage;
  returnPage=PaletteActivity.Page.HOME;
  a.go(destination);
 }
 void back(){
  if(editing){discard();closeEditor();}else a.go(PaletteActivity.Page.HOME);
 }
 boolean add(String key,int w,int h,boolean update){
  if(!data.add(key,w,h)){if(update)a.say("配置できる空きがありません");return false;}
  selected=data.items.size()-1;reveal=true;
  if(update)a.render();return true;
 }
 void save(){
  if(!saved().equals(original)){a.say("別の画面で配置が変わりました。取消で読み直してください");return;}
  if(host.waiting())return;
  String next=data.encode();
  BoardGrid.decode(next);
  var previous=decode(prefs.getString(PREVIOUS,null));
  if(!writePlacement(next,original))return;
  editing=false;host.finishEdit(previous==null?Set.of():previous.widgetIds());read();closeEditor();
 }
 void selectForEdit(int index,PaletteActivity.Page source){
  if(data==null||!saved().equals(original)){a.say("配置が変わりました。開き直してください");return;}
  if(recovering){recover();return;}
  selected=index;editing=true;returnPage=source;reveal=index>=0;host.startEdit();
  a.go(PaletteActivity.Page.BOARD);
 }
 void pickUp(int index,float screenX,float screenY,PaletteActivity.Page source){
  editorCanvas=null;
  selectForEdit(index,source);
  if(a.page==PaletteActivity.Page.BOARD && editorCanvas!=null){
   pickedCanvas=editorCanvas;
   pickedCanvas.beginPickup(index,screenX,screenY);
  }
 }
 boolean routePickup(MotionEvent event){
  var active=pickedCanvas;
  if(active==null)return false;
  int action=event.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_UP ||
      action==MotionEvent.ACTION_CANCEL) pickedCanvas=null;
  active.continuePickup(event);
  return action!=MotionEvent.ACTION_DOWN;
 }
 void begin(boolean adding){
  read();
  if(data==null){a.say("配置を読み込めませんでした");return;}
  if(recovering){recover();return;}
  selectForEdit(-1,a.page==PaletteActivity.Page.EDIT?PaletteActivity.Page.HOME:a.page);
  if(adding)a.choose("ウィジェットを追加",new String[]{"Rinmado","他社製ウィジェット"},-1,k->{if(k==0)choose();else host.choose();});
 }
 void show(LinearLayout panel){
  boardScroll=null;
  if(!editing)read();
  var top=a.title(editing?"配置を編集":"ウィジェット",this::back);
  panel.addView(top,a.box(-1,a.dp(56)));
  if(data==null){panel.addView(label("保存済みの配置を読み込めません。データは変更していません。"));return;}
  boolean split=editing&&a.wide();
  LinearLayout controls=panel;
  var scroll=new ScrollView(a);
  boardScroll=scroll;
  int boardWidth=a.width;
  if(split){
   var panes=a.row();panel.addView(panes,a.flex(-1,0,1));
   boardWidth=a.width/2-36;
   var editingTools=new ScrollView(a);
   controls=a.col();a.inset(controls,16,12);editingTools.addView(controls);
   var gridParams=a.box(a.dp(boardWidth),-1);gridParams.setMargins(a.dp(18),0,a.dp(18),0);
   boolean left=prefs.getBoolean("boardLeft",true);
   if(left)panes.addView(scroll,gridParams);
   panes.addView(editingTools,a.flex(0,-1,1));
   if(!left)panes.addView(scroll,gridParams);
   a.header(controls,"グリッド");
  }
  if(editing){
   top.addView(a.action("取消",this::back));top.addView(a.action("完了",this::save));
   var tools=a.row();tools.addView(a.action("追加",this::choose));tools.addView(a.action("他社製",host::choose));
   tools.addView(a.action(columns()+"列",()->a.choose("列数",new String[]{"3","4","5","6"},columns()-3,i->reflow(i+3,data.heightDp))));
   tools.addView(a.action(data.heightDp+"dp",()->a.choose("行の高さ",new String[]{"56","64","76","88","100","112"},-1,i->reflow(columns(),new int[]{56,64,76,88,100,112}[i]))));
   var strip=new HorizontalScrollView(a);strip.setHorizontalScrollBarEnabled(false);strip.addView(tools);
   controls.addView(strip);
   if(split)a.header(controls,"選択中のウィジェット");
  }else if(recovering){
   top.addView(a.action("配置を復旧",this::recover));
   panel.addView(label("現在の配置を読み込めないため、前回の配置を表示しています。"));
  }else top.addView(a.action("編集",()->selectForEdit(-1,PaletteActivity.Page.BOARD)));
  if(!split)panel.addView(scroll,a.flex(-1,0,1));
  var canvas=grid(boardWidth);
  editorCanvas=editing?canvas:null;
  scroll.addView(canvas);int old=scrollY;
  scroll.setOnScrollChangeListener((v,x,y,ox,oy)->scrollY=y);
  if(editing){
   var bar=a.row();a.inset(bar,8,0);bar.setBackgroundColor(a.paper);
   hint=a.tx("",13,a.dim);hint.setMaxLines(2);hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
   bar.addView(hint,a.flex(0,-2,1));
   bar.addView(adjust=a.action("調整",()->size(selected)));
   bar.addView(custom=a.action("種類",this::clockType));
   bar.addView(remove=a.action("外す",this::remove));
   controls.addView(bar,a.box(-1,a.dp(64)));selection();
   if(split){
    a.header(controls,"配置の変更");
    var guide=a.tx("中央をドラッグして移動します。枠の丸を引くと大きさを変えられます。上下の端まで引くとスクロールします。",15,a.dim);
    guide.setLineSpacing(a.dp(5),1);a.inset(guide,6,0);controls.addView(guide);
   }
  }
  scroll.post(()->{
   if(!scroll.isAttachedToWindow())return;
   int y=old;
   if(editing&&reveal&&selected>=0&&selected<data.items.size()){
    Tile t=data.items.get(selected);int row=a.dp(data.heightDp);
    if(t.y()*row<old || (t.y()+t.h())*row>old+scroll.getHeight())
     y=Math.max(0,t.y()*row-Math.max(0,(scroll.getHeight()-t.h()*row)/2));
    reveal=false;
   }
   scroll.scrollTo(0,y);
  });
 }
 void inline(LinearLayout p,int width){
  if(editing)return;read();if(data!=null)p.addView(grid(width));
 }
 View homeExternal(int width){
  if(editing)return null;
  read();
  if(data==null)return null;
  var tiles=data.items.stream().filter(t->t.key().startsWith("widget:")).toList();
  if(tiles.isEmpty())return null;
  int first=tiles.stream().mapToInt(Tile::y).min().orElseThrow();
  int last=tiles.stream().mapToInt(t->t.y()+t.h()).max().orElseThrow();
  cell=a.dp(width)/columns();
  return new WidgetCanvas(this,first,last,true);
 }
 void reflow(int n,int h){
  try{var next=data.reflow(n,h);if(next==null){a.say("配置できません");return;}
   for(int i=0;i<data.items.size();i++)if(data.items.get(i).key().startsWith("widget:")&&!host.reflow(next.items.get(i),next)){a.say("サイズを変更できないウィジェットがあります");return;}
   data=next;reveal=selected>=0;a.render();
  }catch(IllegalArgumentException e){a.say("配置できません");}
 }
 static final String[] ids={"clock","date","agenda","notices","light","sound","camera","settings","battery","volume","analog"};
 static final String[] labels={"時計","日付","次の予定","通知","ライト","着信音","カメラ","設定","電池","音量","アナログ"};
 void choose(){a.choose("追加",labels,-1,i->add(ids[i],i==0||i==2||i==10?2:1,i==10?2:1,true));}
 View face(Tile tile){
  String key=tile.key();
  boolean faceLarge=height(tile)>=a.dp(94),faceWide=width(tile)>=a.dp(110);
  if(key.equals("clock")||key.equals("date")||key.equals("analog")||key.equals("day")||key.equals("bold"))return new ClockFace(a,key);
  String text=key;
  for(int i=0;i<ids.length;i++)if(ids[i].equals(key))text=labels[i];
  if(key.equals("notices")&&a.count>0)text+="  "+a.count;
  var shownEvent=a.agenda;
  if(key.equals("agenda")&&shownEvent!=null)text=shownEvent.title();
  if(key.equals("battery"))text+=" "+a.getSystemService(android.os.BatteryManager.class).getIntProperty(4)+"%";
  for(var e:a.all)if(e.id().equals(key))text=e.title();
  var v=a.row();v.setGravity(Gravity.CENTER);
  var caption=label(text);
  if(java.util.List.of(ids).contains(key)&&(faceLarge||faceWide)){
   var mark=a.new Mark(key.equals("notices")?"bell":key);
   v.setOrientation(faceLarge?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
   var lp=a.box(a.dp(26),a.dp(26));
   if(faceLarge)lp.bottomMargin=a.dp(6);else lp.rightMargin=a.dp(8);
   v.addView(mark,lp);
  }
  caption.setMaxLines(2);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
  v.addView(caption);String name=text;
  a.click(v,name,0,12,()->{switch(key){
   case "battery"->a.launch(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));
   case "agenda"->{
    if(shownEvent==null)a.say("次の予定はありません");
    else if(a.agenda!=null&&shownEvent.id().equals(a.agenda.id()))a.open(shownEvent);
    else{a.say("予定が変わりました");a.refreshHome();}
   }
   default->a.perform(key);
  }});return v;
 }
 String name(Tile t){
  for(int i=0;i<ids.length;i++)if(t.key().equals(ids[i]))return labels[i];
  if(t.key().equals("bold"))return "太字時計";
  if(t.key().equals("day"))return "曜日と日";
  if(t.key().startsWith("widget:"))return host.name(t);
  for(var app:a.all)if(app.id().equals(t.key()))return app.title();
  return "ウィジェット";
 }
 boolean clock(Tile t){return java.util.Set.of("clock","analog","bold","date","day").contains(t.key());}
 void selection(){
  boolean exists=selected>=0 && selected<data.items.size();
  Tile t=exists?data.items.get(selected):null;
  custom.setVisibility(exists&&clock(t)?0:8);
  adjust.setVisibility(exists?0:8);remove.setVisibility(exists?0:8);
  hint.setTextColor(a.dim);
  hint.setText(exists?name(t)+"　"+t.w()+" × "+t.h()+"\n中央をドラッグ"+(host.axes(t)!=0?"・枠で伸縮":""):"移動したいウィジェットを選択");
 }
 void remove(){
  if(selected<0)return;
  data.items.remove(selected);selected=-1;a.render();
 }
 void clockType(){
  int i=selected;Tile t=data.items.get(i);
  var keys=java.util.List.of("clock","bold","analog","date","day");
  a.choose("時計と日付",new String[]{"デジタル","デジタル（太字）","アナログ","日付","曜日と日"},keys.indexOf(t.key()),k->{
   data.items.set(i,new Tile(keys.get(k),t.x(),t.y(),t.w(),t.h()));a.render();
  });
 }
 WidgetCanvas grid(int width){
  gridWidth=a.dp(width);cell=gridWidth/columns();int skip=0;
  if(a.page==PaletteActivity.Page.HOME&&!a.removed&&!data.items.isEmpty()){
   var first=data.items.get(0);
   if(first.equals(new Tile("clock",0,0,data.columns,2)))skip=2;
  }
  return new WidgetCanvas(this,skip);
 }
 String problem(int i,Tile n){
  if(!n.fits(columns()))return "グリッドの範囲外です";
  if(!data.vacant(i,n))return "ほかのウィジェットと重なります";
  var t=data.items.get(i);
  if(t.key().startsWith("widget:")&&!host.resize(n,t))return "提供元が対応していないサイズです";
  return null;
 }
 void size(int i){
  if(i<0||i>=data.items.size())return;
  var t=data.items.get(i);
  String[] actions={"左へ","右へ","上へ","下へ","幅を広げる","幅を狭める","高くする","低くする"};
  var names=new java.util.ArrayList<String>();var tiles=new java.util.ArrayList<Tile>();
  for(int k=0;k<actions.length;k++){
   var n=t.at(t.x()+(k==0?-1:k==1?1:0),t.y()+(k==2?-1:k==3?1:0),t.w()+(k==4?1:k==5?-1:0),t.h()+(k==6?1:k==7?-1:0));
   if(problem(i,n)==null){names.add(actions[k]);tiles.add(n);}
  }
  if(names.isEmpty()){a.say("隣のマスに空きがありません");return;}
  a.choose("位置とサイズ",names.toArray(new String[0]),-1,k->{
   var n=tiles.get(k);
   if(problem(i,n)==null && data.put(i,n)){reveal=true;a.render();}
  });
 }
}
