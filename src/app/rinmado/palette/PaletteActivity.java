package app.rinmado.palette;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import static android.view.Gravity.*;

import java.util.*;
import android.net.Uri;
import android.provider.Settings;
import app.rinmado.palette.DeviceIndex.Entry;
import app.rinmado.palette.DeviceIndex.Kind;
import app.rinmado.palette.NoticeListener.Item;

public class PaletteActivity extends Activity {
 public static final class SearchShortcut extends PaletteActivity {}

 static final int FULL=-1, FIT=-2;
 enum Page{HOME,APPS,NOTICE,EDIT,CLOCK,SETTINGS,INPUT,DISPLAY,NOTIFICATIONS,LIST,APPEAR,BOARD,SOURCES,SITES,ABC_SIZE,HELP}
 boolean upper=false,busy;
 Page page=Page.HOME, parent=Page.HOME;
 int  bg,ink,dim,accent,paper,stroke,keyFace,selected, danger, width,height;
 int count,style=0,draft,selection=0;
 boolean device,manual,light,fn,labels,quickNames,clockMoved,moveDraft,removed,ready;
 float density,scale;
 String query="";
 FrameLayout shell;
 LinearLayout main,above,abc,line;
 EditText editor,settingsSearch;
 ScrollView shelf;
 View mask,retained,coveredHome;
 LinearLayout base;
 boolean drawerResized;
 void keyFrame(){
  if(!android.util.Log.isLoggable("RinTiming",android.util.Log.DEBUG)||abc.getTag()!=null)return;
  abc.setTag(Boolean.TRUE);nextFrame(abc,"ABC-ready");
  var current=abc;
  if(current.isHardwareAccelerated())current.getViewTreeObserver().registerFrameCommitCallback(()->{
   current.setTag(null);if(abc==current&&current.isShown()&&page==Page.HOME)trace("ABC-frame");
  });
 }
 void reveal(){
  if(drawerResized||retained==null||base==null){page=Page.HOME;render();return;}
  page=Page.HOME;
  applySafeArea(shell.getRootWindowInsets());
  shell.removeView(retained);retained=null;
  main=base;base=null;applyWallpaper();
  coveredHome.setVisibility(View.VISIBLE);coveredHome.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
  coveredHome=null;mask=null;sheetScroll=null;noticeHeader=null;notificationCards.clear();
  hide();abc.setAlpha(1f);
  refreshHomeCards();
  showHomeNoticeSurfaces(true);
  trace("reuse-covered-home");keyFrame();
 }

 SharedPreferences prefs;
 int preferencesRevision,renderedPreferences;
 final SharedPreferences.OnSharedPreferenceChangeListener preferencesChanged=(p,key)->preferencesRevision++;
 Catalog model;
 List<Entry> all=List.of(),quick=List.of(),hits=List.of();
 Entry agenda;
 String scene="default",reading="",filter="",settingsQuery="";
 LinearLayout info;
 List<Item> notifications=List.of();
 QuickControls controls;
 WidgetBoard widgets;
 HomeBackdrop backdrop;
 Sky weather;
 MusicStrip music;
 ScrollView sheetScroll,quickScroll,homeWidgets;
 final BroadcastReceiver screen=new BroadcastReceiver(){
  public void onReceive(Context c,Intent in){
   if(Intent.ACTION_SCREEN_OFF.equals(in.getAction())){
    noticeUnlockPending=true;ui.removeCallbacks(unlockNotices);
    revision++;notifications=List.of();count=0;music.stop();reading=filter="";fn=upper=symbols=false;
    homeSwipeEntry=-1;homeReturnEligible=false;previewNoticeKey=null;
    if(page==Page.NOTICE)page=Page.HOME;
    noticeDetail=null;
    if(page==Page.HOME){query="";hits=List.of();manual=false;chosenSearchId=null;failedSearchId=null;}
    render();
   }else{
    noticeUnlockPending=true;scheduleUnlockNotices();
    if(active&&Intent.ACTION_USER_PRESENT.equals(in.getAction()))music.start();
   }
  }
 };
 boolean night(){return !light;}
 void infoChanged(){if(active)refreshHome();}
 void infoSettings(){go(Page.DISPLAY);}
 void homeOptionsScreen(){render();}

