package app.rinmado.palette;

import android.appwidget.*;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.*;

/** Shared, filterable list. Only visible rows resolve icons and widget previews. */
final class Chooser {
    record Row(String id,String label,String sub,AppWidgetProviderInfo widget,String pkg){}
    static void apps(PaletteActivity a,String title,List<DeviceIndex.Entry> apps,Consumer<DeviceIndex.Entry> action){
        var rows=new ArrayList<Row>();
        var map=new HashMap<String,DeviceIndex.Entry>();
        for(var e:apps) {
            map.put(e.id(),e);
            rows.add(new Row(e.id(),e.title(),e.icon().getPackageName(),null,e.icon().getPackageName()));
        }
        show(a,title,rows,null,false,id->action.accept(map.get(id)),null);
    }
    static void widgets(PaletteActivity a,List<AppWidgetProviderInfo> list,Consumer<AppWidgetProviderInfo> action){
        var rows=new ArrayList<Row>();
        var pm=a.getPackageManager();
        float density=a.getResources().getDisplayMetrics().density;
        for(int i=0;i<list.size();i++){
            var p=list.get(i);String pkg=p.provider.getPackageName();
            String name=pkg;
            try{name=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString();}catch(Exception ignored){}
            String size=p.targetCellWidth>0 && p.targetCellHeight>0?p.targetCellWidth+" × "+p.targetCellHeight:
                Math.round(p.minWidth/density)+" × "+Math.round(p.minHeight/density)+"dp";
            rows.add(new Row(""+i,p.loadLabel(pm),name+"  ·  "+size+(p.resizeMode==0?"  固定":"  伸縮可"),p,pkg));
        }
        rows.sort(Comparator.comparing(Row::sub,java.text.Collator.getInstance()));
        show(a,"Android ウィジェット",rows,null,false,id->action.accept(list.get(Integer.parseInt(id))),null);
    }
    static void show(PaletteActivity a,String title,List<Row> rows,Set<String> chosen,boolean bulk,
                     Consumer<String> pick,Runnable save) {
        var panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(12*a.getResources().getDisplayMetrics().density);
        panel.setPadding(pad,pad,pad,0);
        var search=new EditText(a);search.setHint("名前で検索");search.setSingleLine();
        search.setTextColor(a.ink());search.setHintTextColor(a.tint());
        panel.addView(search,new LinearLayout.LayoutParams(-1,4*pad));
        var actions=new LinearLayout(a);
        var selected=new CheckBox(a);selected.setTextColor(a.ink());selected.setText("選択済み");
        var visible=new ArrayList<>(rows);
        if(chosen!=null){
            actions.addView(selected);
            panel.addView(actions,new LinearLayout.LayoutParams(-1,-2));
        }
        var list=new ListView(a);
        panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        var builder=a.dialog().setTitle(title).setView(panel).setNegativeButton("キャンセル",null);
        if(save!=null)builder.setPositiveButton("保存",(d,i)->save.run());
        var dialog=builder.create();
        var pm=a.getPackageManager();
        var cache=new android.util.LruCache<String,Drawable>(16);
        var adapter=new BaseAdapter(){
            public int getCount(){return visible.size();}
            public Row getItem(int pos){return visible.get(pos);}
            public long getItemId(int pos){return pos;}
            public View getView(int pos,View old,ViewGroup parent){
                var row=getItem(pos);
                var box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(0,pad,0,pad);
                var line=new LinearLayout(a);line.setGravity(Gravity.CENTER_VERTICAL);
                var icon=new ImageView(a);
                try{icon.setImageDrawable(pm.getApplicationIcon(row.pkg));}catch(Exception ignored){icon.setImageResource(android.R.drawable.sym_def_app_icon);}
                line.addView(icon,new LinearLayout.LayoutParams(3*pad,3*pad));
                var text=new TextView(a);text.setTextColor(a.ink());text.setPadding(pad,0,0,0);
                text.setTextSize(15);
                var label=new SpannableString(row.label+"\n"+row.sub);
                label.setSpan(new android.text.style.RelativeSizeSpan(.77f),row.label.length(),label.length(),0);
                text.setText(label);line.addView(text,new LinearLayout.LayoutParams(0,-2,1));
                if(chosen!=null){
                    var check=new CheckBox(a);check.setChecked(chosen.contains(row.id));
                    check.setClickable(false);check.setFocusable(false);check.setButtonTintList(android.content.res.ColorStateList.valueOf(a.tint()));
                    line.addView(check);
                }
                box.addView(line);
                if(row.widget!=null){
                    Drawable preview=cache.get(row.id);
                    try{
                        if(preview==null)preview=row.widget.loadPreviewImage(a,a.getResources().getDisplayMetrics().densityDpi);
                        if(preview!=null)cache.put(row.id,preview);
                    }catch(RuntimeException ignored){}
                    if(preview!=null){
                        var picture=new ImageView(a);picture.setImageDrawable(preview);picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        picture.setPadding(0,pad,0,0);
                        box.addView(picture,new LinearLayout.LayoutParams(-1,pad*10));
                    }else{
                        var note=new TextView(a);note.setText("プレビュー未提供");note.setTextColor(a.tint());
                        note.setGravity(Gravity.CENTER);box.addView(note,new LinearLayout.LayoutParams(-1,pad*4));
                    }
                }
                return box;
            }
        };
        list.setAdapter(adapter);
        Runnable filter=()->{
            String q=Match.normalized(search.getText().toString());
            visible.clear();
            for(var r:rows)if((!selected.isChecked() || chosen.contains(r.id)) &&
                Match.normalized(r.label+" "+r.sub).contains(q))visible.add(r);
            if(chosen!=null)selected.setText("選択済み "+chosen.size());
            adapter.notifyDataSetChanged();
        };
        if(chosen!=null){
            selected.setOnCheckedChangeListener((b,on)->filter.run());
            if(bulk) for(boolean on:new boolean[]{true,false}){
                var b=new TextView(a);b.setText(on?"全選択":"全解除");b.setTextColor(a.tint());b.setGravity(Gravity.CENTER);
                b.setOnClickListener(v->{for(var r:visible)if(on)chosen.add(r.id);else chosen.remove(r.id);filter.run();});
                actions.addView(b,new LinearLayout.LayoutParams(0,4*pad,1));
            }
        }
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int b,int c){}
            public void onTextChanged(CharSequence s,int st,int b,int c){filter.run();}
            public void afterTextChanged(Editable s){}
        });
        list.setOnItemClickListener((l,v,i,id)->{
            if(i>=visible.size())return;
            var key=visible.get(i).id;
            if(chosen==null){dialog.dismiss();pick.accept(key);}
            else {if(!chosen.add(key))chosen.remove(key);filter.run();}
        });
        filter.run();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.show();
        dialog.getWindow().setLayout(-1,(int)(a.getWindowManager().getCurrentWindowMetrics().getBounds().height()*.85));
    }
}
