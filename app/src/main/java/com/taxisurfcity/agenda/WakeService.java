package com.taxisurfcity.agenda;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.provider.Settings;
import java.util.function.Consumer;

/** Opt-in microphone foreground service. Optional lock-screen listening; never starts from boot. */
public final class WakeService extends Service {
    static final String OPEN="com.taxisurfcity.agenda.WAKE_OPEN";
    private static final String STOP="com.taxisurfcity.agenda.WAKE_STOP";
    private static final String CHANNEL="wake_listening_v1", ALERT_CHANNEL="wake_detected_v1";
    private static final int LISTEN_ID=7101, ALERT_ID=7102, ERROR_ID=7105;
    private static boolean running,visible;
    private static String status="Escucha desactivada.";
    private static Consumer<String> observer;
    private static String pending;
    private static long pendingUntil;
    private WakeListener listener;
    private boolean finishing,receiverRegistered,pausedForLock;
    private NotificationManager notifications;
    private String name;
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            String action=i.getAction();
            if(Intent.ACTION_SCREEN_OFF.equals(action)){if(!listenLocked(WakeService.this))pauseForLock();return;}
            if(Intent.ACTION_USER_PRESENT.equals(action)||Intent.ACTION_SCREEN_ON.equals(action)){
                if(pausedForLock&&!locked()&&enabled(WakeService.this)&&!finishing)resumeListener();
            }
        }
    };
    private boolean locked(){
        PowerManager p=getSystemService(PowerManager.class);KeyguardManager k=getSystemService(KeyguardManager.class);
        return p==null||!p.isInteractive()||k==null||k.isKeyguardLocked();
    }
    static boolean enabled(Context c){return c.getSharedPreferences("agenda",MODE_PRIVATE).getBoolean("wake_persistent",false);}
    static void setEnabled(Context c,boolean value){c.getSharedPreferences("agenda",MODE_PRIVATE).edit().putBoolean("wake_persistent",value).putBoolean("wake_setup_seen",true).apply();}
    @android.annotation.SuppressLint("MissingPermission")
    private void pauseForLock(){
        if(finishing||pausedForLock)return;pausedForLock=true;
        WakeListener old=listener;listener=null;if(old!=null)old.stop("Escucha pausada.");
        pending=null;pendingUntil=0;
        state("Escucha pausada con pantalla bloqueada. Se reanudará al desbloquear.",true);
        if(notifications!=null)notifications.notify(LISTEN_ID,listeningNotification());
    }
    @android.annotation.SuppressLint("MissingPermission")
    private void resumeListener(){
        if(finishing||(locked()&&!listenLocked(this))||!enabled(this))return;
        if(listener!=null&&listener.active())return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!notificationsAvailable(this)){finish("Permisos de escucha no disponibles.");return;}
        pausedForLock=false;
        state("Preparando escucha local…",true);
        if(notifications!=null)notifications.notify(LISTEN_ID,listeningNotification());
        listener=new WakeListener(this,new WakeListener.Host(){
            public void state(String s,boolean active){if(finishing||pausedForLock)return;WakeService.state(s,active);if(!active){notifyStopped(s);finish(s);}}
            public void activated(String command){detected(command);}
        });
        listener.start(name);
    }
    static boolean active(){return running;}
    static String status(){return status;}
    static void observe(Consumer<String> o){observer=o;visible=o!=null;if(o!=null)o.accept(status);}
    private static void state(String s,boolean active){status=s;running=active;if(observer!=null)observer.accept(s);}
    static void stop(Context c){c.stopService(new Intent(c,WakeService.class));}
    static String consume(Context c){
        String value=SystemClock.elapsedRealtime()<=pendingUntil?pending:null;
        pending=null;pendingUntil=0;
        NotificationManager n=c.getSystemService(NotificationManager.class);if(n!=null)n.cancel(ALERT_ID);
        return value==null?"":value;
    }
    static boolean supported(Context c){return WakeListener.supported(c);}
    static boolean listenLocked(Context c){return c.getSharedPreferences("agenda",MODE_PRIVATE).getBoolean("wake_locked",false);}
    static boolean notificationsAvailable(Context c){
        NotificationManager n=c.getSystemService(NotificationManager.class);
        return n!=null&&n.areNotificationsEnabled()&&(Build.VERSION.SDK_INT<33||c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED);
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();notifications=getSystemService(NotificationManager.class);
        if(notifications!=null){
            NotificationChannel listening=new NotificationChannel(CHANNEL,"Escucha del asistente",NotificationManager.IMPORTANCE_LOW);
            listening.setDescription("Muestra cuándo TaxiReserva está usando el micrófono.");
            NotificationChannel detected=new NotificationChannel(ALERT_CHANNEL,"Activación del asistente",NotificationManager.IMPORTANCE_HIGH);
            detected.setDescription("Permite abrir el chat tras detectar la frase.");
            notifications.createNotificationChannel(listening);notifications.createNotificationChannel(detected);
        }
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||STOP.equals(i.getAction())){if(i!=null){setEnabled(this,false);pending=null;pendingUntil=0;}finish("Escucha desactivada.");return START_NOT_STICKY;}
        if(finishing)return START_NOT_STICKY;
        if(listener!=null&&listener.active())return START_NOT_STICKY;
        if(pausedForLock){if(!locked()||listenLocked(this))resumeListener();return START_NOT_STICKY;}
        if(!enabled(this)||!supported(this)||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!notificationsAvailable(this)){
            finish("Se requieren reconocimiento local, micrófono y notificaciones.");return START_NOT_STICKY;
        }
        if(notifications.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE||notifications.getNotificationChannel(ALERT_CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE){
            finish("Habilita los dos canales de notificación del asistente.");return START_NOT_STICKY;
        }
        notifications.cancel(ERROR_ID);
        name=WakePhrase.name(getSharedPreferences("agenda",MODE_PRIVATE).getString("assistant_name",WakePhrase.DEFAULT_NAME));
        try{
            if(Build.VERSION.SDK_INT>=29)startForeground(LISTEN_ID,listeningNotification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(LISTEN_ID,listeningNotification());
            IntentFilter screenEvents=new IntentFilter(Intent.ACTION_SCREEN_OFF);screenEvents.addAction(Intent.ACTION_SCREEN_ON);screenEvents.addAction(Intent.ACTION_USER_PRESENT);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,screenEvents,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenOff,screenEvents);
            receiverRegistered=true;
            PowerManager power=getSystemService(PowerManager.class);
            KeyguardManager keyguard=getSystemService(KeyguardManager.class);
            if(power==null||!power.isInteractive()||keyguard==null||keyguard.isKeyguardLocked()){finish("Desbloquea la pantalla para activar la escucha.");return START_NOT_STICKY;}
            resumeListener();
        }catch(Exception e){finish("Android impidió iniciar la escucha. Actívala desde TaxiReserva abierta.");}
        return START_NOT_STICKY;
    }
    private Intent openIntent(){return new Intent(this,MainActivity.class).setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);}
    private PendingIntent openPending(){return PendingIntent.getActivity(this,7103,openIntent(),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private Notification listeningNotification(){
        PendingIntent stop=PendingIntent.getService(this,7104,new Intent(this,WakeService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(name+(pausedForLock?" · Escucha pausada":" · Micrófono activo"))
            .setContentText(pausedForLock?"Se reanudará al desbloquear":"Di «Oye, "+name+"» · escucha local sin temporizador").setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(openPending())
            .addAction(new Notification.Action.Builder(null,"Abrir chat",openPending()).build())
            .addAction(new Notification.Action.Builder(null,"Detener",stop).build()).build();
    }
    @android.annotation.SuppressLint("MissingPermission")
    private void detected(String command){
        if(finishing)return;
        KeyguardManager keyguard=getSystemService(KeyguardManager.class);
        PowerManager power=getSystemService(PowerManager.class);
        if(keyguard==null||power==null){pauseForLock();return;}
        boolean lockedNow=keyguard.isKeyguardLocked()||!power.isInteractive();if(lockedNow&&!listenLocked(this)){pauseForLock();return;}
        pending=lockedNow?"":command;pendingUntil=SystemClock.elapsedRealtime()+120000L;
        boolean quick=!lockedNow&&getSharedPreferences("agenda",MODE_PRIVATE).getBoolean("wa_experiment",true)&&ClipboardCommand.matches(command);
        Intent quickIntent=new Intent(this,QuickClipboardActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("voice_confirmation",true).putExtra("restore_wake",true);
        PendingIntent target=quick?PendingIntent.getActivity(this,7110,quickIntent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE):openPending();
        if(notificationsAvailable(this)){
            Notification alert=new Notification.Builder(this,ALERT_CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle(name+" te está esperando").setContentText(lockedNow?"Desbloquea el teléfono y toca para conversar.":"Toca para conversar por voz.")
                .setContentIntent(target).setAutoCancel(true).setTimeoutAfter(120000L).setVisibility(Notification.VISIBILITY_PRIVATE).build();
            notifications.notify(ALERT_ID,alert);
        }
        boolean canOpen=!lockedNow&&(visible||(getSharedPreferences("agenda",MODE_PRIVATE).getBoolean("wake_auto_open",false)&&Settings.canDrawOverlays(this)));
        finish("Frase detectada. Abre el chat para continuar.");
        if(canOpen)try{startActivity(quick?quickIntent:openIntent());if(quick){pending=null;pendingUntil=0;if(notifications!=null)notifications.cancel(ALERT_ID);}}catch(Exception ignored){/* The notification is the fallback. */}
    }
    @android.annotation.SuppressLint("MissingPermission")
    private void notifyStopped(String message){
        if(visible||!notificationsAvailable(this)||notifications==null)return;
        notifications.notify(ERROR_ID,new Notification.Builder(this,ALERT_CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("TaxiReserva · Escucha detenida").setContentText(message)
            .setStyle(new Notification.BigTextStyle().bigText(message)).setAutoCancel(true).setContentIntent(openPending())
            .setVisibility(Notification.VISIBILITY_PRIVATE).build());
    }
    private void finish(String message){
        if(finishing)return;finishing=true;
        if(listener!=null){listener.stop(message);listener=null;}
        state(message,false);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onTaskRemoved(Intent root){super.onTaskRemoved(root);}
    @Override public void onDestroy(){
        finishing=true;if(listener!=null){listener.stop("Escucha desactivada.");listener=null;}
        if(receiverRegistered){try{unregisterReceiver(screenOff);}catch(Exception ignored){}receiverRegistered=false;}
        if(running)state("Escucha desactivada.",false);
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