 boolean symbols,active,changingSize;
 int generation;
 Future<?> pending;
 final Runnable noticesChanged=()->refreshNotices();
 final BroadcastReceiver packagesChanged=new BroadcastReceiver(){
  public void onReceive(Context context,Intent intent){
   if(Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())&&!intent.getBooleanExtra(Intent.EXTRA_REPLACING,false)&&intent.getData()!=null){
    String pkg=intent.getData().getSchemeSpecificPart();var edit=prefs.edit();
    for(String key:List.of(NoticeListener.APPS,NoticeListener.TEXT,NoticeListener.PRIVATE_APPS,NoticeListener.KNOWN)){
     // Do not re-enable a deliberately hidden package after a reinstall.
     if(key.equals(NoticeListener.KNOWN) && !prefs.getStringSet(NoticeListener.APPS,Set.of()).contains(pkg))continue;
     var selected=new HashSet<>(prefs.getStringSet(key,Set.of()));
     if(selected.remove(pkg))edit.putStringSet(key,selected);
    }
    for(char letter='A';letter<='Z';letter++)if(KeyInput.belongsTo(binding(""+letter),pkg))edit.putString("fn."+letter,"");
    edit.apply();refreshNotices();
   }
   AppCatalog.invalidate();if(active)reload();
  }
 };
 boolean isSetting(){return switch(page){case SETTINGS,INPUT,DISPLAY,NOTIFICATIONS,LIST,APPEAR,SOURCES,SITES,ABC_SIZE,HELP->true;default->false;};}
 boolean preferDevice(){
  if(this instanceof HomeActivity)return !prefs.getBoolean("homeABC.v1",true);
  if(this instanceof SearchShortcut||PaletteWidgets.SEARCH.equals(getIntent().getAction()))return !prefs.getBoolean("shortcutABC",false);
  return !prefs.getBoolean("startABC",false)&&prefs.getBoolean("openKeyboard",true);
 }
 boolean composing(){return editor!=null&&BaseInputConnection.getComposingSpanStart(editor.getText())>=0;}
 AlertDialog.Builder dialog(){return new AlertDialog.Builder(this,light?R.style.RinmadoDialogLight:R.style.RinmadoDialogDark);}
 boolean launch(Intent in){
  if(in!=null)try{startActivity(in);return true;}catch(RuntimeException ignored){}
  say("開くアプリが見つかりません");return false;
 }
 void say(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void reload(){
  int token=++generation;
  worker.execute(()->{
   try{var data=model.load();ui.post(()->{
    if(isDestroyed()||!active||token!=generation)return;
    boolean agendaChanged=!Objects.equals(agenda,data.event());
    all=data.all();quick=data.quick();agenda=data.event();scene=data.scene();ready=true;
    if(NoticeListener.includeNew(prefs,appPackages())){
     refreshNotices();
     if(page==Page.NOTIFICATIONS)render();
    }
    if(data.unavailable())say("読み込めない検索元があります");
    if(!query.isBlank())lookup();
    if(page==Page.APPS)refreshLibrary();
    else if(agendaChanged&&wide()&&!designB())refreshHome();
    else refreshHomeCards();
   });}catch(InterruptedException e){Thread.currentThread().interrupt();}
    catch(RuntimeException e){ui.post(()->{if(active)say("検索元を読み込めませんでした");});}
  });
 }
 void refreshHome(){
  if(page!=Page.HOME||above==null)return;
  if(pressPage==Page.HOME){homeRefreshPending=true;return;}
  if(designB()){
   refreshPlayer();refreshHomeCards(true);
   return;
  }
  if(info!=null)fillInfo();
  if(!manual&&!device&&query.isEmpty()){above.removeAllViews();line.removeAllViews();idle(height<700||height<785&&quickNames);}
 }

 final ExecutorService worker=Executors.newSingleThreadExecutor();
 final Handler ui=new Handler(Looper.getMainLooper());
 int revision=0;

 int dp(float n){return Math.round(n*density);}
 LinearLayout.LayoutParams box(int w,int h){return new LinearLayout.LayoutParams(w,h);}
 LinearLayout.LayoutParams flex(int w,int h,float by){return new LinearLayout.LayoutParams(w,h,by);}
 LinearLayout group(boolean vert){var v=new LinearLayout(this);v.setOrientation(vert?1:0);v.setGravity(CENTER_VERTICAL);v.setBaselineAligned(false);return v;}
 LinearLayout col(){return group(true);}
 LinearLayout row(){return group(false);}
 TextView tx(String s,float size,int color){var t=new TextView(this);t.setText(s);t.setTextColor(color);t.setGravity(START|CENTER_VERTICAL);t.setTextSize(size);t.setIncludeFontPadding(false);return t;}
 TextView strong(String s,float size,int color){var t=tx(s,size,color);t.setTypeface(Typeface.create("sans-serif-medium",0));return t;}
 GradientDrawable round(int c,float r){var d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(r));return d;}
 void inset(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
 void gap(LinearLayout p,int h){p.addView(new Space(this),box(1,dp(h)));}
 void spring(LinearLayout p){p.addView(new Space(this),flex(0,0,1));}
 void click(View t,String label,int c,int r,Runnable run){
  t.setContentDescription(label);t.setFocusable(true);
  t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf((accent&0xffffff)|0x50000000),round(c,r),round(-1,r)));
  t.setOnClickListener(v->run.run());
 }
 TextView action(String text,Runnable run){var v=strong(text,15,accent);v.setGravity(CENTER);inset(v,9,5);v.setMinHeight(dp(48));click(v,text,0,16,run);return v;}
 void hide(){
  drawerComposition=null;
  getWindow().getInsetsController().hide(WindowInsets.Type.ime());
 }
 void trace(String what){if(android.util.Log.isLoggable("RinTiming",android.util.Log.DEBUG))android.util.Log.d("RinTiming",what+" "+SystemClock.uptimeMillis());}
 void nextFrame(View view,String what){
  if(!android.util.Log.isLoggable("RinTiming",android.util.Log.DEBUG))return;
  var observer=view.getViewTreeObserver();
  if(what.equals("input-draw") && view.isHardwareAccelerated())
   observer.registerFrameCommitCallback(()->{if(view==editor && view.isShown())trace("input-frame");});
  observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   public boolean onPreDraw(){if(observer.isAlive())observer.removeOnPreDrawListener(this);
    else if(view.getViewTreeObserver().isAlive())view.getViewTreeObserver().removeOnPreDrawListener(this);
    if(view.isAttachedToWindow())trace(what);
    return true;}
  });
 }
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  prefs=getSharedPreferences("rinmado",0);
  prefs.registerOnSharedPreferenceChangeListener(preferencesChanged);
  model=new Catalog(this,prefs);controls=new QuickControls(this);widgets=new WidgetBoard(this,prefs);
  setRecentsScreenshotEnabled(false);
  backdrop=new HomeBackdrop(this,prefs,worker);weather=new Sky(this,prefs);music=new MusicStrip(this,prefs);
  var screenActions=new IntentFilter(Intent.ACTION_SCREEN_OFF);
  screenActions.addAction(Intent.ACTION_SCREEN_ON);screenActions.addAction(Intent.ACTION_USER_PRESENT);
  registerReceiver(screen,screenActions,RECEIVER_NOT_EXPORTED);

  IntentFilter packages=new IntentFilter();packages.addDataScheme("package");
  for(String a:List.of(Intent.ACTION_PACKAGE_ADDED,Intent.ACTION_PACKAGE_REMOVED,Intent.ACTION_PACKAGE_CHANGED))packages.addAction(a);
  registerReceiver(packagesChanged,packages,RECEIVER_NOT_EXPORTED);
  if(Build.VERSION.SDK_INT>=34)overrideActivityTransition(OVERRIDE_TRANSITION_OPEN,0,0);
  getWindow().setDecorFitsSystemWindows(false);
  getWindow().setStatusBarColor(Color.TRANSPARENT);getWindow().setStatusBarContrastEnforced(false);
  var windowContent=new FrameLayout(this);
  backdrop.show(false);
  windowContent.addView(backdrop,new FrameLayout.LayoutParams(FULL,FULL));
  shell=new FrameLayout(this);
  windowContent.addView(shell,new FrameLayout.LayoutParams(FULL,FULL));
  setContentView(windowContent);
  getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
  shell.setOnApplyWindowInsetsListener((v,i)->{
   applySafeArea(i);updateSystemBarIcons();
   boolean imeVisible=i.isVisible(WindowInsets.Type.ime());
   if(imeVisible&&drawerComposition!=null)ui.post(this::restoreDrawerComposition);
   if(abc!=null)abc.setVisibility(!imeVisible&&(!device||page==Page.ABC_SIZE)?View.VISIBLE:View.GONE);
   if(page==Page.HOME&&device){
    if(imeVisible){
     deviceImeWasVisible=true;returnToAbcPending=false;
    }else if(deviceImeWasVisible){
     deviceImeWasVisible=false;returnToAbcPending=true;
     ui.post(this::finishImeDismissal);
    }
   }
   return i;
  });
  shell.addOnLayoutChangeListener((v,l,t,r,b,x,y,a,z)->{if(r-l!=a-x||b-t!=z-y)renderWindowChange();});
  begin(getIntent());
 }
 boolean deviceImeWasVisible,returnToAbcPending,reopenImeOnResize;
 void resetImeDismissal(){deviceImeWasVisible=returnToAbcPending=reopenImeOnResize=false;}
 void finishImeDismissal(){
  if(!returnToAbcPending||page!=Page.HOME||!device||changingSize||!hasWindowFocus())return;
  var insets=shell.getRootWindowInsets();
  if(insets!=null&&!insets.isVisible(WindowInsets.Type.ime()))returnToAbc();
 }
 void useDeviceIme(){
  resetImeDismissal();
  fn=symbols=upper=false;device=true;manual=true;
  render();
 }
 void returnToAbc(){
  boolean hadComposition=composing();
  // Preserve the current reading as local search text when leaving the IME.
  if(hadComposition)BaseInputConnection.removeComposingSpans(editor.getText());
  resetImeDismissal();
  fn=symbols=upper=device=false;manual=!query.isEmpty();
  if(!manual)homeSwipeEntry=-1;
  hide();render();
  if(hadComposition&&!query.isBlank())lookup();
 }
 final InputSurface.BottomSpace bottomSpace = new InputSurface.BottomSpace();
 int barOverlap;
 void keyboardInsets(LinearLayout board){
  int foot=barOverlap==0?dp(5):Math.max(dp(5),barOverlap-dp(8));
  board.setPadding(dp(4),dp(5),dp(4),foot);
 }
 void applySafeArea(WindowInsets i){
  if(i==null)return;
  Insets safe=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
  Rect bounds=getWindowManager().getCurrentWindowMetrics().getBounds();
  float densityNow=getResources().getDisplayMetrics().density;
  int buttons=i.getInsets(WindowInsets.Type.tappableElement()).bottom;
  int pad=isInMultiWindowMode()?0:bottomSpace.extra(Math.round(bounds.width()/densityNow),
    Math.round(bounds.height()/densityNow),Math.round(buttons/densityNow),prefs.getInt("one.bottomSpace",0));
  Insets ime=i.getInsets(WindowInsets.Type.ime());
  barOverlap=InputSurface.gestureInset((page==Page.HOME && !device||page==Page.ABC_SIZE) && !i.isVisible(WindowInsets.Type.ime()),
    i.getInsets(WindowInsets.Type.navigationBars()).bottom,safe.bottom,buttons,ime.bottom,
    i.getInsets(WindowInsets.Type.displayCutout()).bottom,pad,isInMultiWindowMode());
  shell.setPadding(Math.max(safe.left,ime.left),safe.top,Math.max(safe.right,ime.right),
    Math.max(safe.bottom-barOverlap+Math.round(pad*densityNow),ime.bottom));
  if(abc!=null)keyboardInsets(abc);
  if(info!=null)info.setPadding(info.getPaddingLeft(),info.getPaddingTop(),info.getPaddingRight(),dp(8)+barOverlap);
 }
 boolean transientHome(){
  return page==Page.NOTICE || page==Page.HOME
      && (manual||!query.isEmpty()||device!=preferDevice()||upper||symbols||fn);
 }
 void begin(Intent in){
  fromNotice=false;filter=reading="";noticeAutoReveal=false;homeSwipeEntry=-1;
  // An idle HOME already has a complete keyboard. Do not detach it between
  // onNewIntent and the first touch of the next foreground session.
  if(this instanceof HomeActivity && Intent.ACTION_MAIN.equals(in.getAction()) &&
     (page==Page.HOME || retained!=null && base!=null) && !device && !preferDevice() && !upper && !symbols && !fn &&
     !manual && query.isEmpty() && abc!=null && abc.isAttachedToWindow() && abc.isLaidOut()
     && renderedPreferences==preferencesRevision){
   if(page!=Page.HOME)reveal();
   else trace("reuse-home");
   return;
  }
  if(page==Page.BOARD && widgets.editing)widgets.discard();
  librarySettings=false;revision++;manual=false;fn=false;upper=false;symbols=false;query="";hits=List.of();selection=0;filter=reading=settingsQuery="";
  chosenSearchId=null;failedSearchId=null;noticeDetail=null;abandonAbcTrial();
  page=RecommendedWidget.SETTINGS.equals(in.getAction())?Page.DISPLAY:PaletteWidgets.PIN_SETUP.equals(in.getAction())?Page.SETTINGS:Page.HOME;
  resetImeDismissal();device=page==Page.HOME&&preferDevice();
  if(!device)hide();
  if(shell.getWidth()>0)render();
 }
 @Override public void onNewIntent(Intent in){
  super.onNewIntent(in);setIntent(in);
  if(designB()&&Intent.ACTION_MAIN.equals(in.getAction())&&!homeLaunchComplete&&!webLaunched){
   if(page==Page.BOARD&&widgets.editing)widgets.discard();
   abandonAbcTrial();
   if(!device&&manual&&query.isBlank()&&page!=Page.HOME){
    manual=false;query="";
   }
   if(page!=Page.HOME)go(Page.HOME);
   else if(device&&!preferDevice()&&query.isBlank()){
    query="";returnToAbc();
   }
   else if(!device&&manual&&query.isBlank())returnToPreview();
   else if(!transientHome()&&renderedPreferences!=preferencesRevision)render();
   else trace("reuse-home");
  }else begin(in);
  homeLaunchComplete=false;webLaunched=false;
 }
 @Override public void onResume(){
  super.onResume();trace("resume");active=true;
  if(designB()&&(homeLaunchComplete||webLaunched)){
   begin(new Intent(Intent.ACTION_MAIN));
   homeLaunchComplete=false;
  }
  webLaunched=false;
  if(this instanceof HomeActivity && page==Page.HOME && !device && returningHome){
   enteringHome=true;
   if(abc!=null)abc.setAlpha(.54f);
   // Some devices omit the transition callback. This affects paint only.
   ui.postDelayed(finishHint,900);
  }
  returningHome=false;
  if(page==Page.NOTIFICATIONS)render();
  if(page==Page.HOME&&!device){hide();if(abc!=null&&abc.isShown()){abc.invalidate();keyFrame();}}
  if(enteringHome && shell.isAttachedToWindow()){
   // Let the window submit a frame before synchronous service calls and
   // rebuilding the info pane. No delay or input gate on the keyboard.
   servicesPending=true;
   pendingServices=new ViewTreeObserver.OnPreDrawListener(){
    @Override public boolean onPreDraw(){
     if(pendingServices==this){
      clearPendingServices();
      if(shell.isHardwareAccelerated()){
       int turn=foregroundTurn;
       shell.getViewTreeObserver().registerFrameCommitCallback(()->{
        if(active && turn==foregroundTurn && servicesPending)startServices.run();
       });
       // Surface may be destroyed before commit. Never block keyboard input.
       ui.postDelayed(startServices,250);
      }else ui.post(startServices);
     }
     return true;
    }
   };
   shell.getViewTreeObserver().addOnPreDrawListener(pendingServices);
   shell.invalidate();
  }else resumeServices();
 }
 ViewTreeObserver.OnPreDrawListener pendingServices;
 int foregroundTurn;
 boolean servicesPending;
 final Runnable startServices=()->{
  if(!servicesPending)return;
  servicesPending=false;ui.removeCallbacks(this.startServices);
  resumeServices();
 };
 void clearPendingServices(){
  ui.removeCallbacks(startServices);
  if(pendingServices!=null){
   var tree=shell.getViewTreeObserver();
   if(tree.isAlive())tree.removeOnPreDrawListener(pendingServices);
   pendingServices=null;
  }
 }
 void resumeServices(){
  if(!active || isDestroyed())return;
  trace("services");
  widgets.host.listen(true);
  NoticeListener.observers.add(noticesChanged);controls.start();
  if(prefs.getBoolean(NoticeListener.ENABLED,true)){
   NoticeListener.reconnect(this);
   if(!NoticeListener.ready(this))noticeUnlockPending=true;
   scheduleUnlockNotices();
  }
  refreshNotices();music.start();if(prefs.getInt("sky",0)>0)weather.refresh(false);reload();
 }
 boolean returningHome,enteringHome,webLaunched,homeLaunchComplete;
 final Runnable finishHint=this::finishHint;
 void finishHint(){
  ui.removeCallbacks(finishHint);
  if(!enteringHome)return;
  enteringHome=false;
  if(abc!=null && page==Page.HOME){
   abc.setAlpha(1f);
   if(!device && active && abc.isShown())nextFrame(abc,"ABC-lit");
  }
 }
 @Override public void onEnterAnimationComplete(){
  super.onEnterAnimationComplete();trace("enter-finished");finishHint();
 }
 @Override public void onPause(){
  drawerComposition=null;
  pressPage=null;homeRefreshPending=libraryRefreshPending=noticeRefreshPending=false;
  homeCardsPending=false;
  active=false;foregroundTurn++;servicesPending=false;clearPendingServices();keyOrigin=null;finishHint();music.stop();generation++;revision++;NoticeListener.observers.remove(noticesChanged);controls.stop();
  ui.removeCallbacks(unlockNotices);
  boolean clearPrivate=count>0 || prefs.getBoolean("player",false);
  notifications=List.of();count=0;
  if(designB())refreshPlayer();
  if(page==Page.NOTICE){refreshHomeCards(true);renderNoticeAt(0,false);}
  else if(page==Page.BOARD)render();
  else if(clearPrivate){
   if(designB()&&page==Page.HOME){refreshHomeCards(true);}
   else refreshHome();
  }
  super.onPause();
 }
 @Override public void onStart(){
  super.onStart();
  // HOME can draw its retained keyboard without a round trip to AppWidgetService.
  if(!(this instanceof HomeActivity && returningHome && page==Page.HOME && !device))widgets.host.listen(true);
 }
 @Override public void onStop(){returningHome=true;widgets.host.listen(false);super.onStop();}
 @Override public void onWindowFocusChanged(boolean yes){
  super.onWindowFocusChanged(yes);
  if(yes){
   trace("focus");
   if(drawerComposition!=null)restoreDrawerComposition();
   if(!device&&page==Page.HOME)hide();else finishImeDismissal();
   scheduleUnlockNotices();
  }
 }
 @Override public void onDestroy(){
  prefs.unregisterOnSharedPreferenceChangeListener(preferencesChanged);
  unregisterReceiver(screen);unregisterReceiver(packagesChanged);widgets.host.close();backdrop.stop();revision++;worker.shutdownNow();ui.removeCallbacksAndMessages(null);super.onDestroy();
 }
 final Runnable finishSizeChange=()->{
  restoreDrawerComposition();
  changingSize=false;
  if(reopenImeOnResize){
   reopenImeOnResize=false;
   var insets=shell.getRootWindowInsets();
   if(page==Page.HOME&&device&&editor!=null&&insets!=null&&!insets.isVisible(WindowInsets.Type.ime())){
    resetImeDismissal();
    editor.requestFocus();
    getWindow().getInsetsController().show(WindowInsets.Type.ime());
    return;
   }
  }
  finishImeDismissal();
 };
 @Override public void onConfigurationChanged(Configuration c){
  if(page==Page.APPS&&drawerOrientation!=c.orientation){
   rememberDrawerComposition();drawerOrientation=c.orientation;
  }
  super.onConfigurationChanged(c);changingSize=true;
  if(page==Page.HOME&&device)reopenImeOnResize=true;
  ui.removeCallbacks(finishSizeChange);
  shell.post(this::renderWindowChange);
  ui.postDelayed(finishSizeChange,350);
 }


 boolean designB(){return this instanceof HomeActivity;}
 boolean wide(){return width>=680&&height>=430&&scale<1.45&&prefs.getBoolean("pair",true);}
 boolean splitHome(){
  return designB()&&prefs.getBoolean("pair",true)&&scale<1.45
      &&AppLayout.hasRoomForHomePanes(width,height);
 }
 int paneGap(){return width<640?12:16;}
 int infoWidth(){
  int usable=width-paneGap();
  return Math.min(usable/2,usable-322);
 }
 LinearLayout splitPanes(LinearLayout container,LinearLayout leftPane,LinearLayout rightPane,int leftWidth){
  var split=row();container.addView(split,flex(FULL,0,1));
  split.addView(leftPane,box(dp(leftWidth),FULL));
  var gutter=new View(this);gutter.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
  split.addView(gutter,box(dp(paneGap()),FULL));split.addView(rightPane,flex(0,FULL,1));
  return split;
 }
 boolean lightTheme(){
  int theme=prefs.getInt("theme",2);
  return theme==1||theme==0&&(getResources().getConfiguration().uiMode&48)==16;
 }
 void readWindowSize(){
  applySafeArea(shell.getRootWindowInsets());
  density=getResources().getDisplayMetrics().density;scale=getResources().getConfiguration().fontScale;
  width=Math.round((shell.getWidth()-shell.getPaddingLeft()-shell.getPaddingRight())/density);
  height=Math.round(shell.getHeight()/density);
 }
 void renderWindowChange(){
  if(isDestroyed()||shell.getWidth()<1)return;
  if(page!=Page.APPS||drawerSearch==null||!drawerSearch.isAttachedToWindow()||light!=lightTheme()){
   int scroll=page==Page.NOTICE&&sheetScroll!=null?sheetScroll.getScrollY():0;
   if(scroll>0)renderNoticeAtAfterResize(scroll);else render();
   return;
  }
  int oldWidth=width,oldHeight=height;
  float oldDensity=density,oldScale=scale;
  readWindowSize();
  boolean textMetricsChanged=oldDensity!=density||oldScale!=scale;
  if(width==oldWidth&&height==oldHeight&&!textMetricsChanged)return;

  // Keep the focused editor and its InputConnection attached. Recreating it
  // from drawerQuery loses the composing span and the current selection.
  drawerResized=true;
  if(textMetricsChanged)drawerSearch.setTextSize(16);
  refreshLibrary();
 }
 boolean applyWallpaper(){
  boolean visible=backdrop.hasWallpaper()&&(page==Page.HOME||page==Page.NOTICE||page==Page.EDIT||page==Page.CLOCK);
  backdrop.show(visible);
  shell.setBackgroundColor(visible?Color.TRANSPARENT:bg);
  updateSystemBarIcons();
  return visible;
 }
 void updateSystemBarIcons(){
  if(shell==null||isDestroyed())return;
  var controller=getWindow().getInsetsController();
  if(controller==null)return;
  var insets=shell.getRootWindowInsets();
  int top=insets==null?dp(24):insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
  int status=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
  int navigation=WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
  boolean darkStatus=backdrop.isShown()?backdrop.darkStatusIcons(light,top):light;
  controller.setSystemBarsAppearance((darkStatus?status:0)|(light?navigation:0),status|navigation);
 }
 void render(){
  if(isDestroyed()||shell.getWidth()<1)return;
  renderedPreferences=preferencesRevision;
  drawerResized=false;drawerComposition=null;drawerInput=restoredDrawerInput=null;
  readWindowSize();
  light=lightTheme();
  quickNames=prefs.getBoolean("suggestionNames",designB());labels=prefs.getBoolean("listNames",true);
  style=prefs.getInt("face",0);removed=style==3;clockMoved=prefs.getBoolean("one.clockLow",false);
  if(page==Page.HOME&&!prefs.getBoolean("statusBarVisible",true))getWindow().getInsetsController().hide(WindowInsets.Type.statusBars());
  else getWindow().getInsetsController().show(WindowInsets.Type.statusBars());
  bg=light?0xffecf1f4:0xff17232e;ink=light?0xff172a3a:0xffedf4fa;dim=light?0xff495f72:0xffb1c3d2;
  accent=light?0xff174f95:0xffa9d0ff;paper=light?0xfffafbfc:0xff1f2e3a;
  stroke=light?0xffc2cfd9:0xff42596b;keyFace=light?0xffe4ebf0:0xff243744;
  selected=light?0xffd9e8f9:0xff293f56;danger=light?0xff962d40:0xffffb4bc;
  getWindow().setNavigationBarContrastEnforced(false);
  boolean wallpaper=applyWallpaper();
  if(editor!=null&&editor.getParent() instanceof ViewGroup owner)owner.removeView(editor);
  if(editor!=null&&!query.contentEquals(editor.getText()))editor=null;
  shell.removeAllViews();retained=null;base=null;coveredHome=null;abc=null;mask=null;above=null;
  homeQuick=homeActions=infoNotices=resultsArea=homePlayer=null;homeEvent=null;homeWidgets=null;settingsSearch=null;
  sheetScroll=null;quickScroll=null;noticeHeader=sheetHandle=null;notificationCards.clear();
  if(page==Page.NOTICE||prefs.getBoolean(NoticeListener.ENABLED,true)&&NoticeListener.permitted(this))
   getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
  main=col();shell.addView(main,new FrameLayout.LayoutParams(FULL,FULL));
  if(page!=Page.HOME||!device)hide();
  info=null; if(page==Page.BOARD){widgets.show(main);return;}
  if(page==Page.APPS){
   library();return;
  }
  if(page==Page.ABC_SIZE){abcSizeScreen();return;}
  if(isSetting()){settings();return;}
  if(splitHome()){
   info=col();var input=col();boolean left=prefs.getBoolean("boardLeft",true);
   splitPanes(main,left?info:input,left?input:info,left?infoWidth():width-paneGap()-infoWidth());
   main=input;
   if(!wallpaper)info.setBackgroundColor(keyFace);
   info.setPadding(dp(10),dp(8),dp(10),dp(8)+barOverlap);
   fillInfo();
  }else if(wide()&&!designB()){
   var split=row();main.addView(split,box(FULL,FULL));
   info=col();main=col();
   boolean left=prefs.getBoolean("boardLeft",true);
   split.addView(left?info:main,flex(0,FULL,1));split.addView(left?main:info,flex(0,FULL,1));
   info.setPadding(dp(18),dp(8),dp(18),dp(8)+barOverlap);fillInfo();
  }
  home();
  if(page!=Page.HOME){
   shell.getChildAt(shell.getChildCount()-1).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
   showHomeNoticeSurfaces(false);abc.setAlpha(designB()?1f:0f);overlay();
  }
  else if(abc!=null&&abc.getVisibility()==0){
   keyFrame();
  }
 }
 void showHomeNoticeSurfaces(boolean visible){
  int state=visible?View.VISIBLE:View.INVISIBLE;
  if(line!=null)line.setVisibility(state);
  if(infoNotices!=null)infoNotices.setVisibility(state);
 }
 void coverHome(){
  base=main;coveredHome=shell.getChildAt(shell.getChildCount()-1);
  coveredHome.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
  hide();
  if(page==Page.APPS){
   applyWallpaper();coveredHome.setVisibility(View.INVISIBLE);
   main=col();retained=main;shell.addView(main,new FrameLayout.LayoutParams(FULL,FULL));library();
  }else{
   showHomeNoticeSurfaces(false);abc.setAlpha(designB()?1f:0f);overlay();retained=shell.getChildAt(shell.getChildCount()-1);
  }
 }
 void coverWithLibrary(){
  if(abc!=null)coverHome();
  else{
   main.setVisibility(View.INVISIBLE);
   main=col();shell.addView(main,new FrameLayout.LayoutParams(FULL,FULL));library();
  }
 }
 void go(Page p){
  if(p==Page.NOTICE&&page==Page.NOTICE){renderNoticeAt(0,false);return;}
  if(page==Page.LIST&&p==Page.SETTINGS&&librarySettings){librarySettings=false;p=Page.APPS;}
  if(p!=page||p==Page.BOARD&&widgets.editing){
   homeSwipeEntry=-1;homeReturnEligible=false;
  }
  if(p==Page.HOME&&page==Page.NOTICE)noticeDetail=null;
  if(p==Page.HOME&&retained!=null&&base!=null&&abc!=null&&!device&&!manual&&query.isEmpty()){
   reveal();return;
  }
  if(page==Page.HOME&&(p==Page.APPS||p==Page.NOTICE)){
   if(p==Page.APPS)drawerQuery="";
   if(!device&&!manual&&query.isEmpty()&&abc!=null){
    page=p;coverHome();return;
   }
  }
  page=p;render();
 }
 void back(){
  trace("back-"+page);
  switch(page){
   case HOME->{
    if(device)returnToAbc();
    else if(designB()&&!fn&&!upper&&!symbols&&(manual||!query.isEmpty()))returnToPreview();
    else if(!query.isEmpty()||manual||fn||upper||symbols){
     homeSwipeEntry=-1;query="";manual=false;fn=upper=symbols=false;hits=List.of();chosenSearchId=failedSearchId=null;render();
    }else if(!(this instanceof HomeActivity))finish();
   }
   case NOTIFICATIONS->{boolean backToNotice=fromNotice;fromNotice=false;go(backToNotice?Page.NOTICE:Page.SETTINGS);}
   case INPUT,APPEAR,DISPLAY,HELP->go(Page.SETTINGS);
   case LIST->go(librarySettings?Page.SETTINGS:Page.DISPLAY);
   case SOURCES->go(Page.SETTINGS);
   case SITES->go(Page.INPUT);
   case ABC_SIZE->{abandonAbcTrial();go(Page.INPUT);}
   case CLOCK->go(parent);
   case SETTINGS->{settingsQuery="";resetImeDismissal();if(!manual)device=preferDevice();go(Page.HOME);}
   case BOARD->widgets.back();
   case APPS->{
    drawerComposition=null;
    if(shell.getRootWindowInsets()!=null&&shell.getRootWindowInsets().isVisible(WindowInsets.Type.ime()))hide();
    else if(!drawerQuery.isEmpty()&&drawerSearch!=null)drawerSearch.setText("");
    else go(Page.HOME);
   }
   default->go(Page.HOME);
  }
 }
 class Mark extends View{
  String id;Paint p=new Paint(3);
  Mark(String id){super(PaletteActivity.this);this.id=id;setImportantForAccessibility(2);}
  public CharSequence getAccessibilityClassName(){return isClickable()?"android.widget.Button":"android.view.View";}
  protected void onDraw(Canvas c){
   c.translate(getWidth()/2f,getHeight()/2f);c.scale(density,density);drawMark(c,p,id);
  }
 }
 void drawMark(Canvas c,Paint p,String id){
   p.setStrokeWidth(1.85f);p.setStrokeCap(Paint.Cap.ROUND);
   p.setColor(ink);p.setStyle(Paint.Style.STROKE);
   switch(id){
    case "expand","collapse"->{
     int direction=id.equals("expand")?1:-1;
     c.drawLine(-5,-2*direction,0,3*direction,p);
     c.drawLine(0,3*direction,5,-2*direction,p);
    }
    case "globe"->{
     c.drawCircle(0,0,9,p);c.drawOval(-4,-9,4,9,p);c.drawLine(-9,0,9,0,p);
    }
    case "search"->{c.drawCircle(-2,-2,6.6f,p);c.drawLine(3,3,9,9,p);}
    case "grid"->{p.setStyle(Paint.Style.FILL);for(int x=-7;x<=7;x+=7)for(int y=-7;y<=7;y+=7)c.drawRoundRect(x-2,y-2,x+2,y+2,1,1,p);}
    case "close"->{c.drawLine(-6,-6,6,6,p);c.drawLine(6,-6,-6,6,p);}
    case "back"->{c.drawLine(-9,0,9,0,p);c.drawLine(-9,0,-2,7,p);c.drawLine(-9,0,-2,-7,p);}
    case "bell"->{p.setColor(accent);c.drawArc(-7,-9,7,5,180,180,false,p);c.drawLine(-7,-2,-9,5,p);c.drawLine(7,-2,9,5,p);c.drawLine(-9,5,9,5,p);c.drawArc(-2,7,2,10,0,180,false,p);}
    case "camera"->{
     c.drawRoundRect(-10,-6,10,8,3,3,p);c.drawCircle(0,1,4,p);c.drawLine(-4,-9,4,-9,p);
    }
    case "agenda"->{
     c.drawRoundRect(-9,-8,9,9,3,3,p);c.drawLine(-9,-3,9,-3,p);
     for(int x:new int[]{-4,4})c.drawLine(x,-10,x,-6,p);
     c.drawLine(-4,2,2,2,p);
    }
    case "light"->{
     c.drawRoundRect(-6,-10,6,-6,1,1,p);c.drawLine(-6,-6,-3,-1,p);c.drawLine(6,-6,3,-1,p);
     c.drawRoundRect(-3,-1,3,10,1,1,p);c.drawPoint(0,3,p);
    }
    case "settings"->{
     c.drawCircle(0,0,3,p);c.drawCircle(0,0,7,p);
     for(int i=0;i<8;i++){c.drawLine(0,-7,0,-10,p);c.rotate(45);}
    }
    case "sound","volume"->{
     Path outline=new Path();outline.moveTo(-9,-3);outline.lineTo(-5,-3);outline.lineTo(0,-8);
     outline.lineTo(0,8);outline.lineTo(-5,3);outline.lineTo(-9,3);outline.close();c.drawPath(outline,p);
     c.drawArc(-4,-5,5,5,-42,84,false,p);if(id.equals("volume"))c.drawArc(-9,-10,10,10,-42,84,false,p);
    }
    case "battery"->{c.drawRoundRect(-10,-5,7,5,2,2,p);c.drawLine(10,-2,10,2,p);c.drawLine(-6,-2,-6,2,p);}
    case "more"->{p.setStrokeWidth(4);for(int x=-6;x<=6;x+=6)c.drawPoint(x,0,p);}
    case "next"->{p.setColor(accent);c.drawLine(-3,-6,3,0,p);c.drawLine(3,0,-3,6,p);}
    case "arrow"->{p.setColor(dim);c.drawLine(-2,-5,3,0,p);c.drawLine(3,0,-2,5,p);}
    case "up"->{c.drawLine(-6,3,0,-3,p);c.drawLine(6,3,0,-3,p);}
   }
 }
 Drawable fnIcon(String value){
  final Drawable drawable;
  String mark=value.equals("notices")?"bell":value;
  switch(mark){
   case "bell","camera","light","settings","sound","volume"->{
    drawable=new Drawable(){
     final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
     @Override public void draw(Canvas canvas){
      var bounds=getBounds();
      int state=canvas.save();
      canvas.translate(bounds.exactCenterX(),bounds.exactCenterY());
      canvas.scale(bounds.width()/24f,bounds.height()/24f);
      drawMark(canvas,pen,mark);
      canvas.restoreToCount(state);
     }
     @Override public void setAlpha(int alpha){pen.setAlpha(alpha);}
     @Override public void setColorFilter(ColorFilter filter){pen.setColorFilter(filter);}
     @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    };
   }
   default->{
    Drawable appIcon=null;
    for(var entry:all)if(entry.id().equals(value)&&entry.icon()!=null){
     try{appIcon=getPackageManager().getActivityIcon(entry.icon());}
     catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
     break;
    }
    drawable=appIcon;
   }
  }
  if(drawable!=null)drawable.setBounds(0,0,dp(19),dp(19));
  return drawable;
 }
 View icon(String name,String label,Runnable run){var v=new Mark(name);click(v,label,0,22,run);v.setImportantForAccessibility(1);v.setTooltipText(label);return v;}
 void tool(LinearLayout p,String id,String desc,Runnable action){p.addView(icon(id,desc,action),box(dp(48),dp(48)));}

 View logo(Entry entry,int side,int badge){
  var f=new FrameLayout(this);
  var pic=new ImageView(this);
  if(entry.icon()!=null)AppIcons.bind(pic,entry.icon());
  else pic.setImageResource(entry.kind()==Kind.CONTACT?android.R.drawable.ic_menu_myplaces:android.R.drawable.ic_menu_search);
  f.addView(pic,new FrameLayout.LayoutParams(dp(side),dp(side),BOTTOM|CENTER_HORIZONTAL));
  if(badge>0){
   var t=strong(badge>99?"99+":""+badge,10/scale,0xffffffff);t.setGravity(CENTER);t.setMinWidth(dp(16));inset(t,3,0);
   t.setBackground(round(0xffb62d43,9));
   var lp=new FrameLayout.LayoutParams(FIT,dp(17),TOP|CENTER_HORIZONTAL);lp.leftMargin=0;
   t.setTranslationX(dp(side/2-4-(badge>99?3:0)));f.addView(t,lp);
  }
  f.setImportantForAccessibility(4);return f;
 }
 LinearLayout tiles(List<Entry> ids,int columns,boolean names,boolean all){
  var grid=col();int size=all?38:designB()?42:37;
  for(int r=0;r<ids.size();r+=columns){
   var band=row();band.setGravity(TOP);grid.addView(band,box(FULL,FIT));
   for(int j=0;j<columns;j++){
    if(j+r>=ids.size()){spring(band);continue;}
    Entry id=ids.get(r+j);String name=id.title();int badge=badge(id);
    var item=col();item.setGravity(TOP|CENTER_HORIZONTAL);gap(item,3);
    item.addView(logo(id,size,badge),box(FULL,dp(size+6)));
    if(names){
     gap(item,5);var t=tx(name,12,ink);t.setGravity(TOP|CENTER_HORIZONTAL);t.setMaxLines(2);t.setEllipsize(TextUtils.TruncateAt.END);
     t.setLines(2);if(!all)tintWallpaperText(t,ink);item.addView(t,box(FULL,FIT));}
    item.setMinimumHeight(dp(52));gap(item,4);
    click(item,name+" を開く"+(badge>0?"、通知"+badge+"件":""),0,12,()->open(id));
    item.setOnLongClickListener(v->{more(id,!all);return true;});
    band.addView(item,flex(0,FIT,1));
   }
  }return grid;
 }
 void modifyClock(){
  if(page==Page.CLOCK)return;
  draft=style;moveDraft=clockMoved;parent=page;go(Page.CLOCK);
 }
 int ink(){return ink;}
 int tint(){return accent;}
 void openClock(boolean ignored){launch(new Intent(this,ClockWidget.Open.class).putExtra("target",R.id.clock_time));}
 int clockHeight(boolean compact){
  boolean large=prefs.getBoolean("one.largeClock",true);
  if(designB()&&large)return compact?88:wide()?128:148;
  return compact?(large?72:64):wide()?(large?112:98):(large?130:114);
 }
 View clock(boolean compact){
  var wrap=col();wrap.setGravity(CENTER);
  int current=page==Page.CLOCK?draft:style;
  var date=new TextClock(this);date.setFormat12Hour("M月d日　EEEE");date.setFormat24Hour("M月d日　EEEE");
  date.setGravity(CENTER);date.setTextColor(accent);date.setTextSize(14);
  if(!compact||designB()){
   date.setOnClickListener(v->launch(new Intent(Intent.ACTION_VIEW,Uri.parse("content://com.android.calendar/time/"+System.currentTimeMillis()))));
   if(!designB())wrap.addView(date,box(FULL,dp(28)));
  }
  var time=new ClockFace(this,current==2?"analog":current==1?"bold":"thin");time.setLetterSpacing(-.04f);
  boolean large=prefs.getBoolean("one.largeClock",true);
  int maxText=designB()&&large?(compact?68:124):compact?(large?54:42):large?108:84;
  time.setAutoSizeTextTypeUniformWithConfiguration(22,maxText,2,android.util.TypedValue.COMPLEX_UNIT_DIP);
  wrap.addView(time,box(FULL,dp(clockHeight(compact))));
  if(designB()){
   date.setTextColor(dim);wrap.addView(date,box(FULL,dp(24)));
  }else if(!compact){
   var meta=row();meta.setGravity(CENTER);
   boolean sky=prefs.getInt("sky",0)>0&&prefs.getBoolean("one.showWeather",true);
   if(sky){var w=tx("",13,dim);weather.bind(w);w.setSingleLine();meta.addView(w,box(FIT,dp(35)));}
   var next=sky?null:getSystemService(AlarmManager.class).getNextAlarmClock();
   if(next!=null){var alarm=tx("次のアラーム　"+android.text.format.DateFormat.getTimeFormat(this).format(new Date(next.getTriggerTime())),13,dim);
    click(alarm,"アラームを開く",0,8,()->openClock(false));meta.addView(alarm);}
   int level=getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
   if(level>=0&&level<=100){
    var battery=tx((next!=null||sky?"    ·    ":"電池　")+level+"%",13,dim);
    click(battery,"バッテリー "+level+"%",0,8,()->launch(new Intent(this,ClockWidget.Open.class).putExtra("target",R.id.clock_battery)));
    meta.addView(battery,box(FIT,dp(32)));
   }
   wrap.addView(meta);
  }
  click(wrap,"時計を開く。長押しで時計を編集",0,16,()->openClock(false));
  time.setOnLongClickListener(v->{modifyClock();return true;});
  wrap.setOnLongClickListener(v->{modifyClock();return true;});
  if(page==Page.CLOCK)for(int k=0;k<wrap.getChildCount();k++){var child=wrap.getChildAt(k);child.setClickable(false);child.setLongClickable(false);}
  return wrap;
 }

 void home(){
  boolean small=height<700||height<785&&quickNames;
  above=col();above.setGravity(BOTTOM);
  main.addView(above,flex(FULL,0,1));
  LinearLayout inputDeck=main;
  if(designB()){
   homeRegions();
   inputDeck=col();
   boolean translucent=backdrop.isShown()&&prefs.getBoolean("one.translucentAbc",false);
   inputDeck.setBackgroundColor(translucent?(paper&0x00ffffff)|0xc8000000:paper);
   main.addView(inputDeck,box(FULL,FIT));
   var divider=new View(this);
   divider.setBackgroundColor(stroke);
   inputDeck.addView(divider,box(FULL,1));
  }
  line=row();inset(line,8,0);
  inputDeck.addView(line,box(FULL,dp(designB()?58:56)));
  boolean create=editor==null;
  if(create){editor=new EditText(this);editor.setSingleLine();}
  editor.setTextColor(ink);editor.setTextSize(21);
  editor.setHintTextColor(dim);editor.setBackgroundColor(0);editor.setShowSoftInputOnFocus(device);
  editor.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
  if(create){editor.setText(query);editor.setSelection(query.length());}editor.setContentDescription("検索語を入力、貼り付け");
  if(create)editor.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int start,int count,int after){}
   public void afterTextChanged(Editable s){}
   public void onTextChanged(CharSequence s,int start,int before,int after){
    if(page!=Page.HOME||editor==null||editor.getText()!=s||editor.getParent()!=line)return;
    query=s.toString();selection=0;hits=List.of();chosenSearchId=failedSearchId=null;
    if(designB()&&!device&&s.length()==0){returnToPreview();return;}
    manual=true;trace("accepted");nextFrame(editor,"input-draw");lookup();
   }});
  editor.setOnEditorActionListener((v,i,e)->{if(!composing()&&(e==null||e.getAction()==0))enter();return true;});
  abc=keyboard();if(enteringHome)abc.setAlpha(.54f);inputDeck.addView(abc,box(FULL,FIT));abc.setVisibility(device||shell.getRootWindowInsets()!=null&&shell.getRootWindowInsets().isVisible(WindowInsets.Type.ime())?8:0);
  if(designB()&&homeQuick!=null&&homeQuick.getChildCount()==0)recommendations();
  if(query.isEmpty()&&!manual&&!device)idle(small);else{editing();showHits();}
  if(page==Page.HOME&&device&&(!returnToAbcPending||reopenImeOnResize)){
   editor.requestFocus();
   editor.post(()->{
    if(page==Page.HOME&&device&&(!returnToAbcPending||reopenImeOnResize))
     getWindow().getInsetsController().show(WindowInsets.Type.ime());
   });
  }
 }
 void homeRegions(){
  above.setGravity(TOP);above.setOnLongClickListener(v->{go(Page.EDIT);return true;});
  if(info==null&&height>=500){
   homeClockHeader(above,false);
   homeInfoLine(above,false);homePlayer(above);
  }
  resultsArea=col();resultsArea.setGravity(BOTTOM);
  resultsArea.setOnLongClickListener(v->{go(Page.EDIT);return true;});
  above.addView(resultsArea,flex(FULL,0,1));
  if(info==null&&height>=560&&prefs.getBoolean("one.homeExternalWidgets",false)){
   var projected=widgets.homeExternal(width);
   if(projected!=null){
    homeWidgets=homeScroll(Math.min(224,height/3));
    homeWidgets.setFocusable(false);
    homeWidgets.addView(projected);
    above.addView(homeWidgets,box(FULL,FIT));
   }
  }
  homeQuick=col();
  above.addView(homeQuick,box(FULL,FIT));
 }
 void homeClockHeader(LinearLayout host,boolean side){
  if(removed)return;
  gap(host,clockMoved?28:side?8:18);
  var clock=new ClockFace(this,style==2?"analog":style==1?"bold":"thin");
  boolean enlarged=prefs.getBoolean("one.largeClock",false);
  int max=side?48:58;
  if(enlarged)max+=12;
  clock.setGravity((side?START:CENTER_HORIZONTAL)|CENTER_VERTICAL);
  clock.setLetterSpacing(-.04f);
  tintWallpaperText(clock,ink);
  clock.setAutoSizeTextTypeUniformWithConfiguration(19,max,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  clock.setAccessibilityDelegate(new View.AccessibilityDelegate(){
   @Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo node){
    super.onInitializeAccessibilityNodeInfo(host,node);
    node.setContentDescription(clock.getText()+"、時計を開く。長押しで時計を編集");
   }
  });
  clock.setOnLongClickListener(v->{modifyClock();return true;});
  host.addView(clock,box(FULL,dp(max+16)));
  var date=new TextClock(this);
  date.setFormat12Hour("M月d日  EEEE");date.setFormat24Hour("M月d日  EEEE");
  date.setGravity((side?START:CENTER_HORIZONTAL)|CENTER_VERTICAL);date.setTextSize(13);
  tintWallpaperText(date,dim);
  date.setOnClickListener(v->launch(new Intent(Intent.ACTION_VIEW,
      Uri.withAppendedPath(android.provider.CalendarContract.CONTENT_URI,"time/"+System.currentTimeMillis()))));
  host.addView(date,box(FULL,dp(36)));
 }
 void tintWallpaperText(TextView view,int ordinary){
  if(!backdrop.isShown()||!backdrop.isPhotographic()){view.setTextColor(ordinary);return;}
  view.setTextColor(Color.WHITE);
  view.setShadowLayer(dp(2),0,dp(1),0xd9000000);
 }
 void homeInfoLine(LinearLayout host,boolean side){
  var meta=row();
  meta.setGravity((side?START:CENTER_HORIZONTAL)|CENTER_VERTICAL);
  homeEvent=tx("",13,dim);tintWallpaperText(homeEvent,dim);
  homeEvent.setSingleLine();homeEvent.setEllipsize(TextUtils.TruncateAt.END);inset(homeEvent,10,0);
  meta.addView(homeEvent,box(FIT,dp(40)));
  host.addView(meta,box(FULL,FIT));refreshHomeEvent();
 }
 void actions(LinearLayout bar){
  if(prefs.getBoolean(NoticeListener.ENABLED,true))tool(bar,"bell","通知一覧 "+count+"件",this::notice);
  tool(bar,"search","検索",()->{manual=true;editing();});
  tool(bar,"grid","アプリ一覧",()->go(Page.APPS));
 }
 void idle(boolean small){
  if(designB()){showIdleItems(true);preview();shownHomeNotices=notifications;return;}
  above.setGravity(TOP);above.setOnLongClickListener(v->{go(Page.EDIT);return true;});
  if(!wide()||designB()){
   var header=row();inset(header,12,0);
   var time=clock(small);
   if(removed)time.setVisibility(View.INVISIBLE);
   header.addView(time,flex(0,FULL,1));
   if(page==Page.CLOCK?moveDraft:clockMoved)gap(above,18);
   above.addView(header,box(FULL,dp(small?96:213)));
  }
  if(!wide()&&!small&&height>=730){
   var player=music.view();if(player!=null)above.addView(player,box(FULL,dp(50)));
  }
  spring(above);
  homeQuick=col();above.addView(homeQuick,box(FULL,FIT));
  if(!designB()){
   homeActions=row();homeActions.setGravity(CENTER);above.addView(homeActions,box(FULL,dp(48)));actions(homeActions);
  }
  gap(above,2);
  recommendations();
  preview();
  shownHomeNotices=notifications;
 }
 LinearLayout homeQuick,homeActions,infoNotices,resultsArea,homePlayer;
 void homePlayer(LinearLayout host){
  homePlayer=col();host.addView(homePlayer,box(FULL,FIT));refreshPlayer();
 }
 void refreshPlayer(){
  if(homePlayer==null)return;
  homePlayer.removeAllViews();
  var playing=music.view();if(playing!=null)homePlayer.addView(playing,box(FULL,dp(50)));
 }
 TextView homeEvent;
 Entry shownInfoAgenda;
 void refreshHomeEvent(){
  if(homeEvent==null)return;
  var event=prefs.getBoolean("one.bClockEvent",true)?agenda:null;
  boolean forecast=event==null&&prefs.getInt("sky",0)>0&&prefs.getBoolean("one.showWeather",true);
  homeEvent.setVisibility(event!=null||forecast?View.VISIBLE:View.GONE);
  if(forecast){
   homeEvent.setContentDescription(null);homeEvent.setBackground(null);weather.bind(homeEvent);return;
  }
  if(event==null)return;
  homeEvent.setCompoundDrawablesRelative(null,null,null,null);
  String summary="次の予定　"+event.title()+(event.detail().isBlank()?"":"　"+event.detail());
  homeEvent.setText(summary);
  click(homeEvent,summary,0,8,()->{
   if(agenda!=null&&agenda.id().equals(event.id()))open(event);
   else{say("予定が変わりました");refreshHomeEvent();}
  });
 }
 List<Entry> shownQuick=List.of();
 List<Item> shownHomeNotices=List.of(),shownInfoNotices=List.of();

 void recommendations(){
  int previous=quickScroll==null?0:quickScroll.getScrollY();
  quickScroll=null;homeQuick.removeAllViews();shownQuick=quick;
  boolean small=height<700||height<785&&quickNames;
  int space=designB()?inputWidth():width/(wide()?2:1);
  int targetCols=prefs.getInt("suggestionColumns",designB()?4:6);
  int cols=Math.max(2,Math.min(targetCols,(space-12)/50));
  int limit=Math.max(0,Math.min(quick.size(),prefs.getInt("suggestionCount",designB()?4:6)));
  if(limit>0&&(designB()||height>540)){
   var six=tiles(quick.subList(0,limit),cols,quickNames,false);inset(six,6,0);
   int maxHeight=designB()?height:Math.max(54,height-(small?539:678));
   var scroll=homeScroll(maxHeight);
   scroll.setFocusable(false);
   View.OnLongClickListener editHome=v->{go(Page.EDIT);return true;};
   six.setOnLongClickListener(editHome);scroll.setOnLongClickListener(editHome);
   homeQuick.setOnLongClickListener(editHome);
   quickScroll=scroll;scroll.addView(six);
   homeQuick.addView(scroll,box(FULL,FIT));
   if(previous!=0)scroll.post(()->scroll.scrollTo(0,previous));
  }
 }
 ScrollView homeScroll(int maxHeightDp){
  int maxHeight=dp(maxHeightDp);
  var scroll=new ScrollView(this){
   @Override protected void onMeasure(int widthSpec,int heightSpec){
    int parentLimit=MeasureSpec.getMode(heightSpec)==MeasureSpec.UNSPECIFIED?maxHeight:MeasureSpec.getSize(heightSpec);
    super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(Math.min(maxHeight,parentLimit),MeasureSpec.AT_MOST));
   }
  };
  scroll.setVerticalScrollBarEnabled(false);
  return scroll;
 }
 int inputWidth(){return splitHome()?width-paneGap()-infoWidth():width;}
 void showIdleItems(boolean visible){
  if(!designB())return;
  if(homeQuick!=null)homeQuick.setVisibility(visible?View.VISIBLE:View.GONE);
  if(homeWidgets!=null)homeWidgets.setVisibility(visible?View.VISIBLE:View.GONE);
 }
 void refreshHomeCards(){refreshHomeCards(false);}
 void refreshHomeCards(boolean removeOldBody){
  if(above==null || (page!=Page.HOME && !(page==Page.NOTICE&&base!=null&&removeOldBody)))return;
  if(pressPage==Page.HOME&&!removeOldBody){homeCardsPending=true;return;}
  if(designB()){refreshHomeEvent();}
  else if(info!=null&&!Objects.equals(shownInfoAgenda,agenda))fillInfo();
  else if(infoNotices!=null&&!shownInfoNotices.equals(notifications))fillInfoNotices();
  if(manual||device||!query.isEmpty()||homeQuick==null)return;
  boolean changed=!shownHomeNotices.equals(notifications);
  if(changed||!shownQuick.equals(quick))recommendations();
  if(changed){
   if(homeActions!=null){homeActions.removeAllViews();actions(homeActions);}
   line.removeAllViews();preview();
   shownHomeNotices=notifications;
  }
 }
 void returnToPreview(){
  if(page!=Page.HOME||device||line==null)return;
  homeSwipeEntry=-1;resetImeDismissal();revision++;busy=false;
  if(pending!=null)pending.cancel(true);
  manual=false;query="";hits=List.of();chosenSearchId=failedSearchId=null;
  line.removeAllViews();
  if(editor!=null){
   editor.clearFocus();
   if(editor.length()>0)editor.setText("");
  }
  showHits();
  idle(height<700||height<785&&quickNames);
  refreshHomeCards();
 }
 void editing(){
  showIdleItems(false);
  if(editor.getParent()==null){
   line.removeAllViews();tool(line,"back","検索を閉じる",()->{
    if(designB()&&!device){returnToPreview();return;}
    homeSwipeEntry=-1;resetImeDismissal();manual=false;query="";device=false;hits=List.of();
    chosenSearchId=failedSearchId=null;hide();render();
   });
   editor.setHint("検索");line.addView(editor,flex(0,FULL,1));tool(line,"close","検索語を消す",()->{
    if(designB()&&!device)returnToPreview();else editor.setText("");
   });
   if(designB())designHomeTools(line,true);
   else if(prefs.getBoolean("showWeb",true))line.addView(action("Web",this::webMenu));
   if(device)line.addView(action("ABC",this::returnToAbc));
   editor.requestFocus();
   if(!designB()){homeEvent=null;above.setOnLongClickListener(null);above.removeAllViews();}
  }
 }
 void lookup(){
  int id=++revision;String q=query;busy=!q.isBlank();
  if(pending!=null)pending.cancel(true);
  if(page==Page.HOME)showHits();
  if(q.isBlank()||!ready)return;
  String selectedId=chosenSearchId;
  pending=worker.submit(()->{
   try{var list=model.find(q);ui.post(()->{
    if(id!=revision||!q.equals(query)||isDestroyed()||!active)return;
    hits=list;busy=false;selection=selectedId==null&&!list.isEmpty()?0:-1;
    for(int k=0;k<list.size();k++)if(list.get(k).id().equals(selectedId)){selection=k;break;}
    if(selection>=0)chosenSearchId=list.get(selection).id();
    if(page==Page.HOME)showHits();
   });}catch(InterruptedException e){Thread.currentThread().interrupt();}
   catch(RuntimeException e){ui.post(()->{if(id==revision){busy=false;showHits();say("検索できませんでした");}});}
  });
 }
 String chosenSearchId,failedSearchId;
 void showHits(){
  var region=designB()?resultsArea:above;
  if(region==null||page!=Page.HOME)return;
  region.removeAllViews();region.setGravity(BOTTOM);inset(region,designB()?12:8,0);
  if(query.isBlank())return;
  if(!ready){region.addView(tx("検索中…",14,dim),box(FULL,dp(48)));return;}
  if(busy)return;
  String q=query;int serial=revision;
  var sc=new ScrollView(this);var rows=col();sc.addView(rows);
  if(hits.isEmpty()){
   var empty=tx("端末に一致する候補はありません",14,dim);tintWallpaperText(empty,dim);
   rows.addView(empty,box(FULL,dp(40)));
  }
  if(prefs.getBoolean("showWeb",true)&&hits.isEmpty()){
   var sites=col();
   var link=WebRequest.directLink(q);
   if(link!=null)sites.addView(action("リンクを開く",()->web(serial,link)));
   for(int id:Destinations.order(prefs)){
    var site=Destinations.all[id];
    var siteView=action(site.name()+"  「"+(q.length()>12?q.substring(0,12)+"…":q)+"」",()->web(serial,java.net.URI.create(site.link(q))));
    var webRow=row();var icon=appIcon(site.pkg());webRow.addView(icon,box(dp(32),dp(32)));
    siteView.setSingleLine();siteView.setEllipsize(TextUtils.TruncateAt.END);siteView.setGravity(START|CENTER_VERTICAL);webRow.addView(siteView,flex(0,FIT,1));
    click(webRow,site.name()+"で検索",0,12,()->siteView.performClick());sites.addView(webRow);
   }
   rows.addView(sites);
  }
  if(designB()&&selection<0&&chosenSearchId!=null&&!hits.isEmpty())
   rows.addView(tx("選択した候補がありません。開くアプリを選んでください",13,dim),box(FULL,dp(48)));
  if(failedSearchId!=null){
   var failed=hits.stream().filter(e->e.id().equals(failedSearchId)).findFirst().orElse(null);
   var state=row();state.addView(tx("起動できませんでした",13,danger),flex(0,FIT,1));
   if(failed!=null)state.addView(action("再試行",()->open(failed)));
   rows.addView(state,box(FULL,dp(50)));
  }
  View chosen=null;
  // The selected first result sits closest to the input band.
  for(int k=hits.size()-1;k>=0;k--){
   Entry id=hits.get(k);String name=id.title();var band=row();inset(band,designB()?6:10,0);
   if(designB()){
    var indicator=new View(this);
    indicator.setBackground(round(selection==k?accent:Color.TRANSPARENT,2));
    band.addView(indicator,box(dp(3),dp(32)));
   }
   band.addView(logo(id,34,badge(id)),box(dp(46),dp(40)));
   var label=strong(name,17,ink);inset(label,8,0);label.setMaxLines(2);label.setEllipsize(TextUtils.TruncateAt.END);
   band.addView(label,flex(0,FIT,1));
   if(selection==k){
    var hint=strong(designB()?"↵ 開く":"↵",designB()?13:19,accent);hint.setSingleLine();
    int hintWidth=designB()?Math.max(dp(52),(int)Math.ceil(hint.getPaint().measureText(hint.getText().toString()))+dp(6)):dp(32);
    band.addView(hint,box(hintWidth,FIT));chosen=band;
   }
   boolean current=selection==k;
   if(!current)tintWallpaperText(label,ink);
   click(band,name+" を開く",current?selected:0,12,()->{
    if(serial!=revision||busy||composing()||page!=Page.HOME)return;
    int index=hits.indexOf(id);if(index<0)return;
    selection=index;chosenSearchId=id.id();open(id);
   });
   if(current){band.setSelected(true);band.setStateDescription("選択中、決定キーで開く");}
   if(id.kind()==Kind.APP){
    if(designB())band.setOnLongClickListener(v->{
     if(serial==revision&&!busy&&!composing()&&page==Page.HOME&&hits.contains(id))more(id);
     return true;
    });
    else tool(band,"more",name+" の操作",()->more(id));
   }
   rows.addView(band,box(FULL,dp(60)));gap(rows,3);
  }
  region.addView(sc,box(FULL,FIT));View sel=chosen;
  sc.post(()->{
   if(sel!=null&&sel.isAttachedToWindow())
    sc.scrollTo(0,Math.max(0,sel.getBottom()-sc.getHeight()));
   else if(!designB())sc.scrollTo(0,rows.getHeight()-sc.getHeight());
  });
 }
 void webMenu(){
  if(query.isBlank()||busy||composing()){say("検索する文字を確定してください");return;}
  var sites=Destinations.order(prefs);int id=revision;String text=query;
  var names=new ArrayList<String>();for(int k:sites)names.add(Destinations.all[k].name());
  var link=WebRequest.directLink(text);if(link!=null)names.add("リンクを開く");
  choose("「"+text+"」を検索",names.toArray(new String[0]),-1,i->web(id,i==sites.size()?link:java.net.URI.create(Destinations.all[sites.get(i)].link(text))));
 }
 void web(int id,java.net.URI uri){
  if(id!=revision||query.isBlank()||busy||composing()||page!=Page.HOME||uri==null)return;
  if(WebBrowser.open(this,uri,prefs.getBoolean("customTabs",true),!light))webLaunched=true;
  else say("ブラウザーを開けませんでした");
 }
 void enter(){
  if(query.isBlank()||busy||composing()||page!=Page.HOME)return;
  if(selection>=0&&selection<hits.size()&&(chosenSearchId==null||hits.get(selection).id().equals(chosenSearchId)))open(hits.get(selection));
  else if(!designB()&&prefs.getBoolean("showWeb",true)&&!Destinations.order(prefs).isEmpty())
   web(revision,java.net.URI.create(Destinations.all[Destinations.order(prefs).get(0)].link(query)));
 }
 void open(Entry e){
  if(e.kind()==Kind.CALC){getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("計算結果",e.title()));return;}
  if(e.kind()==Kind.APP){
   if(!DeviceIndex.launchApp(this,e.icon())){
    if(designB()&&page==Page.HOME&&!query.isEmpty()){failedSearchId=e.id();showHits();}
    else{AppCatalog.invalidate();reload();say(e.title()+"を起動できませんでした。アプリ情報で状態を確認してください");}
    return;
   }
  }else if(!launch(e.action()))return;
  if(e.kind()==Kind.APP&&prefs.getBoolean("rememberLaunches",true)){

   String shortQuery=Habits.shortQuery(page==Page.APPS?"":query),where=scene;
   worker.execute(()->model.habits.record(e.id(),e.icon().getPackageName(),System.currentTimeMillis(),where,shortQuery));
  }
  homeLaunchComplete=designB();failedSearchId=null;
  trace("opened");if(this instanceof SearchShortcut)finish();
 }
 void more(Entry e){more(e,false);}
 void more(Entry e,boolean homeShortcut){
  var options=new ArrayList<>(List.of("開く","おすすめに固定","おすすめから除外","自動に戻す","別名を編集","アプリ情報"));
  if(homeShortcut)options.add("ホーム設定");
  dialog().setTitle(e.title()).setItems(options.toArray(String[]::new),(d,i)->{
   if(i==0)open(e);
   else if(i<=3){model.habits.rule(scene,e.id(),i%3);PaletteWidgets.refreshFavorites(this);reload();}
   else if(i==4){var alias=new EditText(this);alias.setText(prefs.getString("alias:"+e.id(),""));
    dialog().setTitle("検索用の別名").setView(alias).setPositiveButton("保存",(v,x)->{prefs.edit().putString("alias:"+e.id(),alias.getText().toString().trim()).apply();AppCatalog.invalidate();reload();}).setNegativeButton("取消",null).show();}
   else if(i==5)launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+e.icon().getPackageName())));
   else go(Page.SETTINGS);
  }).show();
 }

 void type(String t){
  if(page!=Page.HOME||device)return;
  if(fn){fn=false;render();perform(binding(t.toUpperCase(Locale.ROOT)));return;}
  manual=true;editing();
  String text=upper?t.toUpperCase(Locale.ROOT):t.toLowerCase(Locale.ROOT);
  var edit=KeyInput.change(editor.getText(),editor.getSelectionStart(),editor.getSelectionEnd(),text);
  if(edit!=null)editor.getText().replace(edit.start(),edit.end(),edit.text());
  if(upper&&text.codePoints().anyMatch(Character::isLetter)){
   upper=false;
   if(updateKeyCase!=null)updateKeyCase.run();
  }
 }
 Runnable updateKeyCase;
 void delete(){
  if(query.isEmpty()||editor==null)return;
  var edit=KeyInput.change(query,editor.getSelectionStart(),editor.getSelectionEnd(),"");
  if(edit!=null)editor.getText().delete(edit.start(),edit.end());
 }
 @Override public boolean onKeyDown(int key,KeyEvent event){
  if(page==Page.ABC_SIZE){
   if(key==KeyEvent.KEYCODE_DEL){typeInTrial("⌫");return true;}
   if(key==KeyEvent.KEYCODE_ENTER){typeInTrial("↵");return true;}
   int code=event.getUnicodeChar();
   if(code>=32&&Character.isValidCodePoint(code)&&!event.isCtrlPressed()){typeInTrial(new String(Character.toChars(code)));return true;}
  }
  if(page==Page.HOME&&!device){
   if(key==67){delete();return true;}if(key==66){enter();return true;}
   if((key==19||key==20)&&!hits.isEmpty()){selection=Math.min(hits.size()-1,Math.max(0,selection+(key==19?1:-1)));chosenSearchId=hits.get(selection).id();showHits();return true;}
   int u=event.getUnicodeChar();if(u>=32&&!event.isCtrlPressed()){type(new String(Character.toChars(u)));return true;}
  }return super.onKeyDown(key,event);
 }

 LinearLayout keyboard(){
  boolean trial=page==Page.ABC_SIZE;
  boolean showSymbols=trial?trialSymbols:symbols;
  boolean showFn=trial?trialFn:fn;
  var board=col();board.setBackgroundColor(designB()&&!trial?Color.TRANSPARENT:paper);keyboardInsets(board);
  var letters=new LinkedHashMap<TextView,String>();
  boolean showFnIcons=prefs.getBoolean("fnIcons",false);
  TextView[] shift=new TextView[1];
  Runnable updateCase=()->{
   boolean shiftOn=trial?trialUpper:upper;
   if(shift[0]!=null){
    shift[0].setSelected(shiftOn);
    shift[0].setTextColor(shiftOn?accent:ink);
    shift[0].setStateDescription(shiftOn?"大文字":"小文字");
   }
   if(!showFn&&!showSymbols)letters.forEach((view,key)->{
    String label=shiftOn?key:key.toLowerCase(Locale.ROOT);
    view.setText(label);view.setContentDescription(label);
   });
  };
  if(!trial)updateKeyCase=updateCase;
  String[][] rows={{"Q","W","E","R","T","Y","U","I","O","P"},{"A","S","D","F","G","H","J","K","L"},{"⇧","Z","X","C","V","B","N","M","⌫"},{"Fn","123","空白","あ","↵"}};
  if(showSymbols){for(int i=0;i<3;i++)for(int m=0;m<KeyInput.SYMBOLS[i].length();m++)rows[i][m+(i==2?1:0)]=KeyInput.SYMBOLS[i].substring(m,m+1);rows[3][1]="ABC";}
  int h=abcRowHeight(trial?trialSize:savedAbcSize());
  for(int n=0;n<4;n++){
   var strip=row();
   // Draw the separator within the touch row. Even a one-pixel gap used to eat taps.
   if(n!=3)strip.setBackground(new InsetDrawable(new ColorDrawable(stroke),0,dp(h),0,0));
   inset(strip,n==1?15:0,0);
   board.addView(strip,box(FULL,dp(h)+(n==3?0:1)));
   for(String key:rows[n]){
    boolean enter=key.equals("↵"),space=key.equals("空白");
    var k=strong(space?"━":key,(key.length()>1?15:20)/Math.max(1f,scale*.86f),enter?bg:n==3?accent:ink);
    k.setGravity(CENTER);k.setSingleLine();inset(k,0,0);
    if(key.equals("⇧"))shift[0]=k;
    if(key.equals("Fn")){
     k.setStateDescription(showFn?"オン":"オフ");
     if(showFn){k.setText("Fn ✓");k.setTextColor(ink);}
    }
    click(k,enter?"決定":key.equals("⌫")?"削除":key.equals("あ")?"端末キーボード":key.equals("⇧")?"シフト":key,enter?accent:0,15,()->{
     if(prefs.getBoolean("keyHaptics",true))k.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
     if(trial){typeInTrial(key);return;}
     switch(key){
      case "空白"->type(" ");case "↵"->enter();case "⌫"->delete();
      case "あ"->useDeviceIme();
      case "Fn"->{fn=!fn;symbols=upper=false;render();}
      case "123","ABC"->{symbols=!symbols;fn=upper=false;render();}
      case "⇧"->{if(!fn&&!symbols){upper=!upper;updateKeyCase.run();}}
      default->type(key);
     }
    });
    if(!prefs.getBoolean("keyGlow",true)&&!enter)k.setBackgroundColor(0);
    if(key.equals("Fn")&&showFn&&!prefs.getBoolean("keyGlow",true))k.setTextColor(accent);
    if(KeyInput.letter(key)){
     letters.put(k,key);
     if(showFn){
      String value=binding(key),assignment=fnName(value);
      k.setStateDescription(assignment);
      Drawable icon=showFnIcons?fnIcon(value):null;
      if(icon!=null){
       k.setTextSize(12);k.setCompoundDrawables(null,icon,null,null);
      }else if((!showFnIcons||!value.isEmpty())&&prefs.getBoolean("fnHints",true)){
       k.setSingleLine(false);k.setMaxLines(2);k.setTextSize(11);k.setText(key+"\n"+assignment);
      }else if(!value.isEmpty())k.setText(key+"·");
     }
     k.setOnLongClickListener(v->{
      if(trial)typeInTrial(KeyInput.digit(key).isEmpty()?key:KeyInput.digit(key));
      else if(fn)assign(key);
      else type(KeyInput.digit(key).isEmpty()?key:KeyInput.digit(key));return true;
     });
    }
    if(!trial&&key.equals("⌫")){
     Runnable repeat=new Runnable(){public void run(){if(k.isPressed()&&k.isAttachedToWindow()&&page==Page.HOME){delete();k.postDelayed(this,70);}}};
     k.setOnLongClickListener(v->{repeat.run();return true;});
    }
    var p=flex(0,FULL,space?3.7f:n==3?1.45f:key.equals("⇧")||key.equals("⌫")?1.45f:1);
    // Inset only the press feedback. The adjacent keys still share a touch boundary.
    k.setBackground(new InsetDrawable(k.getBackground(),dp(1),dp(3),dp(1),dp(3)));
    int iconInset=k.getCompoundDrawables()[1]==null?0:dp(Math.max(0,(h-35)/2));
    k.setPadding(0,iconInset,0,iconInset);strip.addView(k,p);
   }

  }
  updateCase.run();
  return board;
 }
 LinearLayout title(String label, Runnable back){
  var bar=row();tool(bar,"back","戻る",back);var h=strong(label,21,ink);h.setAccessibilityHeading(true);bar.addView(h,flex(0,FIT,1));return bar;
 }
 float sx,sy;
 boolean swiping,homeReturnSwipe,homeReturnEligible;
 int homeSwipeEntry=-1;
 Page pressPage;
 boolean homeRefreshPending,homeCardsPending,libraryRefreshPending,noticeRefreshPending;
 void refreshAfterPress(){
  if(pressPage!=null||!active)return;
  boolean notice=noticeRefreshPending,home=homeRefreshPending,cards=homeCardsPending,library=libraryRefreshPending;
  homeRefreshPending=homeCardsPending=libraryRefreshPending=noticeRefreshPending=false;
  if(notice)refreshNotices();
  if(home)refreshHome();else if(cards)refreshHomeCards();
  if(library&&page==Page.APPS)refreshLibrary();
 }
 @Override public boolean dispatchTouchEvent(MotionEvent e){
  int action=e.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN)
   pressPage=page==Page.HOME&&!manual&&!device||page==Page.APPS||page==Page.NOTICE?page:null;
  try{return dispatchLauncherTouch(e);}
  finally{
   if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
    pressPage=null;
    if(homeRefreshPending||homeCardsPending||libraryRefreshPending||noticeRefreshPending)ui.post(this::refreshAfterPress);
   }
  }
 }
 boolean dispatchLauncherTouch(MotionEvent e){
  if(widgets!=null&&widgets.routePickup(e))return true;
  // During a full-screen HOME task transition Android can still translate the
  // input window. Keep the key actually shown at DOWN, not its final slot.
  if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
   trace("received");
   if(page==Page.HOME && !device && abc!=null && shell.isLaidOut()
       && !shell.isInLayout() && (!abc.isLaidOut() || abc.isLayoutRequested())){
    // Resolve a pending resize before evaluating display-space key bounds.
    shell.measure(View.MeasureSpec.makeMeasureSpec(shell.getWidth(),View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(shell.getHeight(),View.MeasureSpec.EXACTLY));
    shell.layout(shell.getLeft(),shell.getTop(),shell.getRight(),shell.getBottom());
   }
   finishHint();
   keyOrigin=null;
   if(this instanceof HomeActivity && page==Page.HOME && abc!=null && abc.isShown() && !device
       && !isInMultiWindowMode() && shell.getWidth()>0
       && (e.getRawX()!=e.getX() || e.getRawY()!=e.getY())){
    Rect bounds=getWindowManager().getCurrentWindowMetrics().getBounds();
    int[] origin=new int[2];abc.getLocationInWindow(origin);
    if(bounds.left==0 && bounds.top==0 && bounds.width()==shell.getWidth() && bounds.height()==shell.getHeight()
        && KeyInput.inside(e.getX(),e.getY(),origin[0],origin[1],abc.getWidth(),abc.getHeight())){
     keyOrigin=KeyInput.TouchOrigin.at(e.getRawX(),e.getRawY(),e.getX(),e.getY());
     trace("translated");
    }
   }
   return route(e);
  }
  var origin=keyOrigin;
  if(e.getActionMasked()==MotionEvent.ACTION_UP || e.getActionMasked()==MotionEvent.ACTION_CANCEL)keyOrigin=null;
  if(origin==null)return route(e);
  float dx=origin.localX(e.getRawX())-e.getX(),dy=origin.localY(e.getRawY())-e.getY();
  if(dx==0 && dy==0)return route(e);
  MotionEvent copy=MotionEvent.obtain(e);
  copy.offsetLocation(dx,dy);
  try{return route(copy);}finally{copy.recycle();}
 }
 KeyInput.TouchOrigin keyOrigin;
 long lastTap;float tapX,tapY;
 boolean inside(View v){
  if(v==null||!v.isShown())return false;
  int[] xy=new int[2];v.getLocationInWindow(xy);
  return sx>=xy[0]&&sx<xy[0]+v.getWidth()&&sy>=xy[1]&&sy<xy[1]+v.getHeight();
 }
 boolean canSwipe(){return page==Page.HOME&&!manual&&!device&&query.isEmpty()&&inside(above);}
 final Map<View,Item> notificationCards=new LinkedHashMap<>();
 View swipeCard;
 Item swipeItem;
 boolean swipingCard;
 View noticeHeader,sheetHandle;
 boolean routeNotificationTouch(MotionEvent event,float dx,float dy){
  int action=event.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   swipeCard=null;swipeItem=null;swipingCard=false;
   if(page==Page.NOTICE&&inside(sheetScroll)){
    trace("notification-touch");
    for(var entry:notificationCards.entrySet()){
     if(inside(entry.getKey())){
      swipeCard=entry.getKey();swipeItem=entry.getValue();trace("notification-card");break;
     }
    }
   }
   return false;
  }
  if(action==MotionEvent.ACTION_POINTER_DOWN&&swipeCard!=null){
   swipeCard.setTranslationX(0);swipeCard.setAlpha(1);swipeCard=null;swipeItem=null;
  }
  if((action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP)&&swipeCard!=null&&!swipingCard){
   int slop=ViewConfiguration.get(this).getScaledTouchSlop();
   if(Math.abs(dy)>slop&&Math.abs(dy)>=Math.abs(dx)){
    swipeCard=null;swipeItem=null;
   }else if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.6f){
    swipingCard=true;trace(dx<0?"notification-left":"notification-right");
    var cancel=MotionEvent.obtain(event);
    cancel.setAction(MotionEvent.ACTION_CANCEL);
    super.dispatchTouchEvent(cancel);
    cancel.recycle();
   }
  }
  if(!swipingCard)return false;
  if(action==MotionEvent.ACTION_MOVE&&swipeCard!=null&&swipeItem.clearable()){
   swipeCard.setTranslationX(dx);
   swipeCard.setAlpha(Math.max(.3f,1f-Math.abs(dx)/Math.max(1,swipeCard.getWidth())));
  }
  if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
   View card=swipeCard;Item item=swipeItem;
   swipeCard=null;swipeItem=null;swipingCard=false;
   if(card!=null){
    card.setTranslationX(0);card.setAlpha(1);
    if(action==MotionEvent.ACTION_UP&&item.clearable()&&page==Page.NOTICE&&card.isAttachedToWindow()
        &&PreviewPolicy.swipe(dx,dy,card.getWidth())){trace("notification-dismiss");clear(List.of(item));}
    else trace("notification-restored");
   }
  }
  return true;
 }
 boolean canStartHomeReturn(){
  if(homeSwipeEntry<0)return false;
  if(page==Page.BOARD)
   return !widgets.editing&&(homeSwipeEntry>=2||!widgets.canScroll(homeSwipeEntry==0?-1:1));
  if(homeSwipeEntry<2)return false;
  return switch(page){
   case APPS->!inside(drawerSearch);
   // Keep horizontal swipes on notification cards for individual dismissal.
   case NOTICE->notificationCards.keySet().stream().noneMatch(this::inside);
   case EDIT->true;
   case SETTINGS->!inside(settingsSearch);
   case HOME->manual&&inside(above);
   default->false;
  };
 }
 boolean route(MotionEvent e){
  int a=e.getActionMasked();
  if(a==0){
   sx=e.getX();sy=e.getY();swiping=homeReturnSwipe=false;
   homeReturnEligible=canStartHomeReturn();
   if(page==Page.HOME&&inside(abc))trace("key-down");
   if(page==Page.APPS&&sx>shell.getWidth()-dp(48))swiping=false;
   if(page==Page.APPS&&sx<shell.getWidth()-dp(48)&&sy>dp(92))trace("item-down");
  }
  float dy=e.getY()-sy,dx=e.getX()-sx;
  if(routeNotificationTouch(e,dx,dy))return true;
  if(a==MotionEvent.ACTION_POINTER_DOWN)homeReturnEligible=false;
  if(homeReturnEligible&&homeSwipeEntry>=0||homeReturnSwipe){
   boolean vertical=homeSwipeEntry<2;
   float along=vertical?dy:dx,across=vertical?dx:dy;
   float towardHome=homeSwipeEntry%2==0?along:-along;
   if(a==MotionEvent.ACTION_MOVE&&!homeReturnSwipe&&towardHome>dp(48)
       &&towardHome>Math.abs(across)*1.5f){
    homeReturnSwipe=true;
    var cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
    super.dispatchTouchEvent(cancel);cancel.recycle();
   }
   if(homeReturnSwipe){
    if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
     homeReturnSwipe=false;
     if(a==MotionEvent.ACTION_UP&&towardHome>dp(72)&&homeReturnEligible&&homeSwipeEntry>=0){
      if(page==Page.HOME)begin(new Intent(Intent.ACTION_MAIN));
      else if(page==Page.SETTINGS)back();
      else go(Page.HOME);
     }
    }
    return true;
   }
  }
  if(a==2&&!swiping&&canSwipe()&&Math.abs(dx)>dp(64)&&Math.abs(dx)>Math.abs(dy)*1.5f){
   var cancel=MotionEvent.obtain(e);cancel.setAction(3);super.dispatchTouchEvent(cancel);cancel.recycle();
   gesture(dx<0?2:3);return true;
  }
  if(a==1&&!swiping&&canSwipe()&&Math.abs(dx)+Math.abs(dy)<dp(12)&&e.getEventTime()-e.getDownTime()<240&&!inside(quickScroll)&&!inside(homeWidgets)){
   if(e.getEventTime()-lastTap<270&&Math.abs(sx-tapX)+Math.abs(sy-tapY)<dp(22)&&gestureCode(4)!=8){
    lastTap=0;gesture(4);return true;
   }
   lastTap=e.getEventTime();tapX=sx;tapY=sy;
  }
  if(a==2&&!swiping&&Math.abs(dy)>dp(32)&&Math.abs(dy)>Math.abs(dx)*1.5f){
   boolean drawer=page==Page.APPS&&shelf!=null&&!shelf.canScrollVertically(-1)&&dy>0&&sx<shell.getWidth()-dp(48);
   boolean sheet=page==Page.NOTICE && (noticeDetail!=null
       ?dy>0&&inside(sheetHandle)
       :inside(noticeHeader)||dy>0&&(sheetScroll==null||!sheetScroll.canScrollVertically(-1)));
   int direction=dy>0?-1:1;
   boolean contentScroll=inside(quickScroll)&&quickScroll.canScrollVertically(direction)
       ||inside(homeWidgets)&&homeWidgets.canScrollVertically(direction);
   boolean up=canSwipe()&&!contentScroll;
   if(drawer||sheet||up){
    swiping=true;var cancel=MotionEvent.obtain(e);cancel.setAction(3);super.dispatchTouchEvent(cancel);cancel.recycle();
   }
  }
  if(swiping){
   if(mask!=null)mask.setTranslationY(page==Page.NOTICE?dy:Math.max(0,dy));
   if(a==1||a==3){
    swiping=false;
    if(a==1&&Math.abs(dy)>dp(90)){if(page==Page.HOME)gesture(dy<0?0:1);else go(Page.HOME);}
    else if(mask!=null)mask.setTranslationY(0);
   }
   return true;
  }
  return super.dispatchTouchEvent(e);
 }
 LinearLayout drawerBody;
 EditText drawerSearch;
 String drawerQuery="";
 int drawerOrientation;
 InputConnection drawerInput,restoredDrawerInput;
 record DrawerComposition(EditText editor,InputConnection previousInput,String text,
                          int start,int end,int selectionStart,int selectionEnd){}
 DrawerComposition drawerComposition;
 final Runnable expireDrawerComposition=()->drawerComposition=null;
 void rememberDrawerComposition(){
  if(drawerSearch==null||!drawerSearch.hasFocus())return;
  var text=drawerSearch.getText();
  int start=BaseInputConnection.getComposingSpanStart(text),end=BaseInputConnection.getComposingSpanEnd(text);
  if(start>=0&&end>start){
   drawerComposition=new DrawerComposition(drawerSearch,drawerInput,text.toString(),start,end,
      drawerSearch.getSelectionStart(),drawerSearch.getSelectionEnd());
   restoredDrawerInput=null;
   // IME reconnection can outlast the layout resize animation.
   ui.removeCallbacks(expireDrawerComposition);
   ui.postDelayed(expireDrawerComposition,1200);
  }
 }
 void restoreDrawerComposition(){
  var saved=drawerComposition;
  // Rotation can create more than one connection. Each new connection gets
  // at most one restore, so a later finish on that connection stays finished.
  if(saved==null||page!=Page.APPS||drawerSearch!=saved.editor()||drawerInput==null
     ||drawerInput==saved.previousInput()||drawerInput==restoredDrawerInput
     ||!drawerSearch.hasFocus()||!hasWindowFocus())return;
  var insets=shell.getRootWindowInsets();
  if(insets==null||!insets.isVisible(WindowInsets.Type.ime()))return;
  var text=drawerSearch.getText();
  if(BaseInputConnection.getComposingSpanStart(text)<0&&saved.text().contentEquals(text)
     &&saved.selectionStart()==drawerSearch.getSelectionStart()&&saved.selectionEnd()==drawerSearch.getSelectionEnd()){
   if(drawerInput.setComposingRegion(saved.start(),saved.end()))restoredDrawerInput=drawerInput;
  }
 }
 void library(){
  drawerOrientation=getResources().getConfiguration().orientation;
  trace("library-start");
  var top=title("アプリ一覧",this::back);
  tool(top,"more","表示方法",()->{librarySettings=true;go(Page.LIST);});
  main.setFocusableInTouchMode(true);main.requestFocus();
  main.addView(top,box(FULL,dp(60)));
  drawerBody=row();main.addView(drawerBody,flex(FULL,0,1));
  var search=row();search.setGravity(CENTER_VERTICAL);inset(search,16,4);
  search.setBackground(round(paper,22));
  var params=box(FULL,dp(56));params.setMargins(dp(12),dp(8),dp(12),dp(8));
  main.addView(search,params);
  tool(search,"search","一覧を検索",()->{
   drawerSearch.requestFocus();getWindow().getInsetsController().show(WindowInsets.Type.ime());
  });
  drawerSearch=new EditText(this){
   @Override public InputConnection onCreateInputConnection(EditorInfo out){
    var input=super.onCreateInputConnection(out);
    if(drawerSearch==this){
     drawerInput=input;
     if(drawerComposition!=null)ui.post(PaletteActivity.this::restoreDrawerComposition);
    }
    return input;
   }
  };
  drawerSearch.setOnFocusChangeListener((v,focused)->{
   if(drawerSearch==v&&!focused)drawerComposition=null;
  });
  drawerSearch.setSingleLine();
  drawerSearch.setHint("アプリを検索");
  drawerSearch.setContentDescription("アプリを検索");
  drawerSearch.setTextSize(16);drawerSearch.setTextColor(ink);drawerSearch.setHintTextColor(dim);
  drawerSearch.setBackgroundColor(0);
  drawerSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
  drawerSearch.setText(drawerQuery);drawerSearch.setSelection(drawerQuery.length());
  search.addView(drawerSearch,flex(0,FULL,1));
  var erase=icon("close","一覧の検索語を消す",()->drawerSearch.setText(""));
  erase.setVisibility(drawerQuery.isEmpty()?View.GONE:View.VISIBLE);
  search.addView(erase,box(dp(48),dp(48)));
  drawerSearch.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence q,int s,int c,int a){}
   public void onTextChanged(CharSequence q,int s,int b,int c){}
   public void afterTextChanged(Editable q){
    drawerComposition=null;
    drawerQuery=q.toString();
    erase.setVisibility(q.length()==0?View.GONE:View.VISIBLE);
    refreshLibrary();
   }
  });
  drawerSearch.setOnEditorActionListener((v,id,event)->{
   if(BaseInputConnection.getComposingSpanStart(drawerSearch.getText())>=0)return false;
   if(id!=EditorInfo.IME_ACTION_SEARCH&&(event==null||event.getKeyCode()!=KeyEvent.KEYCODE_ENTER))return false;
   drawerComposition=null;hide();drawerSearch.clearFocus();return true;
  });
  refreshLibrary();
 }
 void refreshLibrary(){
  if(page!=Page.APPS||drawerBody==null)return;
  if(pressPage==Page.APPS){libraryRefreshPending=true;return;}
  String q=Match.normalized(drawerQuery);
  var entries=q.isBlank()?all:all.stream().filter(e->Match.normalized(e.title()).contains(q)
      || Match.normalized(e.alias()).contains(q) || AppCatalog.key(e).contains(q)).toList();
  drawerBody.removeAllViews();
  shelf=new ScrollView(this);
  if(entries.isEmpty()){
   String message=ready?(q.isBlank()?"アプリがありません":"一致するアプリがありません"):"読み込み中";
   drawerBody.addView(tx(message,16,dim),box(FULL,dp(48)));
   return;
  }
  var grid=col();inset(grid,6,4);
  int cs=columns(wide(),width-(q.isBlank()?58:10));
  var index=new LinkedHashMap<String,Integer>();
  for(int i=0;i<entries.size();i++){
   Entry e=entries.get(i);String key=AppCatalog.key(e);
   String first=key.isBlank()?"#":key.substring(0,1).toUpperCase(Locale.ROOT);
   if(!first.matches("[A-Zぁ-ん]"))first="#";
   index.putIfAbsent(first,i/cs);
   if(cs==1){
    var item=row();item.addView(logo(e,36,badge(e)),box(dp(54),dp(42)));item.addView(tx(e.title(),16,ink),flex(0,FIT,1));
    click(item,e.title(),0,12,()->open(e));item.setOnLongClickListener(v->{more(e);return true;});grid.addView(item,box(FULL,dp(58)));
   }
  }
  if(cs!=1)grid=tiles(entries,cs,labels,true);
  shelf.addView(grid);drawerBody.addView(shelf,flex(0,FULL,1));
  if(q.isBlank()){
   var tools=col();var bands=grid;
   for(var pair:index.entrySet()){
    var letter=action(pair.getKey(),()->{shelf.scrollTo(0,bands.getChildAt(pair.getValue()).getTop());trace("index");});
    inset(letter,0,0);tools.addView(letter,box(dp(48),dp(48)));
   }
   var rail=new ScrollView(this);rail.addView(tools);drawerBody.addView(rail,box(dp(48),FULL));
  }
  nextFrame(shelf,"library-draw");
 }
 int modeFor(boolean inside){
  return prefs.getInt((inside?"inner":"outer")+"Library",prefs.getInt(inside?"wideAppLayout":"narrowAppLayout",prefs.getInt("appLayout",0)));
 }
 int columns(boolean inside,int usable){
  String target=inside?"inner":"outer";
  int mode=modeFor(inside);
  if(mode==AppLayout.LIST)return 1;
  int columns=prefs.getInt(target+"Columns",0);
  if(columns==0)columns=AppLayout.libraryColumns(mode,prefs.getInt(target+"Density",1),usable,scale);
  return Math.max(1,Math.min(columns,(int)(usable/Math.max(56,52*scale))));
 }
 int badge(Entry e){
  if(e.icon()==null||!prefs.getBoolean("suggestionBadges",true))return 0;
  int n=0;for(var m:notifications)if(m.pkg().equals(e.icon().getPackageName()))n++;return n;
 }
 boolean noticeUnlockPending;
 int unlockNoticeAttempts;
 final Runnable unlockNotices=this::refreshUnlockedNotices;
 void scheduleUnlockNotices(){
  if(!noticeUnlockPending||!active||!hasWindowFocus()||ui.hasCallbacks(unlockNotices))return;
  unlockNoticeAttempts=0;
  ui.postDelayed(unlockNotices,100);
 }
 void refreshUnlockedNotices(){
  if(!noticeUnlockPending||!active||!hasWindowFocus()||isDestroyed())return;
  if(!prefs.getBoolean(NoticeListener.ENABLED,true)||!NoticeListener.permitted(this)){
   noticeUnlockPending=false;return;
  }
  if(NoticeListener.ready(this)){
   noticeUnlockPending=false;refreshNotices();
  }else if(++unlockNoticeAttempts<6){
   // Window focus, keyguard and listener connection can settle in different orders.
   ui.postDelayed(unlockNotices,150L*unlockNoticeAttempts);
  }
 }
 void refreshNotices(){
  if(!active||isDestroyed())return;
  boolean secure=prefs.getBoolean(NoticeListener.ENABLED,true)&&NoticeListener.permitted(this);
  if(secure)getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  var fresh=secure?NoticeListener.snapshot(this):List.<Item>of();
  if(notifications.equals(fresh))return;
  boolean removeOldBody=notifications.stream().anyMatch(shown->!shown.text().isEmpty()
    && fresh.stream().noneMatch(current->shown.id().equals(current.id())&&shown.text().equals(current.text())));
  if(page==Page.NOTICE&&pressPage==Page.NOTICE&&secure&&!removeOldBody&&NoticeListener.ready(this)){
   noticeRefreshPending=true;
   return;
  }
  notifications=fresh;count=notifications.size();
  if(page==Page.NOTICE){
   if(removeOldBody)refreshHomeCards(true);
   int y=sheetScroll==null?0:sheetScroll.getScrollY();renderNoticeAt(y,false);
  }else refreshHomeCards(removeOldBody);
 }
 void notice(){
  refreshNotices();
  filter=reading="";noticeDetail=null;noticeAutoReveal=false;go(Page.NOTICE);
 }
 Item currentNotice(Item shown){
  var item=NoticeListener.current(this,shown);
  if(item==null){say("この通知は終了しました");refreshNotices();}
  return item;
 }
 void notice(Item shown,boolean group){
  refreshNotices();
  var item=notifications.stream().filter(current->shown.id().equals(current.id())
    && shown.pkg().equals(current.pkg())&&shown.time()==current.time()).findFirst().orElse(null);
  if(item==null){say("この通知は終了しました");return;}
  if(designB()&&!group){showNoticeDetail(item);return;}
  noticeDetail=null;
  filter=group?item.pkg():"";reading=group?"":item.id();noticeAppName=group?item.name():"";
  noticeAutoReveal=!group;go(Page.NOTICE);
 }
 List<Item> filtered(){
  var result=new ArrayList<Item>();for(var m:notifications)if(filter.isEmpty()||filter.equals(m.pkg()))result.add(m);return result;
 }
 View appIcon(String pkg){
  var v=new ImageView(this);try{v.setImageDrawable(getPackageManager().getApplicationIcon(pkg));}
  catch(Exception ignored){v.setImageResource(android.R.drawable.ic_dialog_info);}return v;
 }
 String body(Item m){return m.text().isBlank()?(m.reason().isBlank()?"本文は非表示":m.reason()):m.text();}
 void designHomeTools(LinearLayout target,boolean editing){
  if(!prefs.getBoolean("one.bTopActions",true))return;
  if(prefs.getBoolean("showWeb",true)&&prefs.getBoolean("one.bWebIcon",true))
   tool(target,"globe","Web検索",()->{
    if(query.isBlank()&&!device)useDeviceIme();
    else webMenu();
   });
  if(!editing&&prefs.getBoolean("one.bListIcon",true))
   tool(target,"grid","アプリ一覧",()->go(Page.APPS));
 }
 String previewNoticeKey;
 int previewNoticeIndex(){
  if(previewNoticeKey!=null){
   for(int i=0;i<notifications.size();i++)if(previewNoticeKey.equals(notifications.get(i).id()))return i;
   previewNoticeKey=null;
  }
  return 0;
 }
 void nextNoticePreview(Item shown){
  refreshNotices();
  if(page!=Page.HOME||manual||device||notifications.size()<2)return;
  int current=previewNoticeIndex();
  var visible=notifications.get(current);
  if(!shown.id().equals(visible.id())||shown.time()!=visible.time())return;
  int next=(current+1)%notifications.size();
  previewNoticeKey=next==0?null:notifications.get(next).id();
  line.removeAllViews();preview();shownHomeNotices=notifications;
 }
 void preview(){
  if(designB()){
   if(count>0){
    int position=previewNoticeIndex();
    var first=notifications.get(position);var group=row();
    var icon=appIcon(first.pkg());inset(icon,8,8);group.addView(icon,box(dp(44),dp(44)));
    var text=col();var title=strong(first.name(),12,accent);title.setSingleLine();
    title.setEllipsize(TextUtils.TruncateAt.END);title.setIncludeFontPadding(false);text.addView(title);
    var body=tx(body(first),14,ink);body.setSingleLine();body.setIncludeFontPadding(false);
    body.setEllipsize(TextUtils.TruncateAt.END);text.addView(body);
    group.addView(text,flex(0,FIT,1));
    click(group,first.name()+"の通知を読む　"+body(first),0,10,()->notice(first,false));
    line.addView(group,flex(0,dp(52),1));
    if(count>1){
     var next=action("次へ",()->nextNoticePreview(first));next.setContentDescription("次の通知");
     next.setStateDescription((position+1)+"件目、全"+count+"件");
     line.addView(next,box(dp(48),dp(48)));
    }
    var total=strong("全"+count+"件",12,accent);total.setGravity(CENTER);
    click(total,"すべての通知 "+count+"件",selected,8,this::notice);
    line.addView(total,box(dp(52),dp(48)));
    if(inputWidth()>=440)designHomeTools(line,false);
   }else{
    previewNoticeKey=null;
    if(prefs.getBoolean(NoticeListener.ENABLED,true)&&prefs.getBoolean("one.bTopActions",true))
     tool(line,"bell","通知一覧",this::notice);
    var hint=tx("そのまま入力して検索",14,dim);hint.setSingleLine(true);
    hint.setEllipsize(TextUtils.TruncateAt.END);
    click(hint,"そのまま入力して検索",0,12,()->{manual=true;editing();});
    inset(hint,8,0);line.addView(hint,flex(0,FULL,1));
    designHomeTools(line,false);
   }
   return;
  }
  if(count==0||wide())return;
  {
   Item first=notifications.get(0);View src=appIcon(first.pkg());inset(src,8,8);
   click(src,first.name()+"の通知グループ",0,12,()->notice(first,true));line.addView(src,box(dp(48),dp(48)));
   var text=col();text.addView(strong(first.name(),12,accent));gap(text,2);
   var b=tx(body(first),15,ink);b.setSingleLine();b.setEllipsize(TextUtils.TruncateAt.END);text.addView(b);
   click(text,first.name()+"　"+body(first),0,12,()->notice(first,false));line.addView(text,flex(0,dp(52),1));
  }
  line.addView(action(count+"件",this::notice),box(FIT,dp(48)));
 }
 LinearLayout message(Item m,boolean expanded,boolean inPanel){
  var card=row();var icon=appIcon(m.pkg());inset(icon,7,7);
  card.setGravity(CENTER_VERTICAL);
  card.addView(icon,box(dp(48),dp(48)));
  var text=col();
  text.addView(strong(m.name()+"　·　"+android.text.format.DateFormat.getTimeFormat(this).format(new Date(m.time())),13,accent));
  gap(text,4);
  var preview=tx(body(m),16,ink);
  if(!expanded){preview.setMaxLines(2);preview.setEllipsize(TextUtils.TruncateAt.END);}
  text.addView(preview);card.addView(text,flex(0,FIT,1));
  String label=m.name()+"　"+body(m);
  click(card,label,inPanel?(expanded?selected:keyFace):0,16,()->{
   if(inPanel){
    if(designB()){notice(m,false);return;}
    if(m.canOpen()){
     if(NoticeListener.open(this,m))go(Page.HOME);
     else {say("通知を開けませんでした");refreshNotices();}
    }else if(currentNotice(m)!=null&&launch(getPackageManager().getLaunchIntentForPackage(m.pkg())))go(Page.HOME);
   }else notice(m,false);
  });
  if(inPanel){
   tool(card,expanded?"collapse":"expand",expanded?"通知を折りたたむ":"通知を展開",()->{
    if(currentNotice(m)==null)return;
    int scroll=sheetScroll==null?0:sheetScroll.getScrollY();
    reading=expanded?"":m.id();
    renderNoticeAt(scroll,!expanded);
   });
   notificationCards.put(card,m);
   card.setOnLongClickListener(v->{
    if(currentNotice(m)==null)return true;
    dialog().setTitle(m.name()).setItems(new String[]{"アプリの通知設定"},(d,i)->
       launch(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE,m.pkg()))).setNegativeButton("閉じる",null).show();
    return true;
   });
  }
  card.setMinimumHeight(dp(68));
  inset(card,4,8);return card;
 }
 void renderNoticeAtAfterResize(int y){
  render();restoreNoticeScroll(y);
 }
 void restoreNoticeScroll(int y){
  var target=sheetScroll;
  if(target!=null)target.post(()->{if(sheetScroll==target)target.scrollTo(0,y);});
 }
 void renderNoticeAt(int y,boolean revealExpanded){
  noticeAutoReveal=revealExpanded;
  if(page==Page.NOTICE&&retained!=null&&base!=null){
   notificationCards.clear();shell.removeView(retained);
   overlay();retained=shell.getChildAt(shell.getChildCount()-1);
  }else render();
  if(!revealExpanded)restoreNoticeScroll(y);
 }
 String noticeAppName="";
 boolean noticeAutoReveal;
 boolean fromNotice;
 void notificationOptions(){
  fromNotice=true;
  go(Page.NOTIFICATIONS);
 }
 void showBody(Item item){
  if(page!=Page.NOTICE || !active || !NoticeListener.snapshot(this).contains(item)){
   say("通知が変わりました。もう一度確認してください");refreshNotices();return;
  }
  var hidden=new HashSet<>(prefs.getStringSet(NoticeListener.HIDDEN_BODY,Set.of()));
  hidden.remove(item.pkg());
  prefs.edit().putStringSet(NoticeListener.HIDDEN_BODY,hidden).apply();
  refreshNotices();
 }
 void noticeRows(LinearLayout panel){
  var items=filtered();
  boolean revealExpanded=noticeAutoReveal;noticeAutoReveal=false;
  if(!filter.isEmpty())panel.addView(action("すべての通知",this::notice));
  if(items.isEmpty()){panel.addView(tx(count==0?NoticeListener.status(this):"この通知は終了しました",16,dim),box(FULL,dp(86)));
   if(count==0)panel.addView(action("通知の設定",this::notificationOptions));
   return;}
  for(var m:items){
   boolean open=reading.equals(m.id());
   var row=message(m,open,true);panel.addView(row);
   if(open&&revealExpanded)row.post(()->{
    if(row.isShown())row.requestRectangleOnScreen(new Rect(0,0,row.getWidth(),Math.min(row.getHeight(),dp(80))),true);
   });
   gap(panel,4);
   if(open){
    if(PreviewPolicy.APP_HIDDEN.equals(m.reason()))
     panel.addView(action("このアプリの本文を表示",()->showBody(m)));
    else if(PreviewPolicy.configurable(m.reason()))
     panel.addView(action("通知本文の設定",this::notificationOptions));
    var actions=row();
    if(m.clearable())actions.addView(action("消去",()->clear(List.of(m))));
    panel.addView(actions);
   }
  }
  if(items.stream().anyMatch(Item::clearable))
   panel.addView(action(filter.isEmpty()?"すべて消去":"このアプリの通知を消去",()->clear(items)));
 }
 void clear(List<Item> items){
  if(NoticeListener.dismiss(this,items)==0){
   trace("notification-unavailable");
   refreshNotices();
   return;
  }
  // The listener updates the panel after Android confirms the removal.
  ui.removeCallbacks(noticesChanged);
  ui.postDelayed(noticesChanged,350);
 }
 void fillInfo(){
  shownInfoAgenda=agenda;
  info.removeAllViews();var scroll=new ScrollView(this);var content=col();scroll.addView(content);info.addView(scroll,flex(FULL,0,1));
  if(designB()){
   homeClockHeader(content,true);homeInfoLine(content,true);homePlayer(content);
  }else{
   if(!removed)content.addView(clock(height<600),box(FULL,dp(height<600?84:190)));
   var playing=music.view();if(playing!=null)content.addView(playing);
  }
  if(agenda!=null&&!designB()){content.addView(strong("次の予定",14,accent));option(content,agenda.title(),agenda.detail(),()->open(agenda));}
  if(!designB()){infoNotices=col();content.addView(infoNotices);fillInfoNotices();}
  gap(content,18);
  content.setOnLongClickListener(v->{go(Page.EDIT);return true;});
  if(!designB()||infoWidth()>=260)widgets.inline(content,designB()?infoWidth()-20:width/2-36);
 }
 void fillInfoNotices(){
  infoNotices.removeAllViews();shownInfoNotices=notifications;
  if(!prefs.getBoolean(NoticeListener.ENABLED,true))return;
  if(designB()){
   if(count>0){
    var sources=new LinkedHashSet<String>();
    for(var item:notifications){sources.add(item.name());if(sources.size()==3)break;}
    option(infoNotices,"通知　"+count+"件",String.join("・",sources),this::notice);
   }
   return;
  }
  var header=row();header.addView(strong("通知　"+count,16,accent),flex(0,FIT,1));header.addView(action("一覧",this::notice));
  infoNotices.addView(header);
  for(int i=0;i<Math.min(count,4);i++)infoNotices.addView(message(notifications.get(i),false,false));
 }

 record NoticeKey(String id,String pkg,long posted){
  boolean matches(Item item){return id.equals(item.id())&&pkg.equals(item.pkg())&&posted==item.time();}
 }
 NoticeKey noticeDetail;
 void showNoticeDetail(Item item){
  noticeDetail=new NoticeKey(item.id(),item.pkg(),item.time());
  reading="";noticeAutoReveal=false;go(Page.NOTICE);
 }
 void renderNoticeDetail(FrameLayout shade){
  var panel=col();mask=panel;panel.setBackground(round(paper,22));inset(panel,14,8);
  panel.setClickable(true);notificationCards.clear();
  boolean side=splitHome()&&infoWidth()>=270;
  int pane=side?infoWidth():width;
  int place=side?(prefs.getBoolean("boardLeft",true)?LEFT:RIGHT):CENTER_HORIZONTAL;
  var params=new FrameLayout.LayoutParams(dp(Math.min(pane-16,480)),dp(Math.max(224,Math.min(height-42,side?580:510))),BOTTOM|place);
  params.setMargins(dp(8),0,dp(8),dp(8));shade.addView(panel,params);
  var handle=new FrameLayout(this);sheetHandle=handle;
  var grip=new View(this);grip.setBackground(round(dim,2));
  handle.addView(grip,new FrameLayout.LayoutParams(dp(36),dp(4),CENTER));
  panel.addView(handle,box(FULL,dp(26)));
  var header=row();noticeHeader=header;
  header.addView(strong("通知",16,ink),flex(0,FIT,1));tool(header,"close","通知を閉じる",this::back);
  panel.addView(header,box(FULL,dp(48)));
  var scroll=new ScrollView(this);sheetScroll=scroll;var content=col();scroll.addView(content);
  panel.addView(scroll,flex(FULL,0,1));
  var item=notifications.stream().filter(noticeDetail::matches).findFirst().orElse(null);
  if(item==null){
   String state=!NoticeListener.permitted(this)?"通知アクセスがありません":
       !active||!NoticeListener.ready(this)?"通知を確認中":"この通知は終了しました";
   content.addView(tx(state,15,dim),box(FULL,dp(58)));return;
  }
  var sender=row();var avatar=appIcon(item.pkg());inset(avatar,6,6);
  sender.addView(avatar,box(dp(44),dp(44)));
  var source=col();inset(source,8,0);source.addView(strong(item.name(),15,ink));
  source.addView(tx(android.text.format.DateFormat.getTimeFormat(this).format(new Date(item.time())),12,dim));
  sender.addView(source,flex(0,FIT,1));
  content.addView(sender,box(FULL,dp(58)));
  var text=tx(body(item),17,ink);text.setLineSpacing(dp(5),1);inset(text,4,10);
  content.addView(text,box(FULL,FIT));
  if(PreviewPolicy.APP_HIDDEN.equals(item.reason()))
   content.addView(action("このアプリの本文を表示",()->showBody(item)));
  else if(PreviewPolicy.configurable(item.reason()))
   content.addView(action("通知本文の設定",this::notificationOptions));
  if(notifications.stream().filter(n->n.pkg().equals(item.pkg())).count()>1)
   content.addView(action("このアプリの通知",()->notice(item,true)));
  if(item.canOpen()||getPackageManager().getLaunchIntentForPackage(item.pkg())!=null){
   var open=action("元アプリで開く",()->{
    var current=currentNotice(item);if(current==null)return;
    boolean opened=current.canOpen()?NoticeListener.open(this,current):
        launch(getPackageManager().getLaunchIntentForPackage(current.pkg()));
    if(opened){homeLaunchComplete=true;go(Page.HOME);}else say("通知を開けませんでした");
   });
   open.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(stroke),round(accent,12),null));
   open.setTextColor(bg);panel.addView(open,box(FULL,dp(48)));
  }
  if(item.clearable()){
   var remove=action("この通知を消す",()->{
    if(currentNotice(item)!=null)clear(List.of(item));
   });
   var border=round(paper,12);border.setStroke(dp(1),danger);
   remove.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(stroke),border,null));
   remove.setTextColor(danger);if(panel.getChildAt(panel.getChildCount()-1)!=scroll)gap(panel,6);
   panel.addView(remove,box(FULL,dp(48)));
  }
 }
 void overlay(){
  var shade=new FrameLayout(this);shade.setBackgroundColor(0x6a040711);
  shade.setOnClickListener(v->{if(noticeDetail==null||page!=Page.NOTICE)back();});
  shell.addView(shade,new FrameLayout.LayoutParams(FULL,FULL));
  if(page==Page.NOTICE&&noticeDetail!=null){renderNoticeDetail(shade);return;}
  var sheet=col();mask=sheet;inset(sheet,16,12);sheet.setBackground(round(paper,26));sheet.setClickable(true);
  var lp=new FrameLayout.LayoutParams(dp(Math.min(480,wide()?width/2-20:width-16)),FIT,BOTTOM|(wide()?(prefs.getBoolean("boardLeft",true)?LEFT:RIGHT):CENTER_HORIZONTAL));lp.setMargins(dp(8),0,dp(8),dp(8));
  var scroll=new ScrollView(this);sheetScroll=scroll;scroll.addView(sheet);shade.addView(scroll,lp);
  var handle=new View(this);handle.setBackground(round(dim,3));var hp=box(dp(38),dp(4));hp.gravity=CENTER_HORIZONTAL;sheet.addView(handle,hp);
  if(page==Page.CLOCK){
   var selectedTime=clock(height<700);var border=round(paper,20);border.setStroke(dp(2),accent);selectedTime.setBackground(border);
   inset(selectedTime,14,0);selectedTime.setOnLongClickListener(null);
   selectedTime.setOnClickListener(v->{draft=(draft+1)%3;render();});
   selectedTime.setContentDescription("時計のプレビュー、タップして太さを変更");
   var tpos=new FrameLayout.LayoutParams(dp(Math.min(410,width-40)),dp(height<700?96:208),TOP|CENTER_HORIZONTAL);
   tpos.topMargin=dp(moveDraft?38:14);shade.addView(selectedTime,tpos);
   selectedTime.setOnTouchListener((v,e)->{
    if(e.getActionMasked()==2)v.setTranslationY(Math.min(dp(24),Math.max(-dp(24),e.getRawY()-sy)));
    if(e.getActionMasked()==1&&Math.abs(e.getRawY()-sy)>dp(12)){moveDraft=e.getRawY()>sy;render();return true;}
    if(e.getActionMasked()==1||e.getActionMasked()==3)v.setTranslationY(0);return false;
   });
  }
  var head=row();head.addView(strong(switch(page){case EDIT->"ホームを編集";case CLOCK->"時計を編集";default->(designB()&&!filter.isEmpty()?noticeAppName+"の通知":"通知")+"　"+filtered().size()+"件";},20,ink),flex(0,FIT,1));
  tool(head,"close","閉じる",this::back);sheet.addView(head,box(FULL,dp(56)));
  if(page==Page.NOTICE){
   noticeHeader=head;
   noticeRows(sheet);
  }else if(page==Page.EDIT){
   option(sheet,"ウィジェットを追加","時計・予定・他社製",()->{widgets.begin(true);});
   option(sheet,"配置を編集","移動・サイズを変更",()->{widgets.begin(false);});
   option(sheet,"時計を編集","位置と書体",this::modifyClock);
   option(sheet,"ホーム設定","検索・通知・ジェスチャー",()->go(Page.SETTINGS));
   if(designB())option(sheet,"アプリ一覧","インストール済みのアプリ",()->go(Page.APPS));
   sheet.addView(action("取消",this::back));
  }else{
   var styles=row();String[] choices={"細字","太字","アナログ"};
   for(int i=0;i<3;i++){int val=i;styles.addView(action(choices[i]+(draft==i?" ✓":""),()->{draft=val;render();}),flex(0,FIT,1));}sheet.addView(styles);
   option(sheet,"時計の位置",moveDraft?"少し下":"上",()->{moveDraft=!moveDraft;render();});
   var bar=row();bar.addView(action("取消",this::back));spring(bar);bar.addView(action("取り外す",()->new AlertDialog.Builder(this).setTitle("時計をホームから外す？").setPositiveButton("取り外す",(d,i)->{prefs.edit().putInt("face",3).apply();back();}).setNegativeButton("取消",null).show()));bar.addView(action("完了",()->{prefs.edit().putInt("face",draft==3?0:draft).putBoolean("one.clockLow",moveDraft).apply();back();}));sheet.addView(bar);
  }
 }
 void option(LinearLayout p,String label,String detail,Runnable run){
  var b=row();var t=col();t.addView(strong(label,16,ink));gap(t,3);t.addView(tx(detail,13,dim));b.addView(t,flex(0,FIT,1));b.addView(new Mark("arrow"),box(dp(30),dp(36)));
  click(b,label+"、"+detail,0,12,run);b.setMinimumHeight(dp(64));inset(b,6,8);p.addView(b,box(FULL,FIT));
 }
 boolean librarySettings;
 static final String[] appearance={"システムに合わせる","ライト","ダーク"};
 static final String[] faces={"細字","太字","アナログ","非表示"};
 static final String[] actions={"Rinmado の通知","アプリ一覧","ウィジェット","検索","端末IME","専用ABC","場面を変更","ホーム設定","何もしない","指定アプリ","音量","ホーム編集","Android の通知パネル"};
 static final String[] directions={"上スワイプ","下スワイプ","左スワイプ","右スワイプ","ダブルタップ"};
 static final int[] defaults={1,12,2,3,8};
 static final String[] fns={"camera","light","sound","volume","notices","settings",""};
 static final String[] fnLabels={"カメラ","ライト","着信音","音量","通知","設定","未設定","アプリを選ぶ"};
 String binding(String k){return prefs.getString("fn."+k,KeyInput.defaultFn(k));}
 String fnName(String value){
  for(int i=0;i<fns.length;i++)if(fns[i].equals(value))return fnLabels[i];
  for(var app:all)if(app.id().equals(value))return app.title();
  return "再設定";
 }
 void assign(String key){
  choose("Fn + "+key,fnLabels,-1,i->{
   if(i==7)appsPicker("fn."+key);else save("fn."+key,fns[i]);
  });
 }
 void appsPicker(String key){
  choose("アプリを選ぶ",all.stream().map(Entry::title).toArray(String[]::new),-1,i->save(key,all.get(i).id()));
 }
 void perform(String value){
  switch(value){
   case "camera"->launch(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
   case "light"->controls.light();case "sound"->controls.sound();case "volume"->controls.volume();
   case "notices"->notice();case "settings"->go(Page.SETTINGS);
   default->{for(var entry:all)if(entry.id().equals(value)){open(entry);return;}say("Fn と文字の長押しで登録できます");}
  }
 }
 int gestureCode(int i){
  String key="gesture."+i;int code=prefs.getInt(key,defaults[i]);
  if(code==0&&prefs.getBoolean(key+".system",false))return 12;
  return code>=0&&code<actions.length?code:defaults[i];
 }
 void gesture(int i){
  int choice=gestureCode(i);
  switch(choice){
   case 0->notice();case 1->go(Page.APPS);case 2->go(Page.BOARD);case 3->{manual=true;render();}
   case 4->useDeviceIme();case 5->returnToAbc();
   case 6->scenes();case 7->go(Page.SETTINGS);case 9->perform(prefs.getString("gesture."+i+".app",""));
   case 10->controls.volume();case 11->go(Page.EDIT);
   case 12->{if(!SystemShade.open(this))say("通知パネルは画面の左上端から下にスワイプして開けます");}
  }
  homeSwipeEntry=i<4&&(page==Page.BOARD||i>=2&&(page==Page.APPS||page==Page.NOTICE||page==Page.SETTINGS
      ||page==Page.EDIT||page==Page.HOME&&manual))?i:-1;
 }
 void scenes(){new SceneEditor(this).select();}
 void changed(){
  if(active){refreshNotices();reload();}render();
 }
 void save(String key,String v){prefs.edit().putString(key,v).apply();changed();}
 void choose(String title,String[] entries,int current,java.util.function.IntConsumer apply){
  var b=dialog().setTitle(title).setNegativeButton("取消",null);
  if(current<0)b.setItems(entries,(d,i)->apply.accept(i));
  else{int[] draft={current};b.setSingleChoiceItems(entries,current,(d,i)->draft[0]=i).setPositiveButton("適用",(d,i)->apply.accept(draft[0]));}
  b.show();
 }
 void toggle(LinearLayout p,String key,String name,boolean fallback){
  boolean now=prefs.getBoolean(key,fallback);
  var row=row();row.addView(tx(name,16,ink),flex(0,FIT,1));
  var t=new Switch(this);t.setChecked(now);t.setClickable(false);t.setFocusable(false);t.setImportantForAccessibility(2);row.addView(t);
  click(row,name,0,10,()->setFlag(key,!now));
  row.setStateDescription(now?"オン":"オフ");inset(row,8,12);row.setMinimumHeight(dp(58));p.addView(row);
 }
 void setFlag(String key,boolean enabled){
  if(enabled&&(key.equals("events")||key.equals("contacts"))){
   String permission=key.equals("events")?android.Manifest.permission.READ_CALENDAR:android.Manifest.permission.READ_CONTACTS;
   if(!DeviceIndex.granted(this,permission)){requestPermissions(new String[]{permission},key.equals("events")?611:612);return;}
  }
  var flags=prefs.edit().putBoolean(key,enabled);
  if(key.equals(NoticeListener.ENABLED))flags.putInt(NoticeListener.MODE,NoticeListener.mode(prefs));
  flags.apply();
  if(key.equals(NoticeListener.ENABLED)){if(enabled)NoticeListener.reconnect(this);else NoticeListener.disconnect();}
  if(key.startsWith("recommendedWidget"))RecommendedWidget.refresh(this);
  if(key.equals("player")){if(enabled)music.start();else music.stop();}
  if(key.equals("startABC")&&enabled)prefs.edit().putBoolean("openKeyboard",true).apply();
  changed();
 }
 @Override public void onRequestPermissionsResult(int id,String[] names,int[] results){
  super.onRequestPermissionsResult(id,names,results);
  if(id==611||id==612){if(results.length>0&&results[0]==0)setFlag(id==611?"events":"contacts",true);else say("権限がないため検索対象に追加しませんでした");}
 }
 void pick(LinearLayout p,String key,String title,String[] values,int fallback){
  int current=Math.min(values.length-1,Math.max(0,prefs.getInt(key,fallback)));
  option(p,title,values[current],()->choose(title,values,current,i->{prefs.edit().putInt(key,i).apply();changed();}));
 }
 void header(LinearLayout p,String title){
  var h=strong(title,14,accent);h.setAccessibilityHeading(true);inset(h,6,12);p.addView(h);
 }
 static final String ABC_SIZE_PREF="home.abcSize.v2";
 int trialSize=-2;
 String trialText="";
 boolean trialUpper,trialSymbols,trialFn;
 TextView trialField;
 int savedAbcSize(){
  int size=prefs.getInt(ABC_SIZE_PREF,0);
  return size==48||size==56?size:prefs.contains("keyHeight")?-1:48;
 }
 int abcRowHeight(int size){
  if(height<480)return Math.max(26,Math.min(size>0?size:48,(height-228)/4));
  return size>0?size:AppLayout.keyHeight(height,prefs.getInt("keyHeight",0));
 }
 String abcSizeLabel(int size){
  if(size==56)return "ゆったり";
  if(size==48)return "標準";
  int legacy=Math.max(0,Math.min(3,prefs.getInt("keyHeight",0)));
  return "従来の"+new String[]{"自動","低め","標準","高め"}[legacy];
 }
 void startAbcTrial(){
  abandonAbcTrial();trialSize=savedAbcSize();go(Page.ABC_SIZE);
 }
 void abandonAbcTrial(){
  trialSize=-2;trialText="";trialUpper=trialFn=trialSymbols=false;trialField=null;
 }
 void typeInTrial(String code){
  switch(code){
   case "↵"->{say("試し打ち  "+trialText);return;}
   case "あ"->{say("この画面では専用ABCを試せます");return;}
   case "Fn"->{trialFn=!trialFn;trialUpper=trialSymbols=false;render();return;}
   case "⇧"->{if(!trialFn&&!trialSymbols){trialUpper=!trialUpper;render();}return;}
   case "123","ABC"->{trialSymbols=!trialSymbols;trialUpper=trialFn=false;render();return;}
   case "⌫"->{if(!trialText.isEmpty())trialText=trialText.substring(0,trialText.offsetByCodePoints(trialText.length(),-1));}
   default->{
    if(trialFn){say(fnName(binding(code)));trialFn=false;render();return;}
    if(trialText.length()<120)trialText+=code.equals("空白")?" ":trialUpper?code.toUpperCase(Locale.ROOT):code.toLowerCase(Locale.ROOT);
    if(trialUpper&&code.codePoints().anyMatch(Character::isLetter)){trialUpper=false;render();return;}
   }
  }
  if(trialField!=null)trialField.setText(trialText.isEmpty()?"試し打ち":trialText);
 }
 void applyAbcTrial(){
  if(trialSize<0||trialSize==savedAbcSize())return;
  int previous=prefs.getInt(ABC_SIZE_PREF,0);
  if(!prefs.edit().putInt(ABC_SIZE_PREF,trialSize).commit()){
   var undo=prefs.edit();
   if(previous==0)undo.remove(ABC_SIZE_PREF);else undo.putInt(ABC_SIZE_PREF,previous);
   undo.apply();say("ABCサイズを保存できませんでした");return;
  }
  back();
 }
 void abcSizeScreen(){
  if(trialSize==-2)trialSize=savedAbcSize();
  main.addView(title("ABCサイズ",this::back),box(FULL,dp(58)));
  var preview=main;var controls=col();
  if(splitHome()){
   preview=col();
   boolean left=prefs.getBoolean("boardLeft",true);
   splitPanes(main,left?controls:preview,left?preview:controls,left?infoWidth():width-paneGap()-infoWidth());
  }
  var sc=new ScrollView(this);inset(controls,14,0);
  if(preview==main)main.addView(sc,flex(FULL,0,1));
  else{var parent=(LinearLayout)controls.getParent();var lp=controls.getLayoutParams();int at=parent.indexOfChild(controls);
   parent.removeView(controls);parent.addView(sc,at,lp);}
  sc.addView(controls);
  for(int size:new int[]{48,56}){
   var row=row();boolean checked=trialSize==size;
   row.addView(strong(abcSizeLabel(size),16,ink),flex(0,FIT,1));
   row.addView(tx(size+" dp",13,accent));
   var check=new RadioButton(this);check.setChecked(checked);check.setClickable(false);
   check.setFocusable(false);check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(check);
   click(row,abcSizeLabel(size),checked?selected:paper,12,()->{trialSize=size;render();});row.setSelected(checked);
   row.setStateDescription(checked?"選択中":"未選択");inset(row,10,0);controls.addView(row,box(FULL,dp(52)));
  }
  option(controls,"保存済みのサイズ",abcSizeLabel(savedAbcSize()),()->{trialSize=savedAbcSize();render();});
  if(preview!=main)spring(preview);
  var bar=row();inset(bar,12,0);
  bar.addView(action("取消",this::back),flex(0,dp(48),1));
  var apply=action("適用",this::applyAbcTrial);
  apply.setEnabled(trialSize>=0&&trialSize!=savedAbcSize());
  apply.setAlpha(apply.isEnabled()?1:.55f);
  bar.addView(apply,flex(0,dp(48),1));preview.addView(bar,box(FULL,dp(51)));
  trialField=tx(trialText.isEmpty()?"試し打ち":trialText,19,ink);trialField.setSingleLine();
  trialField.setContentDescription(null);inset(trialField,14,0);
  var edge=round(paper,14);edge.setStroke(dp(1),accent);trialField.setBackground(edge);
  var field=box(FULL,dp(58));field.leftMargin=field.rightMargin=dp(12);field.bottomMargin=dp(5);
  preview.addView(trialField,field);
  abc=keyboard();preview.addView(abc,box(FULL,FIT));
 }
 int displayScrollOnReturn;
 String settingTitle(Page p){
  return switch(p){case SETTINGS->"Rinmado設定";case INPUT->"入力と検索";case LIST->"一覧の表示";
   case DISPLAY->"ホームと一覧";case NOTIFICATIONS->"通知";case SOURCES->"権限とデータ";
   case SITES->"Web検索先";case HELP->"バックアップとヘルプ";default->"見た目";};
 }
 void settings(){
  boolean split=splitHome();
  var header=title(settingTitle(split?Page.SETTINGS:page),this::back);
  main.addView(header,box(FULL,dp(58)));
  var sc=new ScrollView(this);var p=col();inset(p,16,8);sc.addView(p);
  Page detail=split&&page==Page.SETTINGS?Page.INPUT:page;
  if(split){
   var categories=new ScrollView(this);var list=col();inset(list,8,8);categories.addView(list);
   categories.setBackgroundColor(keyFace);settingsCategories(list,detail,false);
   var frame=col();frame.addView(sc,flex(FULL,0,1));
   var left=col();left.addView(categories,flex(FULL,0,1));
   splitPanes(main,left,frame,Math.min(240,width/3+16));
   var label=strong(settingTitle(detail),23,ink);label.setAccessibilityHeading(true);
   p.addView(label);gap(p,14);
  }else main.addView(sc,flex(FULL,0,1));
  switch(detail){
   case SETTINGS->{
    var edit=new EditText(this);settingsSearch=edit;edit.setSingleLine();edit.setTextColor(ink);edit.setHintTextColor(dim);edit.setHint("設定を検索");edit.setText(settingsQuery);edit.setSelection(settingsQuery.length());edit.setTextSize(16);edit.setBackground(round(paper,22));inset(edit,16,0);
    p.addView(edit,box(FULL,dp(50)));gap(p,12);
    var rows=col();p.addView(rows);settingsRows(rows);
    edit.addTextChangedListener(new TextWatcher(){
     public void beforeTextChanged(CharSequence s,int i,int n,int x){}
     public void afterTextChanged(Editable e){settingsQuery=e.toString();settingsRows(rows);}
     public void onTextChanged(CharSequence s,int i,int n,int x){}
    });
   }
   case INPUT->{
    header(p,"専用ABC");
    option(p,"ABCサイズ",abcSizeLabel(savedAbcSize())+"　·　試し打ち",this::startAbcTrial);
    toggle(p,"keyHaptics","触覚フィードバック",true);toggle(p,"keyGlow","押したキーを光らせる",true);toggle(p,"fnHints","Fn のヒント",true);
    toggle(p,"fnIcons","Fn の割り当てをアイコンで表示",false);
    option(p,"Fn の割り当て","ホームで Fn を押してから文字を長押しでも変更できます",this::fnKeyboard);
    header(p,"検索");
    option(p,"アプリの別名","一覧の長押しから編集",()->go(Page.APPS));
    option(p,"Web検索先","長押しで並べ替え",()->go(Page.SITES));
    header(p,"起動時のキーボード");
    mode(p,"ホーム","homeABC.v1",true);mode(p,"通常起動","startABC",false);
    mode(p,"ショートカット・検索ウィジェット","shortcutABC",false);
    option(p,"検索ショートカットを追加","対応するホームアプリにピン留め",()->{
     try{var manager=getSystemService(android.content.pm.ShortcutManager.class);
      if(manager.isRequestPinShortcutSupported()&&manager.requestPinShortcut(new android.content.pm.ShortcutInfo.Builder(this,"search").build(),null))return;
     }catch(RuntimeException ignored){}
     say("現在のホームはピン留めに対応していません");
    });
   }
   case DISPLAY->{
    if(displayScrollOnReturn>0){
     int restoreY=displayScrollOnReturn;displayScrollOnReturn=0;
     sc.post(()->{if(sc.isAttachedToWindow())sc.scrollTo(0,restoreY);});
    }
    option(p,"アプリ一覧の表示","内画面・外画面の列数と密度",()->go(Page.LIST));
    gestureOptions(p);
    if(designB()){
     header(p,"通知と検索の帯");
     toggle(p,"one.bTopActions","帯の補助アイコンを表示",true);
     toggle(p,"one.bWebIcon","Web検索アイコンを表示",true);
     toggle(p,"one.bListIcon","アプリ一覧アイコンを表示",true);
     toggle(p,"one.bClockEvent","次の予定を時計の下に表示",true);
     }
    var preview=clock(false);p.addView(preview,box(FULL,dp(204)));
    option(p,"時計のデザインと位置",faces[style],this::modifyClock);
    toggle(p,"one.largeClock","ホームの時計を大きく表示",!designB());
    toggle(p,"secondHand","アナログ時計の秒針",false);
    option(p,"時計の起動先",fnName(prefs.getString("clockApp","")),()->appsPicker("clockApp"));
    header(p,"天気と音楽");weather.options(p);
    toggle(p,"one.showWeather","時計の下に天気を表示",true);
    toggle(p,"player","再生中にプレイヤーを表示（通知アクセスが必要）",false);
    header(p,"Fold の配置");
    toggle(p,"pair","Fold 内画面で左右に分ける",true);
    toggle(p,"boardLeft",designB()?"情報・ウィジェットを左に置く":"時計・通知・ウィジェットを左に置く",true);
    header(p,"クイックアクセス");
    pick(p,"suggestionCount","おすすめ件数",numbers(25),designB()?4:6);
    int columns=prefs.getInt("suggestionColumns",designB()?4:6);
    option(p,"おすすめ列数",columns+"列",()->choose("おすすめ列数",new String[]{"3列","4列","5列","6列"},columns-3,i->{prefs.edit().putInt("suggestionColumns",i+3).apply();changed();}));
    toggle(p,"suggestionNames","アプリ名を表示",designB());toggle(p,"suggestionBadges","通知件数を表示",true);
    pick(p,"habitMode","おすすめの順序",AppOrder.LABELS,Habits.CONTEXT);
    option(p,"非表示を解除","今の場面で除外したアプリ",this::restoreHidden);
    header(p,"場面と学習");
    var editor=new SceneEditor(this);
    option(p,"場面を選ぶ",editor.summary(),editor::select);
    option(p,"場面を管理","名前・曜日・時間を設定",editor::manage);
    option(p,"固定と除外を管理","今の場面で表示するアプリ",editor::rules);
    if(prefs.getInt("habitMode",Habits.CONTEXT)==Habits.CONTEXT){
     toggle(p,"habitTime","時間帯・曜日を使う",true);
     toggle(p,"habitSequence","アプリを使う順番を学ぶ",true);
    }
    header(p,"ウィジェット");
    if(designB())toggle(p,"one.homeExternalWidgets","外画面のホームに他社製ウィジェットを表示",false);
    option(p,"ウィジェットの配置","追加・移動・サイズ",()->{
     displayScrollOnReturn=sc.getScrollY();
     widgets.begin(false);
    });
    header(p,"おすすめウィジェット");
    toggle(p,RecommendedWidget.LABELS,"ウィジェットにアプリ名を表示",false);
    toggle(p,RecommendedWidget.COMPACT,"小さいアイコン",false);
    toggle(p,RecommendedWidget.BACKGROUND,"背景を表示",true);
   }
   case LIST->{
    for(boolean inside:new boolean[]{false,true}){
     String key=inside?"inner":"outer";String name=inside?"内画面":"外画面";
     header(p,name+"　·　"+columns(inside,(inside?820:360)-58)+"列の表示例");
     pick(p,key+"Library",name+"の表示",new String[]{"自動","グリッド","リスト"},modeFor(inside));
     pick(p,key+"Density",name+"の密度",new String[]{"ゆったり","標準","詰める"},1);
     int n=prefs.getInt(key+"Columns",0);int[] choices={0,2,3,4,5,6,7,8,9,10};
     String[] list={"自動","2列","3列","4列","5列","6列","7列","8列","9列","10列"};
     option(p,name+"の列数",n==0?"自動":n+"列　·　幅に応じて調整",()->choose(name+"の列数",list,n==0?0:n-1,i->{prefs.edit().putInt(key+"Columns",choices[i]).apply();render();}));
    }
    toggle(p,"listNames","グリッドにアプリ名を表示",true);
   }
   case NOTIFICATIONS->{
    toggle(p,NoticeListener.ENABLED,"ホームに通知を表示",true);
    toggle(p,NoticeListener.SHOW_MUTED,"通知ミュート中も表示",false);
    option(p,"通知へのアクセス",NoticeListener.permitted(this)?"許可済み":"未許可",()->launch(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
    String status=!prefs.getBoolean(NoticeListener.ENABLED,true)?"ホーム表示オフ":
        !NoticeListener.permitted(this)?"Androidの設定で通知アクセスを許可":NoticeListener.status(this);
    var state=tx(status,14,dim);inset(state,10,8);p.addView(state,box(FULL,FIT));
    var blocked=PreviewPolicy.hidden(appPackages(),prefs.getStringSet(NoticeListener.APPS,Set.of()));
    boolean auto=prefs.getBoolean(NoticeListener.AUTO,true);
    String hidden=blocked.isEmpty()?"なし":blocked.size()+"件";
    option(p,"表示しないアプリ",!ready?"読み込み中":hidden+"　·　新しいアプリは"+(auto?"表示":"非表示"),()->permissions(NoticeListener.APPS));
    var modes=NoticeListener.BODY_MODES;
    int mode=NoticeListener.mode(prefs);
    option(p,"通知本文",modes[mode],()->choose("通知本文",modes,mode,i->{prefs.edit().putInt(NoticeListener.MODE,i).apply();changed();}));
    p.addView(tx(NoticeListener.bodyExplanation(mode),14,dim));
    if(mode==2)option(p,"メッセージの対象","アプリ別に選択",()->permissions(NoticeListener.TEXT));
    option(p,"本文を表示しないアプリ",prefs.getStringSet(NoticeListener.HIDDEN_BODY,Set.of()).size()+"件",()->permissions(NoticeListener.HIDDEN_BODY));
    toggle(p,NoticeListener.QUIET,"控えめな通知も表示",NoticeListener.DEFAULT_QUIET);
   }
   case APPEAR->{
    pick(p,"theme","配色",appearance,2);toggle(p,"statusBarVisible","ステータスバーを表示",true);
    if(designB())toggle(p,"one.translucentAbc","ホームのABCと帯を半透明にする",false);
    pick(p,"one.bottomSpace","外画面下部の余白",new String[]{"自動","標準","＋48 dp","＋88 dp","＋112 dp"},0);
    int wall=prefs.getInt("wall",3);
    option(p,"壁紙",HomeBackdrop.STYLES[wall],()->choose("ホームの壁紙",HomeBackdrop.STYLES,wall,backdrop::select));
    if(wall==5)option(p,"写真を解除","端末内のコピーを削除",backdrop::forget);
    option(p,"ホームアプリ","Android の既定アプリ設定",()->launch(new Intent(Settings.ACTION_HOME_SETTINGS)));
   }
   case SOURCES->{
    toggle(p,"events","カレンダーの予定",false);toggle(p,"contacts","連絡先",false);
    option(p,"フォルダ",prefs.contains("folder")?"選択済み":"未選択",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),613));
    if(prefs.contains("folder"))option(p,"フォルダの解除","検索対象から外す",()->folder(null));
    toggle(p,"rememberLaunches","起動回数を記録",true);toggle(p,"habitTies","検索順位に利用履歴を反映",true);
   }
   case HELP->{
    option(p,"ウィジェットの配置と復旧","保存済みの配置を確認",()->go(Page.BOARD));
    p.addView(tx("ホームはそのまま入力。空白の長押しでホーム設定を開きます。",15,dim));
   }
   case SITES->sites(p);
   default->{}
  }
  gap(p,28);
 }
 String[] numbers(int max){String[] n=new String[max];for(int i=0;i<n.length;i++)n[i]=""+i;return n;}
 void mode(LinearLayout panel,String title,String key,boolean fallback){
  boolean value=prefs.getBoolean(key,fallback);
  option(panel,title,value?"専用ABC":"端末IME",()->choose(key.equals("shortcutABC")?"ショートカットと\n検索ウィジェット":title,new String[]{"端末IME","専用ABC"},value?1:0,i->setFlag(key,i==1)));
 }
 void settingsRows(LinearLayout p){settingsCategories(p,Page.SETTINGS,true);}
 void settingsCategories(LinearLayout panel,Page current,boolean search){
  panel.removeAllViews();String q=search?settingsQuery.strip().toLowerCase(Locale.ROOT):"";
  Page[] pages={Page.INPUT,Page.DISPLAY,Page.NOTIFICATIONS,Page.APPEAR,Page.SOURCES,Page.HELP};
  String[] summaries={"ABC、Fn、検索先","時計、よく使うアプリ、列数","アクセスとアプリ別表示","テーマと壁紙","端末権限と検索対象","配置の復旧、使い方"};
  String[] words={"キーボード サイズ 触覚 IME 別名 Web","一覧 ジェスチャー 場面 天気 音楽 ウィジェット","本文 非表示 許可","ライト ダーク 余白","予定 連絡先 フォルダ","取消 ID"};
  for(int i=0;i<pages.length;i++){
   Page dest=pages[i];String title=settingTitle(dest),detail=summaries[i];
   if(!(title+detail+words[i]).toLowerCase(Locale.ROOT).contains(q))continue;
   if(search)option(panel,title,detail,()->go(dest));
   else{
    var item=strong(title,14,ink);item.setGravity(START|CENTER_VERTICAL);item.setMaxLines(2);
    boolean chosen=current==dest||dest==Page.DISPLAY&&current==Page.LIST||dest==Page.INPUT&&current==Page.SITES;
    click(item,title,chosen?selected:0,10,()->go(dest));item.setSelected(chosen);
    inset(item,9,4);item.setMinHeight(dp(56));panel.addView(item,box(FULL,FIT));
   }
  }
  if(panel.getChildCount()==0)panel.addView(tx("一致する設定はありません",15,dim));
 }
 void gestureOptions(LinearLayout p){
  header(p,"ジェスチャー");
  for(int i=0;i<directions.length;i++){
   int id=i,code=gestureCode(i);String key="gesture."+id;
   option(p,directions[id],actions[code],()->choose(directions[id],actions,code,k->{
    if(k==9){var entries=all;choose("指定アプリ",entries.stream().map(Entry::title).toArray(String[]::new),-1,n->{prefs.edit().putInt(key,9).putString(key+".app",entries.get(n).id()).apply();changed();});}
    else{prefs.edit().putInt(key,k==12?0:k).putBoolean(key+".system",k==12).apply();changed();}
   }));
  }
 }

 void fnKeyboard(){
  var panel=col();
  for(String row:KeyInput.ABC){
   var strip=row();
   for(char k:row.toCharArray()){String code=""+k;var b=action(code,()->assign(code));inset(b,0,0);strip.addView(b,flex(0,dp(52),1));}
   panel.addView(strip);
  }
  dialog().setTitle("割り当てるキーを選択").setView(panel).setNegativeButton("閉じる",null).show();
 }
 void restoreHidden(){
  var entries=new ArrayList<Entry>();var excluded=model.habits.hidden(scene);
  for(var e:all)if(excluded.contains(e.id()))entries.add(e);
  if(entries.isEmpty()){say("非表示のアプリはありません");return;}
  choose("おすすめに戻す",entries.stream().map(Entry::title).toArray(String[]::new),-1,i->{model.habits.rule(scene,entries.get(i).id(),0);changed();});
 }
 void sites(LinearLayout p){
  toggle(p,"showWeb","Web検索を表示",true);toggle(p,"customTabs","アプリ内ブラウザーを使用",true);
  var order=new ArrayList<>(Destinations.order(prefs));
  header(p,"長押しで移動　·　先頭が Enter の検索先");
  for(int id:List.copyOf(order)){
   var site=Destinations.all[id];var r=row();r.addView(appIcon(site.pkg()),box(dp(34),dp(34)));
   r.addView(tx("　"+site.name(),16,ink),flex(0,FIT,1));r.addView(action("外す",()->{order.remove(Integer.valueOf(id));save("sites",TextUtils.join(",",order));}));
   r.setOnLongClickListener(v->v.startDragAndDrop(ClipData.newPlainText("site",""),new View.DragShadowBuilder(v),site,0));
   r.setOnDragListener((v,e)->{if(!(e.getLocalState() instanceof Destinations.Site moved))return false;
    if(e.getAction()==DragEvent.ACTION_DROP){int start=Arrays.asList(Destinations.all).indexOf(moved),idx=order.indexOf(id);
     if(idx>=0&&order.remove(Integer.valueOf(start))){order.add(idx,start);save("sites",TextUtils.join(",",order));}}return true;});
   p.addView(r,box(FULL,dp(64)));
  }
  p.addView(action("検索先を追加",()->choose("検索先を追加",Arrays.stream(Destinations.all).map(Destinations.Site::name).toArray(String[]::new),-1,i->{if(!order.contains(i)){order.add(i);save("sites",TextUtils.join(",",order));}})));
 }
 Set<String> appPackages(){
  var ids=new HashSet<String>();
  for(var e:all)if(e.kind()==Kind.APP && e.icon()!=null)ids.add(e.icon().getPackageName());
  return ids;
 }
 void permissions(String key){
  if(!ready||all.isEmpty()){say("アプリ一覧の読み込み後に開いてください");return;}
  boolean scope=key.equals(NoticeListener.APPS);
  boolean hideBody=key.equals(NoticeListener.HIDDEN_BODY);
  boolean wasAuto=prefs.getBoolean(NoticeListener.AUTO,false);
  var future=new Switch(this);
  future.setText("新しいアプリも非表示にする");future.setTextColor(ink);future.setChecked(!wasAuto);
  future.setMinimumHeight(dp(52));
  var ids=new HashSet<>(prefs.getStringSet(key,Set.of()));var p=col();var scroll=new ScrollView(this);scroll.addView(p);
  if(scope){
   p.addView(future,box(FULL,FIT));
   p.addView(tx("チェックしたアプリの通知を隠します",14,dim),box(FULL,FIT));
  }
  var rows=new LinkedHashMap<String,CheckBox>();
  var allButton=action(scope||hideBody?"すべて隠す":"全選択",()->rows.values().forEach(v->v.setChecked(true)));var bar=row();bar.addView(allButton);
  bar.addView(action(scope||hideBody?"すべて表示":"全解除",()->{if(!scope)ids.clear();rows.values().forEach(v->v.setChecked(false));}));p.addView(bar);
  for(var e:all){
   if(e.kind()!=Kind.APP || e.icon()==null)continue;
   String pkg=e.icon().getPackageName();if(rows.containsKey(pkg))continue;
   var r=row();r.addView(appIcon(pkg),box(dp(40),dp(40)));var check=new CheckBox(this);check.setText(e.title());check.setTextColor(ink);
   rows.put(pkg,check);check.setChecked(scope!=ids.contains(pkg));r.addView(check,flex(0,FIT,1));p.addView(r,box(FULL,dp(56)));
  }
  inset(p,16,4);
  dialog().setTitle(scope?"表示しないアプリ":hideBody?"本文を表示しないアプリ":"本文を許可するアプリ").setView(scroll).setNegativeButton("取消",null).setPositiveButton("適用",(d,i)->{
   rows.forEach((pkg,v)->{if(scope!=v.isChecked())ids.add(pkg);else ids.remove(pkg);});
   boolean auto=scope&&!future.isChecked();
   Runnable apply=()->{
    if(!appPackages().equals(rows.keySet())){say("アプリ一覧が変わりました。もう一度選んでください");return;}
    var edit=prefs.edit().putStringSet(key,ids);
    if(scope){
     var known=new HashSet<>(prefs.getStringSet(NoticeListener.KNOWN,Set.of()));
     known.addAll(rows.keySet());
     edit.putBoolean(NoticeListener.AUTO,auto).putStringSet(NoticeListener.KNOWN,known);
    }
    edit.apply();changed();
   };
   if(!hideBody && ((auto&&!wasAuto)||!prefs.getStringSet(key,Set.of()).containsAll(ids))){
    String message=(auto&&!wasAuto?"今後追加するアプリも通知の表示対象になります。":"選んだアプリの通知を表示対象に追加します。")
       +NoticeListener.bodyExplanation(NoticeListener.mode(prefs));
    dialog().setTitle("ホームに表示しますか？").setMessage(message).setNegativeButton("取消",null)
     .setPositiveButton("許可",(b,k)->apply.run()).show();
   }else apply.run();
  }).show();
 }
 void folder(Uri uri){
  String old=prefs.getString("folder",null);
  try{if(uri!=null)getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
  catch(SecurityException e){say("このフォルダは利用できません");return;}
  String next=uri==null?null:uri.toString();save("folder",next);
  if(old!=null&&!old.equals(next))try{getContentResolver().releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}
 }
 @Override protected void onActivityResult(int id,int result,Intent data){
  super.onActivityResult(id,result,data);
  if(id==HomeBackdrop.PHOTO&&result==RESULT_OK&&data!=null)backdrop.importPhoto(data.getData());
  if(id==613&&result==RESULT_OK&&data!=null&&data.getData()!=null)folder(data.getData());
  if(id==HostedWidgets.BIND||id==HostedWidgets.CONFIG){widgets.host.result(id,result,data);}
 }


}
