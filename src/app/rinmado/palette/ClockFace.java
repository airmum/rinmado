package app.rinmado.palette;

import android.graphics.*;
import android.widget.*;
import android.view.Gravity;
import android.provider.CalendarContract;
import android.content.Intent;
import android.net.Uri;
import java.util.Calendar;

/** TextClock owns minute, time zone and visibility changes, including in analog mode. */
final class ClockFace extends TextClock {
    private final boolean analog;
    private final int tint;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    ClockFace(PaletteActivity a,String style){
        super(a);analog=style.equals("analog");tint=a.tint();
        setGravity(Gravity.CENTER);setTextColor(a.ink());setIncludeFontPadding(false);setMaxLines(1);setHorizontallyScrolling(false);
        boolean date=style.equals("date")||style.equals("day");
        if(date){
            String pattern=style.equals("day")?"EEE d":"M月d日 (EEE)";
            setFormat12Hour(pattern);setFormat24Hour(pattern);
        }else{setFormat12Hour("h:mm");setFormat24Hour("H:mm");
            seconds(a.getSharedPreferences("rinmado",0).getBoolean("secondHand",false));}
        setTypeface(Typeface.create(style.equals("bold")?"sans-serif-medium":"sans-serif-light",0));
        setAutoSizeTextTypeUniformWithConfiguration(12,date?24:88,2,android.util.TypedValue.COMPLEX_UNIT_SP);
        setOnClickListener(v->{if(date)a.launch(new Intent(Intent.ACTION_VIEW, Uri.withAppendedPath(CalendarContract.CONTENT_URI,"time/"+System.currentTimeMillis())));
            else a.openClock(false);});
    }
    void seconds(boolean enabled){
        if(!analog)return;
        setFormat12Hour(enabled?"h:mm:ss":"h:mm");
        setFormat24Hour(enabled?"H:mm:ss":"H:mm");
    }
    @Override protected void onDraw(Canvas c){
        if(!analog){super.onDraw(c);return;}
        var now=Calendar.getInstance();
        float radius=Math.min(getWidth(),getHeight())*.44f;
        int n=c.save();c.translate(getScrollX()+getWidth()/2f,getScrollY()+getHeight()/2f);c.scale(radius/100,radius/100);
        int ink=getCurrentTextColor();
        pen.setColor(ink);pen.setStyle(Paint.Style.STROKE);pen.setStrokeCap(Paint.Cap.ROUND);
        for(int i=0;i<60;i++){
            pen.setAlpha(i%5==0?235:90);pen.setStrokeWidth(i%5==0?4:1.8f);
            c.drawLine(0,-97,0,i%5==0?-85:-93,pen);c.rotate(6);
        }
        pen.setAlpha(255);pen.setStrokeWidth(9);
        int m=now.get(Calendar.MINUTE);
        int k=c.save();c.rotate(now.get(Calendar.HOUR)*30+m*.5f);c.drawLine(0,6,0,-49,pen);c.restoreToCount(k);
        if(getFormat24Hour().toString().endsWith("ss")){
            int seconds=c.save();c.rotate(now.get(Calendar.SECOND)*6);pen.setStrokeWidth(2);
            pen.setColor(tint);c.drawLine(0,15,0,-86,pen);c.restoreToCount(seconds);pen.setColor(ink);
        }
        c.rotate(m*6);pen.setColor(tint);pen.setStrokeWidth(5.5f);c.drawLine(0,10,0,-76,pen);
        pen.setStyle(Paint.Style.FILL);c.drawCircle(0,0,7,pen);c.restoreToCount(n);
    }
}
