package app.rinmado.palette;

import android.app.NotificationManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.camera2.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;

final class QuickControls {
    static final int CAMERA=824;
    private final PaletteActivity a;
    private final CameraManager manager;
    private String rear;
    private Boolean on;
    private boolean listening,busy;
    private final CameraManager.TorchCallback callback=new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id,boolean enabled) {
            if(id.equals(rear)){on=enabled;busy=false;}
        }
        @Override public void onTorchModeUnavailable(String id) {
            if(id.equals(rear)){on=null;busy=false;}
        }
    };
    QuickControls(PaletteActivity a){this.a=a;manager=a.getSystemService(CameraManager.class);}
    void start(){
        if(listening || a.checkSelfPermission(android.Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return;
        try {
            for(String id:manager.getCameraIdList()){
                var c=manager.getCameraCharacteristics(id);
                if(Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))
                    && Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(c.get(CameraCharacteristics.LENS_FACING))){
                    rear=id;manager.registerTorchCallback(callback,new Handler(Looper.getMainLooper()));listening=true;break;
                }
            }
        } catch(Exception ignored){rear=null;}
    }
    void stop(){
        if(listening)try{manager.unregisterTorchCallback(callback);}catch(RuntimeException ignored){}
        rear=null;listening=false;busy=false;on=null;
    }
    void light(){
        if(!a.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)){
            a.say("この端末ではライトを利用できません");return;
        }
        if(a.checkSelfPermission(android.Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            a.dialog().setTitle("ライトを使う").setMessage("背面ライトの操作にカメラ権限を使います。撮影しません。許可した後、もう一度ライトを押してください。")
                .setPositiveButton("許可を確認",(d,i)->a.requestPermissions(new String[]{android.Manifest.permission.CAMERA},CAMERA))
                .setNegativeButton("キャンセル",null).show();return;
        }
        start();
        if(on==null || busy){a.say("カメラの使用中またはライトの状態を確認中です");return;}
        try {busy=true;manager.setTorchMode(rear,!on);}
        catch(Exception ignored){busy=false;a.say("ライトを操作できませんでした");}
    }
    void sound(){
        AudioManager audio=a.getSystemService(AudioManager.class);
        try {
            int mode=audio.getRingerMode();
            if(audio.isVolumeFixed() || mode==AudioManager.RINGER_MODE_SILENT
                || a.getSystemService(NotificationManager.class).getCurrentInterruptionFilter()!=NotificationManager.INTERRUPTION_FILTER_ALL
                || !a.getSystemService(VibratorManager.class).getDefaultVibrator().hasVibrator()){
                a.say("消音・通知制限中、またはバイブ非対応のため変更できません");return;
            }
            int next=mode==AudioManager.RINGER_MODE_NORMAL?AudioManager.RINGER_MODE_VIBRATE:AudioManager.RINGER_MODE_NORMAL;
            audio.setRingerMode(next);
            a.say(audio.getRingerMode()!=next?"端末の設定により変更できません":next==AudioManager.RINGER_MODE_NORMAL?"着信音　通常":"着信音　バイブ");
        }catch(RuntimeException ignored){a.say("音の設定を変更できませんでした");}
    }
    void volume(){
        if(!a.launch(new Intent(Settings.Panel.ACTION_VOLUME)))a.launch(new Intent(Settings.ACTION_SOUND_SETTINGS));
    }
}
