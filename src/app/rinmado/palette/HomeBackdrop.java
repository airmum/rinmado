package app.rinmado.palette;

import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.ExecutorService;

/** Wallpaper belongs to this window only. Photo input is downsampled and kept in private storage. */
final class HomeBackdrop extends View {
    static final int PHOTO=881;
    static final String[] STYLES={"深緑","夜明け","藍","単色","端末の壁紙","写真を選ぶ"};
    private final SharedPreferences p;
    private final PaletteActivity a;
    private final ExecutorService worker;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int style,revision;
    private Bitmap photo;
    private final WallpaperManager wallpaper;
    private WallpaperColors systemColors;
    private boolean listening;
    private final WallpaperManager.OnColorsChangedListener colorsChanged=this::updateColors;
    private void updateColors(WallpaperColors colors,int which){
        if(listening&&(which&WallpaperManager.FLAG_SYSTEM)!=0){
            systemColors=colors;
            a.updateSystemBarIcons();
        }
    }
    HomeBackdrop(PaletteActivity a,SharedPreferences p,ExecutorService worker){
        super(a);this.p=p;this.a=a;this.worker=worker;
        wallpaper=WallpaperManager.getInstance(a);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        apply();
    }
    private File local(){return new File(a.getFilesDir(),"home-photo.jpg");}
    void apply(){
        style=p.getInt("wall",3);int load=++revision;
        a.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        if(style==5 && photo==null)worker.submit(()->{
            Bitmap b=BitmapFactory.decodeFile(local().getPath());
            post(()->{if(load==revision){photo=b;invalidate();a.updateSystemBarIcons();}});
        });
        invalidate();
    }
    boolean hasWallpaper(){return style!=3;}
    boolean isPhotographic(){return style==4||style==5;}
    void show(boolean visible){
        setVisibility(visible?VISIBLE:GONE);
        if(visible&&style==4)a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        else a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        boolean observe=visible&&style==4;
        if(observe==listening)return;
        listening=observe;
        if(!observe){wallpaper.removeOnColorsChangedListener(colorsChanged);return;}
        wallpaper.addOnColorsChangedListener(colorsChanged,a.ui);
        int requested=revision;
        worker.submit(()->{
            WallpaperColors colors;
            try{colors=wallpaper.getWallpaperColors(WallpaperManager.FLAG_SYSTEM);}
            catch(RuntimeException unavailable){return;}
            a.ui.post(()->{if(listening&&requested==revision)updateColors(colors,WallpaperManager.FLAG_SYSTEM);});
        });
    }
    void stop(){if(listening)wallpaper.removeOnColorsChangedListener(colorsChanged);listening=false;}
    @Override protected void onSizeChanged(int w,int h,int oldWidth,int oldHeight){
        super.onSizeChanged(w,h,oldWidth,oldHeight);
        a.updateSystemBarIcons();
    }
    private RectF photoBounds(float width,float height){
        float scale=Math.max(width/photo.getWidth(),height/photo.getHeight());
        float dw=photo.getWidth()*scale,dh=photo.getHeight()*scale;
        return new RectF((width-dw)/2,(height-dh)/2,(width+dw)/2,(height+dh)/2);
    }
    boolean darkStatusIcons(boolean light,int inset){
        if(style==4)return systemColors==null?light:
            (systemColors.getColorHints()&WallpaperColors.HINT_SUPPORTS_DARK_TEXT)!=0;
        if(style==5&&photo!=null&&getWidth()>0&&getHeight()>0){
            RectF bounds=photoBounds(getWidth(),getHeight());
            double luma=0;
            int py=Math.max(0,Math.min(photo.getHeight()-1,(int)((inset*.5f-bounds.top)/bounds.height()*photo.getHeight())));
            for(int n=0;n<12;n++){
                float x=(n+.5f)*getWidth()/12;
                int px=Math.max(0,Math.min(photo.getWidth()-1,(int)((x-bounds.left)/bounds.width()*photo.getWidth())));
                luma+=Color.luminance(photo.getPixel(px,py));
            }
            return luma/12>.21;
        }
        return style==5||style==3?light:!a.night();
    }
    void select(int id){
        if(id==5){
            try{a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true),PHOTO);}
            catch(RuntimeException e){a.say("画像の選択画面を開けません");}
        }else{
            p.edit().putInt("wall",id).apply();apply();a.homeOptionsScreen();
        }
    }
    void importPhoto(Uri uri){
        if(uri==null || !"content".equals(uri.getScheme()))return;
        worker.submit(()->{
            var out=new android.util.AtomicFile(local());
            FileOutputStream stream=null;
            try{
                Bitmap b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(a.getContentResolver(),uri),(d,info,src)->{
                    int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                    float ratio=Math.min(1f,2048f/Math.max(w,h));
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    d.setTargetSize(Math.max(1,(int)(w*ratio)),Math.max(1,(int)(h*ratio)));
                });
                stream=out.startWrite();
                if(!b.compress(Bitmap.CompressFormat.JPEG,92,stream))throw new IOException();
                out.finishWrite(stream);
                post(()->{if(a.isDestroyed())return;photo=b;p.edit().putInt("wall",5).apply();apply();a.homeOptionsScreen();});
            }catch(Exception e){if(stream!=null)out.failWrite(stream);post(()->a.say("画像を読み込めませんでした"));}
        });
    }
    void forget(){
        p.edit().putInt("wall",0).apply();photo=null;apply();worker.submit(()->new android.util.AtomicFile(local()).delete());
        a.homeOptionsScreen();
    }
    @Override protected void onDraw(Canvas c){
        float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
        boolean dark=a.night();
        if(style==4)return;
        if(style==5){
            if(photo==null)c.drawColor(a.bg);
            else{
                paint.setShader(null);paint.setFilterBitmap(true);paint.setAlpha(255);
                c.drawBitmap(photo,null,photoBounds(w,h),paint);
            }
            return;
        }
        if(style==3)c.drawColor(a.bg);
        else{
            int top=style==1?0xff865e50:style==2?0xff4a577c:0xff456359;
            int end=style==1?0xff422839:style==2?0xff172638:0xff0f3337;
            paint.setShader(new LinearGradient(0,0,w*.5f,h*.75f,top,end,Shader.TileMode.CLAMP));
            paint.setColor(Color.WHITE);c.drawRect(0,0,w,h,paint);
            float d=Math.min(w,h*.82f);
            c.save();c.rotate(-32,w/2,h*.32f);
            for(int i=0;i<3;i++){
                float cx=w*.5f+(i-1)*d*.26f;
                paint.setShader(new LinearGradient(cx-d*.36f,h*.02f,cx+d*.25f,h*.65f,0x32d0fff0,0x0a101624,Shader.TileMode.CLAMP));
                c.drawRoundRect(cx-d*.35f,h*.28f-d*.57f,cx+d*.35f,h*.28f+d*.57f,d*.34f,d*.34f,paint);
            }
            c.restore();if(!dark)c.drawColor(0xb6ffffff);
        }
        paint.setShader(null);
    }
}
