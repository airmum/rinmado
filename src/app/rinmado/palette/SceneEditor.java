package app.rinmado.palette;

import android.app.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.time.ZonedDateTime;

/** Edits the existing scene records in place. The draft lives only in the dialog. */
final class SceneEditor {
 private static final String[] DAYS={"手動のみ","毎日","平日","土日"};
 final PaletteActivity a;
 final Personalization habits;
 SceneEditor(PaletteActivity activity){a=activity;habits=a.model.habits;}
 Habits.Scene current(){return HabitSettings.activeScene(habits,a.prefs,ZonedDateTime.now());}
 String summary(){
  return current().name() + ("auto".equals(a.prefs.getString("activeScene","auto"))?"　·　自動":"　·　手動");
 }
 void refresh(){
  a.scene=current().id();
  a.changed();
  PaletteWidgets.refreshFavorites(a);
  RecommendedWidget.refresh(a);
 }
 void select(){
  var ids=new ArrayList<>(List.of("auto",Habits.DEFAULT_SCENE.id()));
  var names=new ArrayList<>(List.of("自動　·　時間で切り替える",Habits.DEFAULT_SCENE.name()));
  for(var s:habits.scenes()){ids.add(s.id());names.add(s.name());}
  int selected=Math.max(0,ids.indexOf(a.prefs.getString("activeScene","auto")));
  a.dialog().setTitle("今の場面").setSingleChoiceItems(names.toArray(String[]::new),selected,(d,i)->{
   a.prefs.edit().putString("activeScene",ids.get(i)).apply();d.dismiss();refresh();
  }).setNeutralButton("管理",(d,i)->manage()).setNegativeButton("取消",null).show();
 }
 static String time(int t){return String.format(Locale.ROOT,"%02d:%02d",t/60,t%60);}
 static String schedule(Habits.Scene s){
  if(s.days()<=0||s.days()>=DAYS.length)return DAYS[0];
  return DAYS[s.days()]+"　"+time(s.start())+" – "+(s.end()<s.start()?"翌 ":"")+time(s.end());
 }
 void manage(){
  var items=habits.scenes();
  var labels=new ArrayList<String>();labels.add("＋　新しい場面");
  for(var s:items)labels.add(s.name()+"\n"+schedule(s)+"　·　編集");
  a.dialog().setTitle("場面を管理").setItems(labels.toArray(String[]::new),
   (d,i)->edit(i==0?null:items.get(i-1))).setNegativeButton("閉じる",null).show();
 }
 void edit(Habits.Scene old){
  var draft=old!=null?old:new Habits.Scene(UUID.randomUUID().toString(),"",0,540,1080);
  var box=a.col();a.inset(box,20,8);
  var scroll=new ScrollView(a);scroll.addView(box);
  var name=new EditText(a);
  name.setTextColor(a.ink);name.setHintTextColor(a.dim);name.setSingleLine();
  name.setHint("場面の名前");name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
  name.setText(draft.name());name.setSelection(name.length());box.addView(name);
  a.header(box,"自動切り替え");
  var days=new RadioGroup(a);
  for(var label:DAYS){
   var button=new RadioButton(a);button.setId(View.generateViewId());button.setText(label);
   button.setTextColor(a.ink);button.setMinHeight(a.dp(48));days.addView(button);
  }
  box.addView(days);
  days.check(days.getChildAt(draft.days()>=0&&draft.days()<4?draft.days():0).getId());
  int[] times={draft.start(),draft.end()};
  var hours=a.col();box.addView(hours);
  class Redraw implements Runnable { public void run(){
   hours.removeAllViews();
   if(days.getCheckedRadioButtonId()==days.getChildAt(0).getId())return;
   for(int n=0;n<2;n++){
    int index=n;String label=n==0?"開始時刻":"終了時刻";
    a.option(hours,label,(n==1 && times[1]<times[0]?"翌 ":"")+time(times[n]),()->{
     int min=times[index];
     var picker=new TimePickerDialog(a,a.night()?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert,
        (v,h,m)->{times[index]=h*60+m;run();},min/60,min%60,true);
     picker.setTitle(label);picker.show();
    });
   }
  }}
  var redraw=new Redraw();
  days.setOnCheckedChangeListener((v,id)->redraw.run());redraw.run();
  var b=a.dialog().setTitle(old==null?"新しい場面":"場面を編集").setView(scroll)
   .setNegativeButton("取消",null).setPositiveButton("保存",null);
  if(old!=null)b.setNeutralButton("削除",(d,i)->a.dialog().setTitle(old.name()+" を削除しますか？")
   .setMessage("この場面の固定と除外も解除されます。")
   .setNegativeButton("取消",null).setPositiveButton("削除",(x,k)->{
    habits.deleteScene(old.id());refresh();
   }).show());
  var dialog=b.create();
  dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   String value=name.getText().toString().strip();
   if(value.isBlank()){name.setError("名前を入力してください");return;}
   var list=habits.scenes();
   if(old!=null&&!list.contains(old)){a.say("場面が変更されました。開き直してください");return;}
   if(value.equals("自動") || value.equals(Habits.DEFAULT_SCENE.name()) ||
     list.stream().anyMatch(s->!s.id().equals(draft.id())&&s.name().equals(value))){
    name.setError("この名前は使用中です");return;
   }
   int which=days.indexOfChild(days.findViewById(days.getCheckedRadioButtonId()));
   if(which<0||which>0&&times[0]==times[1]){a.say("開始と終了に異なる時刻を指定してください");return;}
   habits.saveScene(new Habits.Scene(draft.id(),value,which,times[0],times[1]));
   dialog.dismiss();refresh();manage();
  }));
  dialog.show();
 }
 void rules(){
  var scene=current();var pinned=habits.pinned(scene.id());var hidden=habits.hidden(scene.id());
  var names=new ArrayList<String>();var entries=new LinkedHashMap<String,String>();
  for(var e:a.all)if(e.kind()==DeviceIndex.Kind.APP)entries.put(e.id(),e.title());
  var ids=new ArrayList<>(entries.keySet());
  if(ids.isEmpty()){a.say("アプリの読み込み後に開いてください");return;}
  for(var id:ids)names.add(entries.get(id)+(pinned.contains(id)?"　·　固定":hidden.contains(id)?"　·　除外":""));
  a.dialog().setTitle(scene.name()+" のおすすめ").setItems(names.toArray(String[]::new),(d,i)->{
   String id=ids.get(i);
   a.choose(entries.get(id),new String[]{"自動","固定","除外"},pinned.contains(id)?1:hidden.contains(id)?2:0,mode->{
    habits.rule(scene.id(),id,mode);refresh();
   });
  }).setNegativeButton("閉じる",null).show();
 }
}
