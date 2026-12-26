package app.rinmado.palette;

import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class Destinations {
    record Site(String name,String tag,String pkg,String url,int color) {
        String link(String text){return url+URLEncoder.encode(text.strip(),StandardCharsets.UTF_8).replace("+","%20");}
    }
    static final Site[] all={
        new Site("Google","G","com.google.android.googlequicksearchbox","https://www.google.com/search?q=",0xff2867be),
        new Site("Play ストア","▷","com.android.vending","https://play.google.com/store/search?c=apps&q=",0xff09765b),
        new Site("YouTube","▶","com.google.android.youtube","https://www.youtube.com/results?search_query=",0xffd32133),
        new Site("Google マップ","⌖","com.google.android.apps.maps","https://www.google.com/maps/search/?api=1&query=",0xff1d7c91),
        new Site("Amazon.co.jp","a","com.amazon.mShop.android.shopping","https://www.amazon.co.jp/s?k=",0xff283d54),
        new Site("Yahoo! JAPAN","Y!","jp.co.yahoo.android.yjtop","https://search.yahoo.co.jp/search?p=",0xffac142a),
        new Site("DuckDuckGo","D","com.duckduckgo.mobile.android","https://duckduckgo.com/?q=",0xffbd471d),
        new Site("Bing","b","com.microsoft.bing","https://www.bing.com/search?q=",0xff166d8b),
        new Site("Wikipedia","W","org.wikipedia","https://ja.wikipedia.org/wiki/Special:Search?search=",0xff384450)
    };
    static List<Integer> order(SharedPreferences p){
        var ids=new ArrayList<Integer>();
        String defaults=switch(p.getString("webEngine","")){
            case "DUCKDUCKGO" -> "6,1,2";
            case "BING" -> "7,1,2";
            default -> "0,1,2";
        };
        for(String k:p.getString("sites",defaults).split(","))try{
            int id=Integer.parseInt(k);
            if(id>=0 && id<all.length && !ids.contains(id))ids.add(id);
        }catch(NumberFormatException ignored){}
        return ids;
    }
}
