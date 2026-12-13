package com.example.reviewreminder;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

final class Notifications {
    private Notifications() {}
    static boolean enabled(Context context){
        if(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)return false;
        try{return (Boolean)NotificationManager.class.getMethod("areNotificationsEnabled").invoke(context.getSystemService(Context.NOTIFICATION_SERVICE));}
        catch(Exception ignored){return true;}
    }
    static boolean exactAllowed(Context context){
        if(!exactPermissionNeeded(context))return true;
        try{return (Boolean)AlarmManager.class.getMethod("canScheduleExactAlarms").invoke(context.getSystemService(Context.ALARM_SERVICE));}
        catch(Exception ignored){return false;}
    }
    static boolean exactPermissionNeeded(Context context){
        if(Build.VERSION.SDK_INT<31)return false;
        int target;
        try{target=context.getPackageManager().getApplicationInfo(context.getPackageName(),0).targetSdkVersion;}catch(Exception ignored){target=28;}
        return target>=31;
    }
    static boolean openNotifications(Activity activity){
        ensureChannel(activity);
        String pkg=activity.getPackageName();
        Intent intent=new Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                .putExtra("android.provider.extra.APP_PACKAGE",pkg)
                .putExtra("app_package",pkg)
                .putExtra("app_uid",activity.getApplicationInfo().uid);
        try{activity.startActivity(intent);return true;}
        catch(Exception ignored){return openAppDetails(activity);}
    }
    static boolean openExactAlarmSettings(Activity activity){
        Intent intent=new Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM").setData(Uri.parse("package:"+activity.getPackageName()));
        try{activity.startActivity(intent);return true;}
        catch(Exception ignored){return openAppDetails(activity);}
    }
    private static boolean openAppDetails(Activity activity){
        try{activity.startActivity(new Intent("android.settings.APPLICATION_DETAILS_SETTINGS").setData(Uri.parse("package:"+activity.getPackageName())));return true;}
        catch(Exception ignored){Notice.error(activity,"无法打开系统设置，请在系统设置中手动开启权限");return false;}
    }
    static String channel(Context context){return Store.prefs(context).getBoolean("reminderSound",true)?"reviews":"reviews_silent";}
    static void ensureChannel(Context context){
        if(Build.VERSION.SDK_INT<26)return;
        try{
            Class<?> channelType=Class.forName("android.app.NotificationChannel");
            NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
            Object audible=channelType.getConstructor(String.class,CharSequence.class,int.class).newInstance("reviews","复习提醒（有声）",3);
            Object silent=channelType.getConstructor(String.class,CharSequence.class,int.class).newInstance("reviews_silent","复习提醒（静音）",3);
            channelType.getMethod("setSound",Uri.class,Class.forName("android.media.AudioAttributes")).invoke(silent,null,null);
            channelType.getMethod("enableVibration",boolean.class).invoke(silent,false);
            NotificationManager.class.getMethod("createNotificationChannel",channelType).invoke(manager,audible);
            NotificationManager.class.getMethod("createNotificationChannel",channelType).invoke(manager,silent);
        }catch(Exception ignored){}
    }
}
