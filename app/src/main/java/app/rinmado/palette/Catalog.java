package app.rinmado.palette;
import android.content.*;
import android.net.Uri;
import java.util.*;
import app.rinmado.palette.DeviceIndex.Entry;

// Owned by a single worker. No view or activity state crosses the ranking boundary.
final class Catalog {
 final Context app;
 final SharedPreferences prefs;
 final Personalization habits;
 final SearchEngine engine;
 List<Match.Indexed<Entry>> index=List.of();
 List<Habits.Use> local=List.of();
 int version;
 Catalog(Context c, SharedPreferences p){
  app=c.getApplicationContext();prefs=p;habits=new Personalization(app,p);
  engine=new SearchEngine(p,habits);
 }
 record Data(List<Entry> all,List<Entry> quick,Entry event,String scene,boolean unavailable){}
 Data load() throws InterruptedException {
  var snap=AppCatalog.read(app,prefs);
  var core=engine.apps(snap);
  long now=System.currentTimeMillis();
  local=prefs.getBoolean("rememberLaunches",true)?habits.historySnapshot(now):List.of();
  version++;
  var q=engine.find(core,"",false,prefs.getInt("habitMode",Habits.CONTEXT),local,version);
  // Keep the launcher searchable, but don't recommend returning to this same screen.
  q.entries().removeIf(e -> e.icon().getPackageName().equals(app.getPackageName()) && !q.pins().contains(e.id()));
  var list=engine.find(core,"",true,AppOrder.NAME,local,version);
  DeviceIndex sources=new DeviceIndex(app,prefs);
  var extra=new ArrayList<Entry>();
  boolean failed=false;
  if(prefs.getBoolean("events",false)&&DeviceIndex.granted(app,android.Manifest.permission.READ_CALENDAR))
    try{sources.events(extra);}catch(RuntimeException e){failed=true;}
  Entry event=extra.isEmpty()?null:extra.get(0);
  if(prefs.getBoolean("contacts",false)&&DeviceIndex.granted(app,android.Manifest.permission.READ_CONTACTS))
    try{sources.contacts(extra);}catch(RuntimeException e){failed=true;}
  String folder=prefs.getString("folder",null);
  if(folder!=null)try{sources.files(extra,Uri.parse(folder));}catch(RuntimeException e){failed=true;}
  engine.append(core,extra);index=core;
  return new Data(list.entries(),q.entries(),event,q.scene().id(),failed);
 }
 List<Entry> find(String text)throws InterruptedException{
  return engine.find(index,text,false,prefs.getInt("habitMode",Habits.CONTEXT),local,version).entries();
 }
}
