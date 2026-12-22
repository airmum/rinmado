package app.rinmado.palette;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.widget.TextView;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Optional, city-level weather. Neither GPS nor user-entered URLs are used. */
final class Sky {
    static final String[] sources={"オフ","Open-Meteo · 現在の天気","天気予報 API · 気象庁の予報"};
    static final String[] cities={"札幌","仙台","新潟","東京","横浜","さいたま","千葉","静岡","名古屋","京都","大阪","神戸","広島","高松","福岡","熊本","鹿児島","那覇"};
    static final String[] codes={"016010","040010","150010","130010","140010","110010","120010","220010","230010","260010","270000","280010","340010","370000","400010","430010","460010","471010"};
    static final String[] coordinates={"43.06,141.35","38.27,140.87","37.92,139.04","35.68,139.69","35.44,139.64","35.86,139.65","35.61,140.12","34.98,138.38","35.18,136.91","35.01,135.77","34.69,135.50","34.69,135.20","34.39,132.46","34.34,134.05","33.59,130.40","32.80,130.71","31.60,130.56","26.21,127.68"};
    private static final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Weather");t.setDaemon(true);return t;});
    private static final Set<String> inFlight=ConcurrentHashMap.newKeySet();
    final PaletteActivity a;
    final SharedPreferences p;
    Sky(PaletteActivity a,SharedPreferences p){this.a=a;this.p=p;}
    void options(android.widget.LinearLayout page){
        int source=p.getInt("sky",0),city=p.getInt("city",3);
        a.option(page,"天気の取得先",sources[source],()->a.choose("天気の取得先",sources,source,v->{
            if(v==0){save("sky",0);return;}
            a.dialog().setTitle(sources[v]).setMessage("選択した都市の"+(v==1?"代表座標をOpen-Meteo":"地域コードをweather.tsukumijima.net")+
                "に送ります。GPSは使用しません。現在は"+cities[city]+"です。"+(v==1?"無料版は非商用利用向けです。":"気象庁の予報を加工して表示します。"))
                .setPositiveButton("有効にする",(d,i)->save("sky",v)).setNegativeButton("取消",null).show();
        }));
        a.option(page,"天気の都市",cities[city],()->a.choose("天気の都市",cities,city,i->save("city",i)));
        if(source!=0)a.option(page,"天気の更新",text()+"  ·  "+time(),()->{refresh(true);a.say("更新は最短5分間隔です");});
    }
    private void save(String key,int n){
        p.edit().putInt(key,n).apply();refresh(false);a.infoSettings();a.infoChanged();
    }
    String key(){return "forecast."+p.getInt("sky",0)+"."+p.getInt("city",3);}
    String time(){
        long t=p.getLong(key()+".at",0);
        return t==0?"未取得":android.text.format.DateFormat.format("M/d HH:mm",t)+" 更新";
    }
    String text(){
        int source=p.getInt("sky",0);
        if(source==0)return "天気を設定";
        String k=key();
        if(System.currentTimeMillis()-p.getLong(k+".at",0)>3*3600000L)
            return inFlight.contains(k)?"取得中…":"天気を取得できません";
        return cities[p.getInt("city",3)]+"  "+p.getString(k,"");
    }
    void bind(TextView v){
        int size=Math.round(24*a.getResources().getDisplayMetrics().density);
        v.setText(text());
        int type=System.currentTimeMillis()-p.getLong(key()+".at",0)<3*3600000L?p.getInt(key()+".type",-1):-1;
        v.setCompoundDrawablesRelative(new Icon(type,size,a.tint()),null,null,null);
        v.setCompoundDrawablePadding(size/4);
        v.setOnClickListener(b->{
            if(p.getInt("sky",0)==0){a.infoSettings();return;}
            a.dialog().setTitle(text()).setMessage(time()+"\n"+(p.getInt("sky",0)==1?"Open-Meteo · CC BY 4.0\n現在の天気と気温（丸めて表示）":"気象庁／天気予報 API（livedoor 天気互換）\n今日の予報を加工して表示"))
                .setPositiveButton("設定",(d,i)->a.infoSettings()).setNegativeButton("閉じる",null)
                .setNeutralButton("出典",(d,i)->a.launch(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(p.getInt("sky",0)==1?"https://open-meteo.com/":"https://weather.tsukumijima.net/")))).show();
        });
    }
    void refresh(boolean manual){
        int source=p.getInt("sky",0),city=p.getInt("city",3);
        if(source==0)return;
        String key=key();
        long now=System.currentTimeMillis();
        long elapsed=now-p.getLong(key+".try",0);
        if((elapsed>=0 && elapsed<(manual?300000L:1800000L)) || !inFlight.add(key))return;
        p.edit().putLong(key+".try",now).apply();
        var ctx=a.getApplicationContext();
        var ref=new java.lang.ref.WeakReference<>(a);
        worker.execute(()->fetch(ctx,ref,source,city,key));
    }
    private static void fetch(Context c,java.lang.ref.WeakReference<PaletteActivity> ref,int source,int city,String key){
        HttpURLConnection conn=null;
        try{
            String url=source==1?"https://api.open-meteo.com/v1/forecast?latitude="+coordinates[city].replace(",","&longitude=")+"&current=temperature_2m,weather_code":
                "https://weather.tsukumijima.net/api/forecast/city/"+codes[city];
            conn=(HttpURLConnection)new URL(url).openConnection();
            conn.setConnectTimeout(6500);conn.setReadTimeout(6500);conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent","Rinmado/1.0 (personal Android home)");
            if(conn.getResponseCode()!=200)return;
            var out=new ByteArrayOutputStream();
            try(var in=conn.getInputStream()){
                byte[] b=new byte[4096];int n;
                while((n=in.read(b))!=-1){if(out.size()+n>262144)return;out.write(b,0,n);}
            }
            var json=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            int type;String value;
            if(source==1){
                var x=json.getJSONObject("current");int code=x.getInt("weather_code");
                type=code<=1?0:code<=48?1:code>=71 && code<80 || code==85 || code==86?3:code>=95?4:2;
                value=Math.round(x.getDouble("temperature_2m"))+"°C";
            }else{
                var x=json.getJSONArray("forecasts").getJSONObject(0);
                value=x.getString("telop");
                if(value.length()>28)return;
                type=value.startsWith("晴")?0:value.startsWith("曇")?1:value.startsWith("雪")?3:2;
                String max=x.getJSONObject("temperature").getJSONObject("max").optString("celsius","");
                if(max.matches("-?[0-9]{1,2}"))value+="  最高"+max+"°C";
            }
            c.getSharedPreferences("rinmado",0).edit().putString(key,value).putInt(key+".type",type).putLong(key+".at",System.currentTimeMillis()).apply();
        }catch(Exception ignored){}finally{
            if(conn!=null)conn.disconnect();inFlight.remove(key);
            c.getMainExecutor().execute(()->{var a=ref.get();if(a!=null && !a.isDestroyed())a.infoChanged();});
        }
    }
    static final class Icon extends Drawable{
        final int type;
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        Icon(int type,int size,int color){this.type=type;setBounds(0,0,size,size);pen.setColor(color);pen.setStrokeWidth(1.7f);pen.setStrokeCap(Paint.Cap.ROUND);}
        public void draw(Canvas c){
            int state=c.save();c.translate(getBounds().left,getBounds().top);c.scale(getBounds().width()/24f,getBounds().height()/24f);
            if(type==0){
                pen.setColor(0xffffb546);c.drawCircle(12,12,5,pen);
                for(int i=0;i<8;i++){c.drawLine(12,1,12,4,pen);c.rotate(45,12,12);}
            }else{
                c.drawCircle(11,9,5,pen);c.drawRoundRect(2,9,22,16,4,4,pen);
                if(type==2)for(int i=7;i<21;i+=6)c.drawLine(i,18,i-2,21,pen);
                if(type==3)for(int i=6;i<21;i+=6)c.drawCircle(i,20,1.3f,pen);
                if(type==4){pen.setColor(0xffffb546);c.drawLine(13,14,10,18,pen);c.drawLine(10,18,14,18,pen);c.drawLine(14,18,12,22,pen);}
            }
            c.restoreToCount(state);
        }
        public void setAlpha(int alpha){pen.setAlpha(alpha);}
        public void setColorFilter(ColorFilter f){pen.setColorFilter(f);}
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
