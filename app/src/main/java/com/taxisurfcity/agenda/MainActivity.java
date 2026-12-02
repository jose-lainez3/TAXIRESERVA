package com.taxisurfcity.agenda;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.CalendarContract;
import android.provider.CalendarContract.*;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

@android.annotation.SuppressLint("MissingPermission")
public class MainActivity extends Activity {
    private static final int GREEN=0xff1b382f, GOLD=0xffedc16b, BG=0xff10241f, INK=0xfff5f8f6, MUTED=0xffb8cec5, CARD=0xff243e35;
    private static final int PERMS=71, VOICE=72;
    private static final String PREFIX="Viaje | ";
    private final ZoneId zone=ZoneId.of("America/El_Salvador");
    private final DateTimeFormatter display=DateTimeFormatter.ofPattern("EEE d MMM · HH:mm",new Locale("es","SV"));
    private LinearLayout root, body, agenda, homeAgenda, tripAgenda, nav;
    private ScrollView scroll;
    private final LinearLayout[] pages=new LinearLayout[5];
    private final LinearLayout[] tabs=new LinearLayout[5];
    private final TextView[] tabLabels=new TextView[5];
    private final Symbol[] tabIcons=new Symbol[5];
    private TextView countToday, countPending, incomeToday;
    private int currentPage=0;
    private TextView status, startLabel, endLabel, syncState, destinationCalendar, homeCalendar, agendaCalendar;
    private Switch calendarScope;
    private boolean openSelectorAfterPermission=false;
    private String calendarLoadError="";
    private boolean allCalendars=true;
    private long lastSyncRequest=0;
    private EditText driver;
    private boolean departureConfirmed=true, observing=false;
    private final android.os.Handler calendarHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable reload=()->refreshAgenda();
    private final Runnable calendarTick=new Runnable(){public void run(){refreshAgenda();calendarHandler.postDelayed(this,30000);}};
    private final android.database.ContentObserver calendarObserver=new android.database.ContentObserver(calendarHandler){@Override public void onChange(boolean selfChange){calendarHandler.removeCallbacks(reload);calendarHandler.postDelayed(reload,400);}};
    private EditText origin,destination,passengers,price,notes,prompt,clientName,clientPhone;
    private LinearLayout whatsappCard;
    private TextView whatsappStatus;
    private boolean importingWhatsApp=false;
    private LocalDateTime start,end;
    private final ArrayList<Cal> choices=new ArrayList<>();
    private boolean busy=false;
    private long selected=-1;
    private SharedPreferences prefs;
    private UpdateManager updates;
    private GoogleCalendar google;
    private VoiceBookingDialog voiceChat;
    private VoiceSettings voiceSettings;
    private TextView wakeStatus,wakeHomeStatus,assistantLabel;
    private static final int WAKE_MIC=76;
    private boolean pendingWakePermission=false,wakeSetupShowing=false,launchChatPending=false;
    private final Runnable restoreWake=()->restoreWakeMode();
    private long lastWakeAttempt=0;
    private final Runnable wakeWatch=new Runnable(){public void run(){
        if(!googleForeground||isFinishing()||isDestroyed())return;
        if(WakeService.enabled(MainActivity.this)&&!WakeService.active()&&SystemClock.elapsedRealtime()-lastWakeAttempt>=15000L)restoreWakeMode();
        calendarHandler.postDelayed(this,15000L);
    }};
    private TextView centralStatus;
    private boolean googleBusy=false,googleForeground=false,googleReady=false,googleSaving=false;
    private long googleGeneration=0,googleReadAt=0;
    private String googleMessage="Sin consultar Google";
    private final ArrayList<Event> googleEvents=new ArrayList<>();
    private final Runnable googleTick=new Runnable(){public void run(){if(googleForeground&&google.enabled()){refreshGoogle(false);calendarHandler.postDelayed(this,10000);}}};
    private static class Cal { final long id; final String label,account,type; final boolean synced,primary; Cal(long id,String label,String account,String type,boolean synced,boolean primary){this.id=id;this.label=label;this.account=account;this.type=type;this.synced=synced;this.primary=primary;} public String toString(){return label;} }
    private static class Event { long id,begin,end,calendarId; String title,location,description,calendarName,googleLink,googleId; boolean allDay,conflict; }
    @Override public void onCreate(Bundle b){ super.onCreate(b); prefs=getSharedPreferences("agenda",MODE_PRIVATE); selected=prefs.getLong("calendar",-1); allCalendars=prefs.getBoolean("allCalendars",true); start=LocalDateTime.now(zone).plusHours(1).withMinute(0).withSecond(0).withNano(0);end=start.plusHours(1); updates=new UpdateManager(this); google=new GoogleCalendar(this); build(); if(b==null)handleVoiceShortcut(getIntent()); }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleVoiceShortcut(intent);}
    private void handleVoiceShortcut(Intent intent){
        if(intent==null)return;
        if(Intent.ACTION_SEND.equals(intent.getAction())&&"text/plain".equals(intent.getType())){
            CharSequence value=intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            intent.setAction(Intent.ACTION_MAIN);intent.removeExtra(Intent.EXTRA_TEXT);
            launchChatPending=true;calendarHandler.postDelayed(()->{launchChatPending=false;if(!isFinishing()&&!isDestroyed()&&googleForeground)importWhatsApp(value==null?"":value.toString());},400);return;
        }
        boolean wake=WakeService.OPEN.equals(intent.getAction());
        if(wake){String command=WakeService.consume(this);intent.setAction(Intent.ACTION_MAIN);launchChatPending=true;calendarHandler.postDelayed(()->{launchChatPending=false;if(!isFinishing()&&!isDestroyed()&&googleForeground)openVoiceChat(command);},450);return;}
        boolean shortcut="com.taxisurfcity.agenda.DICTATE".equals(intent.getAction());
        boolean launch=Intent.ACTION_MAIN.equals(intent.getAction())&&prefs.getBoolean("voice_on_launch",true)&&!WakeService.enabled(this)&&prefs.getBoolean("wake_setup_seen",false);
        if(shortcut||launch){intent.setAction(Intent.ACTION_MAIN);launchChatPending=true;calendarHandler.postDelayed(()->{launchChatPending=false;if(!isFinishing()&&!isDestroyed()&&googleForeground)openVoiceChat();},450);}
    }
    @Override protected void onDestroy(){googleForeground=false;calendarHandler.removeCallbacks(restoreWake);calendarHandler.removeCallbacks(wakeWatch);WakeService.observe(null);if(voiceChat!=null)voiceChat.close();if(voiceSettings!=null)voiceSettings.close();super.onDestroy();}
    private void openVoiceChat(){openVoiceChat("");}
    private void openVoiceChat(String initialRequest){
        if(voiceSettings!=null||importingWhatsApp)return;
        if(voiceChat!=null&&voiceChat.active()){voiceChat.rearm();return;}
        calendarHandler.removeCallbacks(restoreWake);WakeService.stop(this);
        voiceChat=new VoiceBookingDialog(this,new VoiceBookingDialog.Host(){public void submit(VoiceBookingDialog chat,VoiceBookingFlow flow){submitVoiceBooking(chat,flow);}public void query(VoiceBookingDialog chat,AgendaAssistant.Query q,String text){queryAssistant(chat,q,text);}public void clipboard(VoiceBookingDialog chat){if(!whatsappEnabled()){chat.queryResult("Activa las herramientas de WhatsApp en Ajustes.");return;}chat.close();calendarHandler.removeCallbacks(restoreWake);startActivity(new Intent(MainActivity.this,QuickClipboardActivity.class).putExtra("voice_confirmation",true).putExtra("restore_wake",WakeService.enabled(MainActivity.this)));}},assistantName(),initialRequest,()->{voiceChat=null;calendarHandler.removeCallbacks(restoreWake);calendarHandler.postDelayed(restoreWake,700);});
    }
    private void openVoiceSettings(){
        if(voiceSettings!=null||(voiceChat!=null&&voiceChat.active()))return;
        WakeService.stop(this);calendarHandler.removeCallbacks(restoreWake);
        voiceSettings=new VoiceSettings(this,()->{voiceSettings=null;calendarHandler.removeCallbacks(restoreWake);if(googleForeground&&!isDestroyed()&&!isFinishing())calendarHandler.postDelayed(restoreWake,700);});
    }
    private String assistantName(){return WakePhrase.name(prefs.getString("assistant_name",WakePhrase.DEFAULT_NAME));}
    private String wakeIdle(){return WakeService.enabled(this)?"Activación automática habilitada · esperando permisos o inicio.":"Escucha desactivada · activa el modo permanente una sola vez.";}
    private void updateWakeState(String s){if(wakeStatus!=null)wakeStatus.setText(s);if(wakeHomeStatus!=null)wakeHomeStatus.setText(s);}
    private void chooseAssistantName(){
        EditText name=field("Nombre del asistente",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setText(assistantName());name.setSingleLine(true);
        LinearLayout l=vertical();l.setPadding(dp(20),dp(8),dp(20),dp(8));add(l,text("Elige un nombre breve. También puedes conservar TaxiReserva por ahora.",14,INK,false));add(l,name);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Nombre del asistente").setView(l).setNegativeButton("Más tarde",null).setPositiveButton("Guardar",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            String raw=val(name);if(!WakePhrase.validName(raw)){name.setError("Usa entre 2 y 32 caracteres, letras, números y espacios.");return;}
            WakeService.stop(this);prefs.edit().putString("assistant_name",WakePhrase.name(raw)).apply();
            if(assistantLabel!=null)assistantLabel.setText("Frase de activación: Hey, "+assistantName());
            updateWakeState(wakeIdle());dialog.dismiss();toast("Nombre actualizado.");calendarHandler.postDelayed(restoreWake,700);
        }));dialog.show();
    }
    private void restoreWakeMode(){
        if(!googleForeground||isFinishing()||isDestroyed()||launchChatPending||pendingWakePermission||wakeSetupShowing||importingWhatsApp||voiceSettings!=null||(voiceChat!=null&&voiceChat.active()))return;
        if(!WakeService.supported(this))return;
        if(WakeService.enabled(this)){
            if(!WakeService.active())startWakeService();
        }else if(!prefs.getBoolean("wake_setup_seen",false))showWakeSetup();
    }
    private void restartWake(){
        if(voiceChat!=null&&voiceChat.active()){voiceChat.rearm();return;}
        if(!WakeService.enabled(this)){showWakeSetup();return;}
        WakeService.stop(this);calendarHandler.removeCallbacks(restoreWake);lastWakeAttempt=0;
        updateWakeState("Reiniciando el micrófono…");calendarHandler.postDelayed(restoreWake,1200);
    }
    private void toggleWake(){
        if(WakeService.enabled(this)){WakeService.setEnabled(this,false);WakeService.stop(this);updateWakeState("Activación automática desactivada.");return;}
        if(voiceChat!=null&&voiceChat.active()){toast("Cierra la conversación antes de activar la escucha.");return;}
        if(!WakeService.supported(this)){updateWakeState("Modelo local no disponible. Usa el chat normal.");return;}
        showWakeSetup();
    }
    private void showWakeSetup(){
        if(wakeSetupShowing||isFinishing())return;wakeSetupShowing=true;
        LinearLayout options=vertical();options.setPadding(dp(20),dp(8),dp(20),dp(8));
        add(options,text("Vosk escucha la frase «Oye, "+assistantName()+"» en el dispositivo, incluso desde otras apps, sin límite de 15 minutos. No guarda ni envía audio ambiental. Puede aumentar el consumo de batería. Siempre verás una notificación para detener la escucha.",14,INK,false));
        CheckBox locked=new CheckBox(this);locked.setText("Permitir escucha también con pantalla apagada o bloqueada");locked.setTextColor(INK);locked.setChecked(false);add(options,locked);
        add(options,text("Es opcional. Al detectar la frase con pantalla bloqueada, tendrás que desbloquear para conversar. No se muestran datos de agenda en la pantalla bloqueada.",12,MUTED,false));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Permiso de escucha continua").setView(options)
            .setNegativeButton("Ahora no",(d,w)->WakeService.setEnabled(this,false))
            .setPositiveButton("Autorizar escucha",(d,w)->{prefs.edit().putBoolean("wake_locked",locked.isChecked()).apply();WakeService.setEnabled(this,true);requestWakePermissions();}).create();
        dialog.setOnDismissListener(d->{wakeSetupShowing=false;prefs.edit().putBoolean("wake_setup_seen",true).apply();});
        dialog.show();
    }
    private void requestWakePermissions(){
        ArrayList<String> permissions=new ArrayList<>();
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.RECORD_AUDIO);
        if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!permissions.isEmpty()){pendingWakePermission=true;requestPermissions(permissions.toArray(new String[0]),WAKE_MIC);}
        else startWakeService();
    }
    private void startWakeService(){
        if(!WakeService.enabled(this)||WakeService.active()||!googleForeground||isFinishing()||isDestroyed()||voiceSettings!=null||launchChatPending||(voiceChat!=null&&voiceChat.active()))return;
        lastWakeAttempt=SystemClock.elapsedRealtime();
        if(!WakeService.notificationsAvailable(this)){updateWakeState("Habilita las notificaciones de TaxiReserva para utilizar la escucha.");return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){updateWakeState("Permiso de micrófono no concedido.");return;}
        try{startForegroundService(new Intent(this,WakeService.class));updateWakeState("Preparando escucha local…");}catch(Exception e){updateWakeState("Android no permitió iniciar el servicio.");}
    }
    private void configureLockedWake(){
        boolean current=WakeService.listenLocked(this);
        new AlertDialog.Builder(this).setTitle("Escucha con pantalla bloqueada")
            .setMessage(current?"¿Pausar el micrófono cuando bloquees la pantalla?":"¿Autorizar que el modelo local siga usando el micrófono aunque la pantalla esté apagada? Puede consumir batería. No guardamos ni enviamos audio ambiental; para conversar tendrás que desbloquear el teléfono.")
            .setNegativeButton("Cancelar",null).setPositiveButton(current?"Pausar al bloquear":"Autorizar",(d,w)->{
                prefs.edit().putBoolean("wake_locked",!current).apply();WakeService.stop(this);calendarHandler.postDelayed(restoreWake,900);
            }).show();
    }
    private void configureWakeAutoOpen(){
        if(prefs.getBoolean("wake_auto_open",false)&&android.provider.Settings.canDrawOverlays(this)){
            prefs.edit().putBoolean("wake_auto_open",false).apply();toast("Apertura automática desactivada. Usa la notificación.");return;
        }
        new AlertDialog.Builder(this).setTitle("Abrir asistente sobre otras apps")
            .setMessage("Permite que TaxiReserva abra el chat automáticamente al detectar tu frase. Android puede limitarlo según el teléfono. No se mostrarán ventanas sobre la pantalla bloqueada. Si no lo autorizas, toca la notificación para abrirlo.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Habilitar",(d,w)->{
                prefs.edit().putBoolean("wake_auto_open",true).apply();
                if(!android.provider.Settings.canDrawOverlays(this)){
                    try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}
                    catch(Exception e){toast("Busca Mostrar sobre otras aplicaciones en Ajustes de Android.");}
                }else toast("Apertura automática habilitada.");
            }).show();
    }
    private void queryAssistant(VoiceBookingDialog chat,AgendaAssistant.Query q,String question){
        if(q.kind==AgendaAssistant.Kind.GENERAL){generalQuestion(chat,question);return;}
        if(!google.enabled()||google.selected().isEmpty()){chat.queryResult("Conecta y selecciona un calendario de Google en Ajustes para consultar tus viajes.");return;}
        if(!q.calendar()){chat.queryResult("Indica una fecha y una hora para consultar.");return;}
        final String id=google.selected(),account=google.account(),name=google.name();final long gen=googleGeneration;
        google.run(false,access->{
            boolean identity=false,allowed=false;
            for(GoogleCalendar.Cal c:google.calendars(access)){if(c.primary&&c.id.equals(account))identity=true;if(c.id.equals(id)&&c.writable())allowed=true;}
            if(!identity||!allowed)throw new SecurityException("Google account changed");
            List<AgendaAssistant.Entry> result=new ArrayList<>();
            for(JSONObject j:google.events(access,id,q.start(),q.end())){
                if("cancelled".equals(j.optString("status")))continue;
                Event e=googleEvent(j,name);
                String p=match(e.description,"(?:pasajeros\\s*:\\s*(\\d+))");if(p.isEmpty())p=match(e.description,"(\\d+)\\s+pasajeros?");
                result.add(new AgendaAssistant.Entry(e.begin,e.end,e.title,e.description,e.location,fare(e),p,isTrip(e),e.allDay));
            }
            return result;
        },new GoogleCalendar.Done<List<AgendaAssistant.Entry>>(){
            public void ok(List<AgendaAssistant.Entry> entries){if(gen!=googleGeneration||!id.equals(google.selected())||!account.equals(google.account())){chat.queryResult("Cambió el calendario seleccionado. Vuelve a preguntar.");return;}chat.queryResult(AgendaAssistant.summarize(q,entries,LocalDateTime.now(zone)));}
            public void fail(String message){chat.queryResult("No pude consultar la agenda actual. "+message);}
        });
    }
    private static final String MANAGED_AI="https://taxireserva-ai.laineztaxi.workers.dev/v1/assistant";
    private void generalQuestion(VoiceBookingDialog chat,String question){
        final boolean alternate=prefs.getBoolean("ai_alternate",false);
        final String endpoint=alternate?prefs.getString("endpoint",""):MANAGED_AI,token=alternate?prefs.getString("token",""):"";
        if(alternate&&(endpoint.isEmpty()||token.isEmpty())){chat.queryResult("La conexión alternativa no está completa. Selecciona Gemini integrado en Ajustes.");return;}
        if(!alternate&&!google.enabled()){chat.queryResult("Gemini está integrado. Vincula tu cuenta de Google Calendar en Ajustes una sola vez para identificar tu cuenta y proteger el servicio.");return;}
        try{java.net.URI uri=new java.net.URI(endpoint);if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null)throw new Exception();}catch(Exception e){chat.queryResult("La dirección de la IA debe ser HTTPS válida.");return;}
        if(question.length()>2000){chat.queryResult("La pregunta es demasiado larga. Intenta resumirla.");return;}
        if(chat.cloudAllowed()){authorizeGeneral(chat,question,endpoint,token,alternate);return;}
        AlertDialog consent=new AlertDialog.Builder(this).setTitle("Autorizar IA externa")
            .setMessage("Se enviará tu consulta y hasta tres intercambios previos al servidor de IA. "+(alternate?"Se usará tu servidor alternativo.":"TaxiReserva verifica tu cuenta mediante la autorización de Google Calendar ya concedida; ese token no se envía a Gemini. El servidor solo consulta la identidad del calendario principal, no sus eventos.")+" No se envía audio ambiental ni se adjunta tu agenda. Evita datos personales innecesarios. Puedes autorizar solo esta pregunta o toda esta conversación.")
            .setNegativeButton("Cancelar",(x,y)->chat.queryResult("Consulta externa cancelada."))
            .setNeutralButton("Solo esta vez",(x,y)->authorizeGeneral(chat,question,endpoint,token,alternate))
            .setPositiveButton("Durante este chat",(x,y)->{chat.allowCloud();authorizeGeneral(chat,question,endpoint,token,alternate);}).create();
        consent.setOnCancelListener(x->chat.queryResult("Consulta externa cancelada."));consent.show();
    }
    private void authorizeGeneral(VoiceBookingDialog chat,String question,String endpoint,String token,boolean alternate){
        if(alternate){sendGeneralQuestion(chat,question,endpoint,token);return;}
        if(!chat.active())return;
        google.authorize(false,new GoogleCalendar.Done<String>(){
            public void ok(String access){if(chat.active())sendGeneralQuestion(chat,question,MANAGED_AI,access);}
            public void fail(String message){if(chat.active())chat.queryResult("No se pudo autorizar Gemini integrado. "+message+" Las reservas siguen disponibles.");}
        });
    }
    private void sendGeneralQuestion(VoiceBookingDialog chat,String question,String endpoint,String token){
        final org.json.JSONArray history=chat.cloudAllowed()?chat.cloudHistory():new org.json.JSONArray();
        new Thread(()->{
            HttpURLConnection c=null;
            try{
                c=(HttpURLConnection)new URL(endpoint).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(75000);c.setRequestMethod("POST");c.setDoOutput(true);
                c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");
                JSONObject req=new JSONObject().put("mode","chat").put("message",question).put("history",history).put("assistantName",chat.assistantName());
                try(OutputStream out=c.getOutputStream()){out.write(req.toString().getBytes(StandardCharsets.UTF_8));}
                int code=c.getResponseCode();
                InputStream stream=code==200?c.getInputStream():c.getErrorStream();
                if(stream==null)throw new IOException(aiError(code,""));
                StringBuilder raw=new StringBuilder();try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))){String line;while((line=reader.readLine())!=null){raw.append(line);if(raw.length()>24000)throw new IOException();}}
                if(code!=200){String reason="";try{reason=new JSONObject(raw.toString()).optString("code");}catch(Exception ignored){}if(code==401&&MANAGED_AI.equals(endpoint))runOnUiThread(()->google.resetToken());throw new IOException(aiError(code,reason));}
                JSONObject result=new JSONObject(raw.toString());if(!"answer".equals(result.optString("status"))||result.optString("answer").trim().isEmpty())throw new IOException("El servidor no devolvió una respuesta válida. Verifica que taxireserva-ai tenga el código actualizado.");
                String answer=result.optString("answer");
                runOnUiThread(()->chat.generalResult(question,answer));
            }catch(Exception e){String detail=e instanceof java.net.SocketTimeoutException?"El modelo tardó demasiado en responder.":e instanceof java.net.UnknownHostException?"No encontré el servidor de IA. Revisa la dirección y la conexión.":e instanceof IOException&&e.getMessage()!=null&&(e.getMessage().startsWith("HTTP ")||e.getMessage().startsWith("El servidor no devolvió"))?e.getMessage():"No pude comunicarme con el modelo. Comprueba internet y la URL de IA.";runOnUiThread(()->chat.queryResult(detail+" Las funciones de agenda siguen disponibles."));}
            finally{if(c!=null)c.disconnect();}
        },"Assistant-general-query").start();
    }
    private String aiError(int status,String code){
        if("ACCOUNT_QUOTA".equals(code))return "HTTP "+status+": alcanzaste el límite diario de consultas de tu cuenta.";
        if("SERVICE_QUOTA".equals(code))return "HTTP "+status+": se alcanzó el límite diario de TaxiReserva.";
        if("GOOGLE_AUTH".equals(code))return "HTTP "+status+": reconecta tu cuenta de Google Calendar y vuelve a intentar.";
        if("MANAGED_UNAVAILABLE".equals(code))return "HTTP "+status+": Gemini integrado todavía no está disponible en el servidor.";
        if("QUOTA".equals(code))return "HTTP "+status+": se agotó la cuota diaria del proveedor. No se realizarán más intentos automáticos.";
        if(status==401)return "HTTP 401: el token de TaxiReserva no coincide con APP_ACCESS_TOKEN en Cloudflare.";
        if(status==403)return "HTTP 403: el proveedor no autorizó este modelo o esta cuenta.";
        if(status==404||status==405)return "HTTP "+status+": revisa la URL de taxireserva-ai; no uses la del servidor de reservas ni /health.";
        if(status==429)return "HTTP 429: el proveedor limitó las solicitudes. Puede ser cuota o capacidad temporal.";
        if("MISSING_BINDING".equals(code))return "HTTP "+status+": falta la vinculación Workers AI llamada AI.";
        if("MISSING_TOKEN".equals(code))return "HTTP "+status+": falta el secreto APP_ACCESS_TOKEN en el Worker.";
        if(status==503)return "HTTP 503: el servidor o modelo no está disponible o está sin configurar.";
        return "HTTP "+status+": el modelo no respondió correctamente.";
    }
    private void submitVoiceBooking(VoiceBookingDialog chat,VoiceBookingFlow flow){
        if(!google.enabled()||centralEndpoint().isEmpty()){chat.finish("Conecta Google y el servidor central. No se guardó ninguna reserva.");return;}
        if(googleSaving||googleBusy){chat.retry("Hay una consulta de calendario en curso. Espera un momento y vuelve a confirmar.");return;}
        final long a=millis(flow.start()),b=millis(flow.end()),gen=googleGeneration;
        final String id=google.selected(),account=google.account(),central=centralEndpoint(),title=flow.title(),loc=flow.origin,desc=flow.description();
        if(a<=System.currentTimeMillis()){chat.conflict("La hora de salida ya pasó");return;}
        final String key="pending_google_"+UUID.nameUUIDFromBytes((account+"\n"+id+"\n"+a+"\n"+b+"\n"+title+"\n"+loc+"\n"+desc).getBytes(StandardCharsets.UTF_8));
        String eventId=prefs.getString(key,"");if(eventId.isEmpty()){eventId=UUID.randomUUID().toString().replace("-","");prefs.edit().putString(key,eventId).apply();}
        final String stable=eventId;googleSaving=true;
        google.run(false,access->{
            boolean identity=false,allowed=false;
            for(GoogleCalendar.Cal c:google.calendars(access)){if(c.primary&&c.id.equals(account))identity=true;if(c.id.equals(id)&&"owner".equals(c.role))allowed=true;}
            if(!identity||!allowed)throw new SecurityException("Google account changed");
            List<JSONObject> existing=google.events(access,id,a,b);existing.removeIf(e->stable.equals(e.optString("id")));String warning=googleConflicts(existing,a,b);if(!warning.isEmpty())throw new GoogleCalendar.BookingConflict(warning);
            return CentralBookings.reserve(central,access,id,stable,a,b,title,loc,desc);
        },new GoogleCalendar.Done<JSONObject>(){
            public void fail(String m){googleSaving=false;
                if(m.startsWith("BOOKING_CONFLICT:")){chat.conflict(m.substring("BOOKING_CONFLICT:".length()));refreshGoogle(false);return;}
                chat.retry("No se pudo confirmar la reserva. Comprueba la agenda antes de volver a intentarlo. "+m+" Puedes volver a confirmar los mismos datos o cerrar.");refreshGoogle(false);
            }
            public void ok(JSONObject j){googleSaving=false;prefs.edit().remove(key).apply();if(gen!=googleGeneration){chat.finish("La reserva fue confirmada, pero cambió la cuenta activa. Revisa Google Calendar.");return;}chat.finish("Reserva confirmada. "+conflictTitle(title)+". "+stamp(a)+" a "+stamp(b)+". Se ha guardado en Google Calendar. "+GoogleCalendar.reminderMessage(j));refreshGoogle(false);}
        });
    }
    @Override protected void onResume(){ super.onResume(); googleForeground=true;WakeService.observe(this::updateWakeState);calendarHandler.removeCallbacks(restoreWake);calendarHandler.postDelayed(restoreWake,1100);calendarHandler.removeCallbacks(wakeWatch);calendarHandler.postDelayed(wakeWatch,15000L);if(voiceChat!=null)voiceChat.resumed();if(status!=null&&hasPerms()&&!google.enabled()){loadCalendars();observeCalendar();requestCalendarSync(selectedCalendar(),false);} if(google.enabled()){refreshGoogle(false);calendarHandler.removeCallbacks(googleTick);calendarHandler.postDelayed(googleTick,10000);} if(updates!=null)updates.resume(); }
    @Override protected void onPause(){googleForeground=false;calendarHandler.removeCallbacks(restoreWake);calendarHandler.removeCallbacks(wakeWatch);WakeService.observe(null);if(voiceChat!=null)voiceChat.paused();calendarHandler.removeCallbacks(googleTick);if(updates!=null)updates.pause();calendarHandler.removeCallbacks(reload);calendarHandler.removeCallbacks(calendarTick);if(observing){getContentResolver().unregisterContentObserver(calendarObserver);observing=false;}super.onPause();}
    private void observeCalendar(){if(!hasPerms()||observing)return;try{getContentResolver().registerContentObserver(Events.CONTENT_URI,true,calendarObserver);getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI,true,calendarObserver);observing=true;}catch(Exception e){getContentResolver().unregisterContentObserver(calendarObserver);}calendarHandler.removeCallbacks(calendarTick);calendarHandler.postDelayed(calendarTick,30000);}
    private Cal selectedCalendar(){for(Cal c:choices)if(c.id==selected)return c;return null;}
    private boolean remote(Cal c){return c!=null&&c.synced&&c.account!=null&&!c.account.isEmpty()&&c.type!=null&&!c.type.isEmpty()&&!"LOCAL".equalsIgnoreCase(c.type);}
    private android.accounts.Account account(Cal c){return new android.accounts.Account(c.account,c.type);}
    private String syncInfo(Cal c){
        if(c==null)return "Selecciona un calendario.";
        if(!remote(c))return "Calendario local o no marcado para sincronización por el proveedor Android.";
        String provider="com.google".equals(c.type)?"Calendario de Google configurado para sincronizar.":"Calendario de cuenta configurado para sincronizar.";
        try{
            if(!ContentResolver.getMasterSyncAutomatically())return provider+"\nLa sincronización automática general de Android está desactivada.";
            int syncable=ContentResolver.getIsSyncable(account(c),CalendarContract.AUTHORITY);
            if(syncable<=0)return provider+"\nAndroid no permite confirmar el estado de sincronización de esta cuenta desde TaxiReserva. No implica que esté desactivada.";
            if(!ContentResolver.getSyncAutomatically(account(c),CalendarContract.AUTHORITY))return provider+"\nAndroid no confirma la sincronización automática de esta cuenta. Verifica el estado en Google Calendar.";
            return provider+"\nAndroid informa que la sincronización automática está habilitada. La llegada de eventos a Google no se verifica desde TaxiReserva.";
        }catch(Exception e){return provider+"\nNo se pudo consultar el estado de sincronización de Android. Puedes verificarlo en Google Calendar.";}
    }
    private boolean requestCalendarSync(Cal c,boolean manual){
        if(!remote(c))return false;
        if(!manual&&android.os.SystemClock.elapsedRealtime()-lastSyncRequest<60000&&lastSyncRequest!=0)return false;
        try{
            Bundle extras=new Bundle();
            if(manual){extras.putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL,true);extras.putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED,true);}
            ContentResolver.requestSync(account(c),CalendarContract.AUTHORITY,extras);
            lastSyncRequest=android.os.SystemClock.elapsedRealtime();
            return true;
        }catch(Exception e){return false;}
    }
    private void syncCalendar(){
        if(google.enabled()){refreshGoogle(true);return;}
        if(!hasPerms()){chooseCalendar();return;}
        loadCalendars();Cal c=selectedCalendar();
        if(c==null){chooseCalendar();return;}
        if(!remote(c)){new AlertDialog.Builder(this).setTitle("Conectar calendario de Google").setMessage("Selecciona un calendario de tu cuenta Google con sincronización activa. Los eventos locales anteriores se conservan, pero no se copian automáticamente.").setNegativeButton("Cerrar",null).setPositiveButton("Ajustes de cuenta",(d,w)->openSyncSettings()).show();return;}
        if(requestCalendarSync(c,true)){toast("Solicitud enviada a Android. Actualizando la agenda local; Google gestiona la sincronización.");calendarHandler.removeCallbacks(reload);calendarHandler.postDelayed(reload,2500);}
        else new AlertDialog.Builder(this).setTitle("No se pudo solicitar sincronización").setMessage("Comprueba que Calendar esté habilitado en la cuenta de Google del celular.").setNegativeButton("Cerrar",null).setPositiveButton("Abrir ajustes",(d,w)->openSyncSettings()).show();
    }
    private void openSyncSettings(){try{startActivity(new Intent(android.provider.Settings.ACTION_SYNC_SETTINGS));}catch(Exception e){try{startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));}catch(Exception ignored){toast("Abre Ajustes de Android > Cuentas.");}}}
    private void openPhoneCalendar(){try{Uri.Builder b=CalendarContract.CONTENT_URI.buildUpon().appendPath("time");ContentUris.appendId(b,System.currentTimeMillis());startActivity(new Intent(Intent.ACTION_VIEW,b.build()));}catch(Exception e){openUrl("https://calendar.google.com/calendar/");}}

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void add(LinearLayout parent,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(8);parent.addView(v,p);}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private Button button(String s,int color,int fg,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(fg);b.setBackground(bg(color,12));b.setMinHeight(dp(48));b.setPadding(dp(12),dp(8),dp(12),dp(8));b.setOnClickListener(v->action.run());return b;}
    private EditText field(String hint,int type){EditText e=new EditText(this);e.setHint(hint);e.setTextColor(INK);e.setHintTextColor(MUTED);e.setTextSize(16);e.setInputType(type);e.setBackground(bg(BG,10));e.setPadding(dp(12),dp(12),dp(12),dp(12));return e;}
    private LinearLayout card(String title){LinearLayout c=vertical();c.setBackground(bg(GREEN,16));c.setPadding(dp(16),dp(16),dp(16),dp(10));add(c,text(title,19,INK,true));add(body,c);return c;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(android.view.Gravity.CENTER_VERTICAL);return l;}
    private void weight(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(0,-2,1f));}
    private void center(TextView t){t.setGravity(android.view.Gravity.CENTER);}
    private void space(LinearLayout p,int height){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(height)));}
    private Symbol symbol(String type,int color,int size){Symbol v=new Symbol(type,color);v.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;}
    private void labelLink(LinearLayout row,String label,Runnable action){TextView t=text(label,14,GOLD,true);t.setGravity(android.view.Gravity.CENTER_VERTICAL|android.view.Gravity.END);t.setMinHeight(dp(44));t.setPadding(dp(6),0,0,0);t.setOnClickListener(v->action.run());row.addView(t);}
    private void metric(LinearLayout row,TextView number,String title){LinearLayout col=vertical();col.setPadding(dp(4),0,dp(4),0);add(col,number);add(col,text(title,13,MUTED,false));weight(row,col);}
    private void build(){
        root=vertical();root.setBackgroundColor(BG);root.setFocusableInTouchMode(true);setContentView(root);
        LinearLayout header=horizontal();header.setPadding(dp(16),dp(12),dp(16),dp(8));header.addView(symbol("car",GOLD,25));
        LinearLayout brand=vertical();brand.setPadding(dp(10),0,0,0);brand.addView(text("Taxi Surf City",19,INK,true));brand.addView(text("Asistente de reservas",13,MUTED,false));weight(header,brand);
        LinearLayout bell=horizontal();bell.setGravity(android.view.Gravity.CENTER);bell.setMinimumWidth(dp(48));bell.setMinimumHeight(dp(48));bell.addView(symbol("bell",INK,22));bell.setContentDescription("Ver próximos viajes y recordatorios");bell.setOnClickListener(v->showPage(1));header.addView(bell);root.addView(header);
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout stack=vertical();stack.setPadding(dp(13),dp(3),dp(13),dp(12));scroll.addView(stack);
        for(int i=0;i<pages.length;i++){pages[i]=vertical();stack.addView(pages[i],new LinearLayout.LayoutParams(-1,-2));}
        body=pages[0];
        homeCalendar=calendarShortcut("Calendario seleccionado");
        LinearLayout summary=vertical();summary.setBackground(bg(GREEN,18));summary.setPadding(dp(13),dp(12),dp(13),dp(10));add(summary,text("Resumen de hoy",14,MUTED,false));LinearLayout metrics=horizontal();metrics.setGravity(android.view.Gravity.TOP);
        countToday=text("—",25,INK,true);countPending=text("—",25,GOLD,true);incomeToday=text("—",25,INK,true);
        metric(metrics,countToday,"Viajes");metric(metrics,countPending,"Pendientes");metric(metrics,incomeToday,"Ingresos previstos");add(summary,metrics);add(body,summary);
        LinearLayout hero=vertical();hero.setGravity(android.view.Gravity.CENTER_HORIZONTAL);hero.setBackground(bg(CARD,18));hero.setPadding(dp(13),dp(16),dp(13),dp(12));hero.addView(symbol("gemini",GOLD,78));space(hero,8);
        TextView title=text("Asistente Gemini",17,INK,true);center(title);add(hero,title);TextView subtitle=text("¿Qué viaje quieres agendar?",14,MUTED,false);center(subtitle);add(hero,subtitle);
        LinearLayout speak=horizontal();speak.setGravity(android.view.Gravity.CENTER);speak.setBackground(bg(GOLD,28));speak.setMinimumHeight(dp(52));speak.addView(symbol("mic",BG,20));TextView speakText=text("Hablar con el asistente",16,BG,true);speakText.setPadding(dp(8),0,0,0);speak.addView(speakText);speak.setContentDescription("Hablar con el asistente de reservas");speak.setOnClickListener(v->openVoiceChat());add(hero,speak);wakeHomeStatus=text(wakeIdle(),12,MUTED,false);add(hero,wakeHomeStatus);add(hero,button("Activar / desactivar asistente permanente",BG,INK,this::toggleWake));add(hero,button("Reiniciar escucha de voz",BG,INK,this::restartWake));add(hero,button("Abrir Gemini del celular",BG,INK,this::openAssistant));add(body,hero);
        LinearLayout commercial=card("WhatsApp Business · Experimental");add(commercial,text("Importa una solicitud o prepara un mensaje al cliente. Sin acceso automático a los chats.",13,MUTED,false));add(commercial,button("Importar solicitud de WhatsApp",GOLD,BG,()->importWhatsApp("")));add(commercial,button("Reserva rápida · mensaje copiado",BG,INK,()->startActivity(new Intent(this,QuickClipboardActivity.class))));add(commercial,button("Clientes y WhatsApp",BG,INK,this::showClients));
        LinearLayout upcomingHeader=horizontal();TextView upcomingTitle=text("Próximos viajes",17,INK,true);weight(upcomingHeader,upcomingTitle);labelLink(upcomingHeader,"Ver agenda",()->showPage(1));add(body,upcomingHeader);homeAgenda=vertical();add(body,homeAgenda);
        body=pages[1];add(body,text("Agenda",24,INK,true));add(body,text("Eventos de los próximos 30 días. Puedes mostrar todos los calendarios visibles o solo el seleccionado.",14,MUTED,false));agendaCalendar=calendarShortcut("Calendario seleccionado");calendarScope=new Switch(this);calendarScope.setText("Mostrar todos los calendarios visibles");calendarScope.setTextColor(INK);calendarScope.setChecked(allCalendars);calendarScope.setOnCheckedChangeListener((v,checked)->{allCalendars=checked;prefs.edit().putBoolean("allCalendars",checked).apply();calendarStatus();refreshAgenda();});add(body,calendarScope);add(body,button("Sincronizar calendario",GOLD,BG,this::syncCalendar));add(body,button("Abrir calendario del celular",GREEN,INK,this::openPhoneCalendar));syncState=text("Sin lectura reciente",12,MUTED,false);add(body,syncState);agenda=vertical();add(body,agenda);
        body=pages[2];add(body,text("Asistente Gemini",24,INK,true));
        LinearLayout ai=card("Asistente de TaxiReserva");add(ai,text("Consulta tus viajes, disponibilidad, tarifas y pasajeros, o reserva hablando. Gemini integrado responde preguntas generales con tu cuenta de Google vinculada.",14,INK,false));add(ai,button("Chat de voz TaxiReserva",GOLD,BG,this::openVoiceChat));add(ai,button("Abrir asistente del celular",GREEN,Color.WHITE,this::openAssistant));add(ai,button("Copiar instrucción de reserva sin conflictos",BG,INK,()->copy("@Google Calendar Antes de crear cualquier reserva consulta el calendario de reservas que te indique, en zona horaria America/El_Salvador, durante todo el intervalo solicitado. Si ya hay un evento no cancelado que coincide total o parcialmente con ese intervalo, incluyendo eventos de todo el día, NO crees ningún evento. Indica que ya existe una reserva o evento, su fecha y horario, y pide otra hora. Si no puedes consultar el calendario, tampoco crees el evento. Si está libre, confirma conmigo antes de crear un evento con título Viaje | origen → destino, ubicación de salida, pasajeros y tarifa. No dupliques eventos. Ejemplo: mañana de 8:00 a 9:00 a. m., El Tunco al aeropuerto, 2 pasajeros, $35.")));add(ai,text("La validación es obligatoria al guardar en TaxiReserva. El asistente externo puede crear eventos sin respetar esta instrucción; revisa los conflictos en Agenda.",12,MUTED,false));prompt=field("Ej.: mañana a las 8 desde El Tunco al aeropuerto, 2 pasajeros, $35",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);add(ai,prompt);add(ai,button("Dictar viaje",GOLD,BG,this::voice));add(ai,button("Preparar reserva sin API",GREEN,INK,()->localDraft(val(prompt))));add(ai,text("Las consultas de agenda y las reservas no requieren Gemini. Para conocimiento general usa Gemini integrado, sin introducir claves.",12,MUTED,false));
        body=pages[3];add(body,text("Viajes",24,INK,true));
        LinearLayout form=card("Nuevo viaje");destinationCalendar=text("Calendario de destino: sin conectar",13,MUTED,false);add(form,destinationCalendar);add(form,button("Cambiar calendario de destino",BG,INK,this::chooseCalendar));origin=field("Origen",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);destination=field("Destino",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);passengers=field("Pasajeros",InputType.TYPE_CLASS_NUMBER);price=field("Tarifa USD (opcional)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);driver=field("Conductor asignado (opcional)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);notes=field("Cliente / observaciones (opcional)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);for(EditText e:new EditText[]{origin,destination,passengers,price,driver,notes})add(form,e);whatsappCard=vertical();add(whatsappCard,text("Cliente · WhatsApp experimental",15,GOLD,true));clientName=field("Nombre del cliente (opcional)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);clientPhone=field("WhatsApp con código de país (+503…)",InputType.TYPE_CLASS_PHONE);add(whatsappCard,clientName);add(whatsappCard,clientPhone);add(whatsappCard,text("Contacto guardado solo en este dispositivo, al confirmar el viaje.",12,MUTED,false));add(whatsappCard,button("Elegir cliente guardado",BG,INK,this::chooseClient));add(form,whatsappCard);startLabel=text("",16,INK,true);endLabel=text("",16,INK,true);add(form,startLabel);add(form,button("Cambiar fecha y hora de salida",BG,INK,()->pick(true)));add(form,endLabel);add(form,button("Cambiar fecha y hora de fin",BG,INK,()->pick(false)));updateTimes();add(form,button("Revisar y guardar viaje",GOLD,BG,this::review));
        add(body,text("Viajes programados",19,INK,true));tripAgenda=vertical();add(body,tripAgenda);
        body=pages[4];add(body,text("Ajustes",24,INK,true));LinearLayout experiment=card("Integración WhatsApp experimental");Switch wa=new Switch(this);wa.setText("Habilitar herramientas de WhatsApp");wa.setTextColor(INK);wa.setChecked(whatsappEnabled());wa.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("wa_experiment",on).apply();whatsappCard.setVisibility(on?View.VISIBLE:View.GONE);if(!on)clearClient();});add(experiment,wa);add(experiment,button("Agregar JARVIS al centro de control",BG,INK,this::addQuickTile));add(experiment,text("Desactívala para ocultar los datos del cliente en reservas y detener la importación. Puedes borrar los contactos locales desde Clientes.",12,MUTED,false));whatsappCard.setVisibility(whatsappEnabled()?View.VISIBLE:View.GONE);
        LinearLayout direct=card("Google Calendar directo");add(direct,text("Consulta y guarda en Google sin depender de Xiaomi.",14,MUTED,false));add(direct,button("Conectar con Google",GOLD,BG,this::connectGoogle));add(direct,button("Usar calendario del celular",BG,INK,this::disconnectGoogle));add(direct,button("Configurar servidor central",GOLD,BG,this::centralSettings));centralStatus=text("Modo central: "+(centralEndpoint().isEmpty()?"sin configurar":"habilitado; no guarda directamente"),12,MUTED,false);add(direct,centralStatus);Switch voiceLaunch=new Switch(this);voiceLaunch.setText("Abrir chat de voz al iniciar");voiceLaunch.setTextColor(INK);voiceLaunch.setChecked(prefs.getBoolean("voice_on_launch",true));voiceLaunch.setOnCheckedChangeListener((v,c)->prefs.edit().putBoolean("voice_on_launch",c).apply());add(direct,voiceLaunch);
        LinearLayout identityCard=card("Identidad y activación por voz");
        assistantLabel=text("Frase de activación: Hey, "+assistantName(),15,GOLD,true);add(identityCard,assistantLabel);
        add(identityCard,button("Cambiar nombre del asistente",BG,INK,this::chooseAssistantName));
        add(identityCard,button("Cambiar voz del asistente",GOLD,BG,this::openVoiceSettings));
        wakeStatus=text(wakeIdle(),13,MUTED,false);add(identityCard,wakeStatus);
        add(identityCard,button("Activar / desactivar escucha permanente",GOLD,BG,this::toggleWake));
        add(identityCard,button("Configurar apertura automática sobre otras apps",BG,INK,this::configureWakeAutoOpen));
        add(identityCard,button("Permiso de escucha con pantalla bloqueada",BG,INK,this::configureLockedWake));
        add(identityCard,text("Modelo Vosk en español, sin temporizador. La escucha de pantalla bloqueada es opcional. Android puede detener el servicio por batería, reinicio o falta de permisos.",12,MUTED,false));
        LinearLayout connection=card("Calendario seleccionado");status=text("Selecciona el calendario donde guardarás las reservas.",14,INK,false);add(connection,status);
        add(connection,button("Seleccionar / cambiar calendario",GOLD,BG,this::chooseCalendar));
        add(connection,button("Sincronizar cuenta seleccionada",BG,INK,this::syncCalendar));add(connection,button("Ajustes de sincronización de Android",BG,INK,this::openSyncSettings));add(connection,button("Abrir Google Calendar",BG,INK,()->openUrl("https://calendar.google.com/calendar/")));
        LinearLayout preferences=card("Aplicación");add(preferences,button("Gemini integrado · conexión de IA",BG,INK,this::settings));add(preferences,button("Ver versiones en GitHub",BG,INK,()->openUrl("https://github.com/jose-lainez3/TAXIRESERVA-UPDATES/releases"))); LinearLayout updateCard=card("Actualizaciones automáticas"); TextView updateState=text("",14,MUTED,false);add(updateCard,updateState);updates.bind(updateState);add(updateCard,button("Buscar actualización",GOLD,BG,()->updates.check(true)));Switch automaticUpdates=new Switch(this);automaticUpdates.setText("Buscar y descargar automáticamente");automaticUpdates.setTextColor(INK);automaticUpdates.setChecked(updates.isAutomatic());automaticUpdates.setOnCheckedChangeListener((v,enabled)->updates.setAutomatic(enabled));add(updateCard,automaticUpdates);add(preferences,text("TaxiReserva · "+versionName(),13,MUTED,false));
        View rule=new View(this);rule.setBackgroundColor(0xff365046);LinearLayout.LayoutParams ruleParams=new LinearLayout.LayoutParams(-1,dp(1));ruleParams.setMargins(dp(13),0,dp(13),0);root.addView(rule,ruleParams);
        nav=horizontal();nav.setGravity(android.view.Gravity.CENTER_VERTICAL);nav.setPadding(dp(5),dp(5),dp(5),dp(7));nav.setBackgroundColor(BG);
        String[] labels={"Inicio","Agenda","IA","Viajes","Ajustes"};String[] icons={"home","calendar","spark","car","settings"};
        for(int i=0;i<5;i++){final int target=i;LinearLayout tab=vertical();tab.setGravity(android.view.Gravity.CENTER);tab.setMinimumHeight(dp(56));tabs[i]=tab;tabIcons[i]=symbol(icons[i],MUTED,23);tab.addView(tabIcons[i]);TextView label=text(labels[i],12,MUTED,false);center(label);label.setPadding(0,dp(4),0,0);tabLabels[i]=label;tab.addView(label);tab.setContentDescription(labels[i]);tab.setOnClickListener(v->showPage(target));weight(nav,tab);}
        root.addView(nav);calendarStatus();showPage(0);refreshAgenda();
    }
    private TextView calendarShortcut(String label){
        LinearLayout item=horizontal();item.setBackground(bg(GREEN,14));item.setPadding(dp(12),dp(10),dp(12),dp(10));item.addView(symbol("calendar",GOLD,24));
        LinearLayout details=vertical();details.setPadding(dp(10),0,dp(8),0);details.addView(text(label,12,MUTED,false));
        TextView name=text("Seleccionar calendario",15,INK,true);details.addView(name);weight(item,details);
        TextView arrow=text("Cambiar ›",13,GOLD,true);item.addView(arrow);item.setMinimumHeight(dp(64));item.setContentDescription("Seleccionar o cambiar calendario de reservas");item.setOnClickListener(v->chooseCalendar());add(body,item);return name;
    }
    private String versionName(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "";}}
    private void showPage(int page){currentPage=page;for(int i=0;i<pages.length;i++){boolean active=i==page;pages[i].setVisibility(active?View.VISIBLE:View.GONE);tabLabels[i].setTextColor(active?GOLD:MUTED);tabIcons[i].tint=active?GOLD:MUTED;tabIcons[i].invalidate();tabs[i].setSelected(active);}scroll.scrollTo(0,0);if(page==0||page==1||page==3)refreshAgenda();}
    private final class Symbol extends View {
        final String type;int tint;final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Symbol(String type,int tint){super(MainActivity.this);this.type=type;this.tint=tint;}
        private void line(android.graphics.Canvas c,float... points){android.graphics.Path q=new android.graphics.Path();q.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)q.lineTo(points[i],points[i+1]);c.drawPath(q,p);}
        private void star(android.graphics.Canvas c,int color){p.setColor(color);p.setStyle(android.graphics.Paint.Style.FILL);android.graphics.Path q=new android.graphics.Path();q.moveTo(12,2);q.quadTo(14,10,22,12);q.quadTo(14,14,12,22);q.quadTo(10,14,2,12);q.quadTo(10,10,12,2);c.drawPath(q,p);}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float scale=Math.min(getWidth(),getHeight())/24f;c.save();c.translate((getWidth()-24*scale)/2,(getHeight()-24*scale)/2);c.scale(scale,scale);p.setColor(tint);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1.5f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            switch(type){
            case "home":line(c,3,10,12,3,21,10,19,10,19,21,14,21,14,14,10,14,10,21,5,21,5,10);break;
            case "calendar":c.drawRoundRect(4,5,20,21,2,2,p);line(c,8,3,8,7);line(c,16,3,16,7);line(c,4,10,20,10);for(int x=8;x<=16;x+=4)for(int y=13;y<=17;y+=4)c.drawPoint(x,y,p);break;
            case "car":c.drawRoundRect(3,10,21,18,2,2,p);line(c,5,10,7,5,17,5,19,10);line(c,5,18,5,21);line(c,19,18,19,21);line(c,6,14,8,14);line(c,16,14,18,14);break;
            case "bell":line(c,4,18,6,15,6,9);c.drawArc(6,3,18,15,180,180,false,p);line(c,18,9,18,15,20,18,4,18);c.drawArc(9,17,15,22,0,180,false,p);break;
            case "mic":c.drawRoundRect(9,3,15,14,3,3,p);c.drawArc(6,6,18,18,0,180,false,p);line(c,6,10,6,12);line(c,18,10,18,12);line(c,12,18,12,22);line(c,9,22,15,22);break;
            case "settings":c.drawCircle(12,12,3,p);android.graphics.Path gear=new android.graphics.Path();for(int i=0;i<32;i++){double a=i*Math.PI/16;float r=(i%4==0||i%4==3)?8:10;float x=12+(float)Math.cos(a)*r,y=12+(float)Math.sin(a)*r;if(i==0)gear.moveTo(x,y);else gear.lineTo(x,y);}gear.close();c.drawPath(gear,p);break;
            case "gemini":p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(0xff2d4848);c.drawCircle(12,12,11,p);p.setColor(0xff39596b);c.drawCircle(12,12,8.5f,p);c.save();c.translate(2,2);c.scale(.8333f,.8333f);p.setShader(new android.graphics.LinearGradient(2,2,22,22,new int[]{0xffc4b5ff,0xff7999ff,0xff4b8be8},null,android.graphics.Shader.TileMode.CLAMP));android.graphics.Path star=new android.graphics.Path();star.moveTo(12,2);star.quadTo(14,10,22,12);star.quadTo(14,14,12,22);star.quadTo(10,14,2,12);star.quadTo(10,10,12,2);c.drawPath(star,p);p.setShader(null);c.restore();break;
            default:star(c,tint);break;
            }c.restore();}
    }
    private boolean hasPerms(){return checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.WRITE_CALENDAR)==PackageManager.PERMISSION_GRANTED;}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){
        super.onRequestPermissionsResult(r,p,g);
        if(r==WAKE_MIC){boolean wanted=pendingWakePermission;pendingWakePermission=false;if(wanted){boolean granted=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED&&WakeService.notificationsAvailable(this);if(granted)calendarHandler.postDelayed(this::startWakeService,500);else {WakeService.setEnabled(this,false);updateWakeState("Permisos no concedidos. Activa el modo nuevamente si deseas usarlo.");}}return;}
        if(r==VoiceBookingDialog.MICROPHONE_PERMISSION){if(voiceChat!=null)voiceChat.permissionResult(g);return;}
        if(r!=PERMS)return;
        boolean open=openSelectorAfterPermission;openSelectorAfterPermission=false;
        if(hasPerms()){loadCalendars();observeCalendar();if(open)showCalendarSelector();}
        else {calendarStatus();refreshAgenda();new AlertDialog.Builder(this).setTitle("Permiso de calendario").setMessage("TaxiReserva necesita permiso para leer y guardar eventos. Puedes habilitarlo desde los permisos de esta aplicación.").setNegativeButton("Cerrar",null).setPositiveButton("Abrir permisos",(d,w)->{try{startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}}).show();}
    }
    private void loadCalendars(){
        if(!hasPerms()){choices.clear();calendarStatus();refreshAgenda();return;}
        choices.clear();calendarLoadError="";
        try(Cursor c=getContentResolver().query(Calendars.CONTENT_URI,new String[]{Calendars._ID,Calendars.CALENDAR_DISPLAY_NAME,Calendars.ACCOUNT_NAME,Calendars.ACCOUNT_TYPE,Calendars.SYNC_EVENTS,Calendars.IS_PRIMARY,Calendars.VISIBLE},Calendars.CALENDAR_ACCESS_LEVEL+">=?",new String[]{String.valueOf(Calendars.CAL_ACCESS_CONTRIBUTOR)},Calendars.CALENDAR_DISPLAY_NAME)){
            if(c==null)throw new IllegalStateException("Proveedor no disponible");
            while(c.moveToNext())choices.add(new Cal(c.getLong(0),c.getString(1)+" · "+c.getString(2)+(c.getInt(4)==0?" (sin sincronizar)":"")+(c.getInt(6)==0?" (oculto)":""),c.getString(2),c.getString(3),c.getInt(4)!=0,c.getInt(5)!=0));
            // Google calendars first; preserve the previously chosen calendar, never switch it silently.
            choices.sort(Comparator.comparingInt((Cal cal)->"com.google".equals(cal.type)?(cal.synced?(cal.primary?0:1):2):3).thenComparing(cal->cal.label,String.CASE_INSENSITIVE_ORDER));
        }catch(Exception e){choices.clear();calendarLoadError="No se pudieron consultar los calendarios de Android.";}
        calendarStatus();refreshAgenda();
    }
    private void chooseCalendar(){
        if(google.enabled()){connectGoogle();return;}
        if(!hasPerms()){openSelectorAfterPermission=true;requestPermissions(new String[]{Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR},PERMS);return;}
        loadCalendars();showCalendarSelector();
    }
    private String calendarKind(Cal c){
        if("com.google".equals(c.type))return c.synced?"Google Calendar · configurado para sincronizar":"Google Calendar · no marcado para sincronizar";
        if(!remote(c))return "Local / no sincronizado · puede ser Xiaomi";
        return "Otra cuenta · "+c.type;
    }
    private void showCalendarSelector(){
        if(choices.isEmpty()){
            new AlertDialog.Builder(this).setTitle("No hay calendarios editables").setMessage((calendarLoadError.isEmpty()?"Añade una cuenta Google al celular y habilita Calendario en Cuentas y sincronización.":calendarLoadError)+"\nLuego vuelve a seleccionar tu calendario.").setNegativeButton("Cerrar",null).setPositiveButton("Ajustes de Android",(d,w)->openSyncSettings()).show();return;
        }
        final ArrayList<Cal> options=new ArrayList<>(choices);final String[] labels=new String[options.size()];int current=-1;
        for(int i=0;i<options.size();i++){Cal c=options.get(i);labels[i]=c.label+"\n"+calendarKind(c);if(c.id==selected)current=i;}
        final int[] picked={current};
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Seleccionar calendario de reservas").setSingleChoiceItems(labels,current,(d,w)->{picked[0]=w;((AlertDialog)d).getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);}).setNegativeButton("Cancelar",null).setNeutralButton("Cuentas",(d,w)->openSyncSettings()).setPositiveButton("Usar calendario",(d,w)->{if(picked[0]<0)return;Cal chosen=options.get(picked[0]);if(!"com.google".equals(chosen.type)||!chosen.synced){new AlertDialog.Builder(this).setTitle("¿Usar este calendario?").setMessage(chosen.label+"\n"+calendarKind(chosen)+"\nLos eventos pueden no aparecer en Google Calendar o Gemini. No se moverán reservas anteriores.").setNegativeButton("Volver",(x,y)->chooseCalendar()).setPositiveButton("Usar de todas formas",(x,y)->applyCalendar(chosen)).show();}else applyCalendar(chosen);}).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(current>=0);
    }
    private void applyCalendar(Cal chosen){
        loadCalendars();Cal actual=null;for(Cal c:choices)if(c.id==chosen.id){actual=c;break;}
        if(actual==null){toast("Ese calendario ya no está disponible.");return;}
        selected=actual.id;allCalendars=false;prefs.edit().putLong("calendar",selected).putBoolean("allCalendars",false).apply();
        if(calendarScope!=null)calendarScope.setChecked(false);
        calendarStatus();refreshAgenda();boolean requested=requestCalendarSync(actual,true);
        toast("Calendario seleccionado: "+actual.label+(requested?" · solicitud enviada a Android":""));
    }
    private void calendarStatus(){
        if(google!=null&&google.enabled()){String label=google.name()+"\nGoogle Calendar · conexión directa";if(homeCalendar!=null)homeCalendar.setText(label);if(agendaCalendar!=null)agendaCalendar.setText(label);if(destinationCalendar!=null)destinationCalendar.setText("Guardar en: "+label);if(status!=null)status.setText(label+"\n\n"+googleMessage);if(calendarScope!=null)calendarScope.setVisibility(View.GONE);return;}
        if(calendarScope!=null)calendarScope.setVisibility(View.VISIBLE);
        Cal c=hasPerms()?selectedCalendar():null;
        String name=c==null?"Sin calendario seleccionado":c.label;
        String shortState=c==null?name:name+"\n"+calendarKind(c);
        if(homeCalendar!=null)homeCalendar.setText(shortState);
        if(agendaCalendar!=null)agendaCalendar.setText(shortState);
        if(destinationCalendar!=null)destinationCalendar.setText(c==null?"Calendario de destino: selecciona uno":"Guardar en: "+c.label+"\n"+calendarKind(c));
        if(status!=null)status.setText(c==null?(calendarLoadError.isEmpty()?"Selecciona el calendario donde se guardarán tus viajes. Recomendado: tu cuenta de Google.":calendarLoadError):"Guardar reservas en:\n"+c.label+"\n\n"+syncInfo(c)+(!"com.google".equals(c.type)?"\nPara compartir con Gemini, selecciona tu cuenta de Google.":"")+"\n\nVista: "+(allCalendars?"todos los calendarios visibles":"solo el calendario seleccionado"));
    }
    private long millis(LocalDateTime t){return t.atZone(zone).toInstant().toEpochMilli();}
    private String stamp(long t){return display.format(Instant.ofEpochMilli(t).atZone(zone));}
    private void updateTimes(){startLabel.setText((departureConfirmed?"Salida: ":"Confirma salida: ")+display.format(start));endLabel.setText("Fin: "+display.format(end)+" (El Salvador)");}
    private void pick(boolean isStart){LocalDateTime old=isStart?start:end;new DatePickerDialog(this,(v,y,m,d)->new TimePickerDialog(this,(w,h,min)->{LocalDateTime t=LocalDateTime.of(y,m+1,d,h,min);if(isStart){Duration duration=Duration.between(start,end);start=t;departureConfirmed=true;end=t.plus(duration.isNegative()||duration.isZero()?Duration.ofHours(1):duration);}else end=t;updateTimes();},old.getHour(),old.getMinute(),true).show(),old.getYear(),old.getMonthValue()-1,old.getDayOfMonth()).show();}
    private List<Event> events(long from,long to,boolean selectedOnly){ArrayList<Event> result=new ArrayList<>();Uri.Builder b=Instances.CONTENT_URI.buildUpon();ContentUris.appendId(b,from);ContentUris.appendId(b,to);String[] fields={Instances.EVENT_ID,Instances.BEGIN,Instances.END,Instances.TITLE,Instances.EVENT_LOCATION,Instances.DESCRIPTION,Instances.ALL_DAY,Instances.CALENDAR_ID,Instances.CALENDAR_DISPLAY_NAME};String where="("+Instances.STATUS+" IS NULL OR "+Instances.STATUS+"!="+Events.STATUS_CANCELED+")";String[] args=new String[]{Long.toString(selected)};if(selectedOnly){where+=" AND "+Instances.CALENDAR_ID+"=?";}else{where+=" AND ("+Instances.VISIBLE+"=1 OR "+Instances.CALENDAR_ID+"=?)";}try(Cursor c=getContentResolver().query(b.build(),fields,where,args,Instances.BEGIN+" ASC")){if(c==null)throw new IllegalStateException("Calendario no disponible");while(c.moveToNext()){Event e=new Event();e.id=c.getLong(0);e.begin=c.getLong(1);e.end=c.getLong(2);e.title=c.getString(3);e.location=c.getString(4);e.description=c.getString(5);e.allDay=c.getInt(6)!=0;e.calendarId=c.getLong(7);e.calendarName=c.getString(8);result.add(e);}}return result;}
    private boolean isTrip(Event e){if(e.title==null)return false;String t=e.title.trim().toLowerCase(Locale.ROOT);return t.matches("(?s)^(viaje|traslado|taxi|tour|transporte|reserva de taxi)\\b.*")||t.contains("→");}
    private String route(Event e){if(e.title==null)return "Sin título";return e.title.toLowerCase(Locale.ROOT).startsWith("viaje |")?e.title.substring(e.title.indexOf('|')+1).trim():e.title;}
    private String match(String value,String regex){if(value==null)return "";java.util.regex.Matcher m=java.util.regex.Pattern.compile(regex,java.util.regex.Pattern.CASE_INSENSITIVE).matcher(value);return m.find()?m.group(1):"";}
    private String fare(Event e){return match(e.description,"\\$\\s*(\\d+(?:[.,]\\d{1,2})?)");}
    private String money(java.math.BigDecimal n){return "$"+n.setScale(2,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();}
    private String detail(Event e){String passengers=match(e.description,"(?:pasajeros\\s*:\\s*(\\d+))");if(passengers.isEmpty())passengers=match(e.description,"(\\d+)\\s+pasajeros?");String amount=fare(e);String rate=amount.isEmpty()?"Tarifa pendiente":"$"+amount;String assigned=match(e.description,"(?im)^Conductor:\\s*([^\\n]+)");return (passengers.isEmpty()?"Pasajeros sin indicar":passengers+" pasajeros")+" · "+rate+(assigned.isEmpty()?"":" · "+assigned);}
    private void eventRow(LinearLayout parent,Event e,boolean full){LinearLayout item=horizontal();item.setPadding(dp(12),dp(12),dp(12),dp(12));item.setMinimumHeight(dp(76));item.setBackground(bg(GREEN,14));String hour=e.allDay?"Día":DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(e.begin).atZone(zone));TextView time=text(hour,15,GOLD,true);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-2,-2);tp.rightMargin=dp(10);item.addView(time,tp);LinearLayout info=vertical();info.addView(text(route(e),16,INK,true));LocalDate date=Instant.ofEpochMilli(e.begin).atZone(zone).toLocalDate();String dateText=date.equals(LocalDate.now(zone))?"":DateTimeFormatter.ofPattern("d MMM",new Locale("es","SV")).format(date)+" · ";TextView meta=text(dateText+(isTrip(e)?detail(e):(e.location==null||e.location.isEmpty()?"Evento del calendario":e.location)),13,MUTED,false);meta.setPadding(0,dp(4),0,0);info.addView(meta);if(e.conflict)add(info,text("⚠ Horario ocupado por otro evento",12,GOLD,true));if(full&&e.calendarName!=null&&!e.calendarName.isEmpty())add(info,text("Calendario: "+e.calendarName,12,MUTED,false));if(full&&!isTrip(e)&&e.description!=null&&!e.description.isEmpty())add(info,text(e.description,13,MUTED,false));weight(item,info);TextView arrow=text("›",26,MUTED,false);arrow.setPadding(dp(7),0,0,0);item.addView(arrow);item.setOnClickListener(v->{if(whatsappEnabled()&&isTrip(e))tripActions(e);else openEvent(e);});item.setContentDescription(route(e)+", "+hour+", "+(isTrip(e)?detail(e):"evento"));add(parent,item);}
    private void empty(LinearLayout parent,String msg,boolean connect){LinearLayout item=vertical();item.setBackground(bg(GREEN,14));item.setPadding(dp(14),dp(14),dp(14),dp(10));add(item,text(msg,14,MUTED,false));if(connect)add(item,button("Seleccionar calendario",GOLD,BG,this::chooseCalendar));add(parent,item);}
    private void refreshAgenda(){if(agenda==null||homeAgenda==null||tripAgenda==null||countToday==null)return;agenda.removeAllViews();homeAgenda.removeAllViews();tripAgenda.removeAllViews();countToday.setText("—");countPending.setText("—");incomeToday.setText("—");
        if(!google.enabled()&&(!hasPerms()||(!allCalendars&&selectedCalendar()==null))){if(syncState!=null)syncState.setText("Calendario sin conectar");for(LinearLayout list:new LinearLayout[]{agenda,homeAgenda,tripAgenda})empty(list,"Selecciona un calendario para ver tus viajes.",true);return;}
        try{long now=System.currentTimeMillis();LocalDate today=LocalDate.now(zone);long dayStart=today.atStartOfDay(zone).toInstant().toEpochMilli(),dayEnd=today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();List<Event> all=google.enabled()?new ArrayList<>(googleEvents):events(dayStart,now+30L*86400000,!allCalendars);if(google.enabled()&&!googleReady){if(syncState!=null)syncState.setText(googleMessage);for(LinearLayout list:new LinearLayout[]{agenda,homeAgenda,tripAgenda})empty(list,googleMessage,false);return;}int count=0,pending=0,shown=0,tripCount=0,agendaCount=0;java.math.BigDecimal income=java.math.BigDecimal.ZERO;
            int conflicts=markConflicts(all,now);if(conflicts>0){String alert="Hay "+conflicts+" viajes con horarios ocupados o solapados. Revisa los eventos marcados; no se ha eliminado ninguno.";empty(agenda,alert,false);empty(homeAgenda,alert,false);empty(tripAgenda,alert,false);}
            for(Event e:all){boolean trip=isTrip(e);if(trip&&e.begin>=dayStart&&e.begin<dayEnd){count++;if(e.end>now)pending++;String amount=fare(e);if(!amount.isEmpty())try{income=income.add(new java.math.BigDecimal(amount.replace(',','.')));}catch(NumberFormatException ignored){}}
                if(e.end<=now)continue;eventRow(agenda,e,true);agendaCount++;if(trip){eventRow(tripAgenda,e,false);tripCount++;if(shown<3){eventRow(homeAgenda,e,false);shown++;}}}
            if(syncState!=null&&google.enabled())syncState.setText(googleMessage);else if(syncState!=null)syncState.setText("Última lectura del celular: "+DateTimeFormatter.ofPattern("HH:mm:ss").format(LocalDateTime.now(zone))+(selectedCalendar()==null?"":"\n"+syncInfo(selectedCalendar())));countToday.setText(Integer.toString(count));countPending.setText(Integer.toString(pending));incomeToday.setText(money(income));if(agendaCount==0)empty(agenda,"No hay eventos próximos.",false);if(tripCount==0){empty(homeAgenda,"No hay viajes próximos. Agenda uno con Gemini.",false);empty(tripAgenda,"Aún no hay viajes programados.",false);}
        }catch(Exception e){if(syncState!=null)syncState.setText("No se pudo leer el calendario");for(LinearLayout list:new LinearLayout[]{agenda,homeAgenda,tripAgenda}){list.removeAllViews();empty(list,"No se pudo leer la agenda. Actualiza el calendario.",false);}}}
    private int markConflicts(List<Event> all,long now){
        // Only flag actual reservations and their conflicting events; keep every original event visible.
        all.sort(Comparator.comparingLong(e->e.begin));
        for(Event e:all)e.conflict=false;
        for(int i=0;i<all.size();i++){Event x=all.get(i);if(x.end<=now)continue;for(int j=i+1;j<all.size();j++){Event y=all.get(j);if(y.begin>=x.end)break;if((isTrip(x)||isTrip(y))&&BookingRules.overlaps(x.begin,x.end,y.begin,y.end)){x.conflict=true;y.conflict=true;}}}
        int count=0;for(Event e:all)if(e.conflict&&isTrip(e)&&e.end>now)count++;return count;
    }
    private void blocked(String details){
        new AlertDialog.Builder(this).setTitle("Horario no disponible").setMessage("Ya existe un evento o reserva que coincide con este horario.\n\n"+details+"\n\nNo se creó ninguna reserva nueva. Elige otra fecha u hora.").setNegativeButton("Cerrar",null).setPositiveButton("Cambiar horario",(d,w)->pick(true)).show();
    }
    private String localConflicts(long a,long b){
        StringBuilder warning=new StringBuilder();for(Event e:events(a,b,false))if(BookingRules.overlaps(a,b,e.begin,e.end))warning.append("\n• ").append(conflictTitle(e.title)).append(", desde ").append(stamp(e.begin)).append(" hasta ").append(stamp(e.end)).append(".");return warning.toString();
    }
    private String val(EditText e){return e.getText().toString().trim();}
    private void review(){if(!centralEndpoint().isEmpty()&&!google.enabled()){toast("Conecta Google Calendar para usar el servidor central.");return;}if(!validClient())return;if(google.enabled()){reviewGoogle();return;}if(!hasPerms()||selectedCalendar()==null){toast("Selecciona un calendario primero. Tu borrador se conserva.");chooseCalendar();return;}Cal target=selectedCalendar();String o=val(origin),d=val(destination),p=val(passengers),rate=val(price),n=val(notes);if(o.isEmpty()||d.isEmpty()){toast("Escribe origen y destino.");return;}try{if(Integer.parseInt(p)<1||Integer.parseInt(p)>100)throw new Exception();if(!rate.isEmpty()&&new java.math.BigDecimal(rate).signum()<0)throw new Exception();}catch(Exception e){toast("Revisa pasajeros y tarifa.");return;}if(!departureConfirmed){toast("Selecciona y confirma la fecha y hora de salida.");return;}if(!end.isAfter(start)||millis(start)<System.currentTimeMillis()){toast("La salida debe ser futura y el fin posterior.");return;}final ClientBook.Contact contact=draftContact();final String scope=clientScope();long a=millis(start),b=millis(end),cal=selected;String title=PREFIX+o+" → "+d;String desc="Origen: "+o+"\nDestino: "+d+"\nPasajeros: "+p+"\nTarifa: "+(rate.isEmpty()?"Pendiente":"$"+rate)+(val(driver).isEmpty()?"":"\nConductor: "+val(driver))+(n.isEmpty()?"":"\nNotas: "+n);String warning;try{warning=localConflicts(a,b);}catch(Exception e){toast("No se pudo comprobar disponibilidad; no se ha guardado.");return;}if(!warning.isEmpty()){blocked(warning);return;}new AlertDialog.Builder(this).setTitle("Confirmar viaje").setMessage(title+"\n"+stamp(a)+" – "+stamp(b)+"\n"+desc+"\n\nCalendario: "+target.label+"\n"+syncInfo(target)+"\n\nSin coincidencias en calendarios visibles.").setNegativeButton("Volver",null).setNeutralButton("Cambiar calendario",(dialog,which)->chooseCalendar()).setPositiveButton("Guardar",(dialog,which)->save(cal,a,b,title,o,desc,scope,contact)).show();}
    private void save(long cal,long a,long b,String title,String location,String desc,String scope,ClientBook.Contact contact){
        if(!centralEndpoint().isEmpty()||google.enabled()||selected!=cal){toast("El calendario cambió. Revisa la reserva de nuevo.");return;}
        try{String warning=localConflicts(a,b);if(!warning.isEmpty()){blocked(warning);return;}}catch(Exception e){toast("No se pudo verificar disponibilidad; no se ha guardado.");return;}
        Uri u;
        try{
            ContentValues values=new ContentValues();values.put(Events.CALENDAR_ID,cal);values.put(Events.TITLE,title);values.put(Events.DTSTART,a);values.put(Events.DTEND,b);values.put(Events.EVENT_TIMEZONE,zone.getId());values.put(Events.EVENT_LOCATION,location);values.put(Events.DESCRIPTION,desc);
            u=getContentResolver().insert(Events.CONTENT_URI,values);if(u==null)throw new IllegalStateException("No se creó el evento");
        }catch(Exception e){toast("No se pudo guardar: "+e.getMessage());return;}
        long eventId=ContentUris.parseId(u);int reminders=0;boolean verified=false;
        for(int minutes:new int[]{1440,120,30})try{ContentValues r=new ContentValues();r.put(Reminders.EVENT_ID,eventId);r.put(Reminders.MINUTES,minutes);r.put(Reminders.METHOD,Reminders.METHOD_ALERT);if(getContentResolver().insert(Reminders.CONTENT_URI,r)!=null)reminders++;}catch(Exception ignored){}
        try(Cursor c=getContentResolver().query(u,new String[]{Events._ID,Events.CALENDAR_ID},null,null,null)){verified=c!=null&&c.moveToFirst()&&c.getLong(0)==eventId&&c.getLong(1)==cal;}catch(Exception ignored){}
        Cal target=null;for(Cal c:choices)if(c.id==cal){target=c;break;}
        boolean requested=requestCalendarSync(target,true);
        String result=(verified?"Evento registrado en el calendario del celular.":"El proveedor devolvió un evento nuevo, pero no se pudo verificar su lectura. No vuelvas a crearlo sin revisar.")+"\n"+(target==null?"":target.label+"\n")+(!remote(target)?"El calendario no está marcado para sincronización remota.":requested?"Solicitud enviada a Android; no confirma que Google la haya procesado.":"No se pudo enviar una solicitud de sincronización; comprueba el evento en Google Calendar.")+(reminders==3?"\nRecordatorios registrados: 1 día, 2 horas y 30 minutos antes.":"\nSe registraron "+reminders+" de 3 recordatorios. Revisa el calendario.");
        origin.setText("");destination.setText("");passengers.setText("");price.setText("");driver.setText("");notes.setText("");prompt.setText("");showPage(0);refreshAgenda();
        Event event=new Event();event.id=eventId;event.calendarId=cal;event.begin=a;event.end=b;event.title=title;event.description=desc;event.location=location;
        if(verified)rememberClient(scope,event,contact);clearClient();
        AlertDialog.Builder saved=new AlertDialog.Builder(this).setTitle(verified?"Reserva guardada":"Revisar reserva").setMessage(result).setNegativeButton("Cerrar",null).setPositiveButton("Ver evento en calendario",(d,w)->openEvent(event));if(verified&&contact!=null&&whatsappEnabled())saved.setNeutralButton("Confirmar por WhatsApp",(d,w)->messageClient(contact,event,0));saved.show();
    }
    private void openEvent(Event e){if(e.googleLink!=null){if(e.googleLink.startsWith("https://www.google.com/calendar/")||e.googleLink.startsWith("https://calendar.google.com/"))openUrl(e.googleLink);else openUrl("https://calendar.google.com/calendar/");return;}try{Intent i=new Intent(Intent.ACTION_VIEW,ContentUris.withAppendedId(Events.CONTENT_URI,e.id));i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,e.begin);i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME,e.end);startActivity(i);}catch(Exception ex){toast("No hay aplicación de calendario compatible.");}}

    private void connectGoogle(){
        if(googleBusy||googleSaving){toast("Hay una operación de calendario en curso.");return;}
        googleBusy=true;final long gen=++googleGeneration;
        google.run(true,google::calendars,new GoogleCalendar.Done<List<GoogleCalendar.Cal>>(){
            public void fail(String m){if(gen!=googleGeneration)return;googleBusy=false;toast(m);if(google.enabled()){googleMessage=m;calendarStatus();refreshAgenda();}}
            public void ok(List<GoogleCalendar.Cal> list){
                if(gen!=googleGeneration)return;
                String primary="";ArrayList<GoogleCalendar.Cal> editable=new ArrayList<>();
                for(GoogleCalendar.Cal c:list){if(c.primary)primary=c.id;if(c.writable())editable.add(c);}
                if(editable.isEmpty()||primary.isEmpty()){googleBusy=false;toast("Google no devolvió calendarios editables o la cuenta principal.");return;}
                final String account=primary;
                String[] labels=new String[editable.size()];int selectedIndex=-1;
                for(int i=0;i<labels.length;i++){GoogleCalendar.Cal c=editable.get(i);labels[i]=c.label();if(c.id.equals(google.selected())&&account.equals(google.account()))selectedIndex=i;}
                final int[] picked={selectedIndex};
                AlertDialog d=new AlertDialog.Builder(MainActivity.this).setTitle("Google Calendar · selecciona el destino").setSingleChoiceItems(labels,selectedIndex,(x,w)->{picked[0]=w;((AlertDialog)x).getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);}).setNegativeButton("Cancelar",(x,w)->{googleBusy=false;google.resetToken();if(google.enabled()){googleMessage="Pulsa Conectar con Google para confirmar la cuenta.";googleReady=false;googleEvents.clear();calendarStatus();refreshAgenda();}}).setPositiveButton("Usar calendario",(x,w)->{
                    googleBusy=false;if(picked[0]<0)return;google.select(editable.get(picked[0]),account);googleReady=false;googleEvents.clear();googleMessage="Consultando Google Calendar…";calendarStatus();refreshAgenda();refreshGoogle(true);calendarHandler.removeCallbacks(googleTick);if(googleForeground)calendarHandler.postDelayed(googleTick,10000);
                }).create();d.setCancelable(false);d.show();d.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(selectedIndex>=0);
            }
        });
    }
    private void disconnectGoogle(){
        if(!centralEndpoint().isEmpty()){toast("Desactiva primero el modo central en Ajustes.");return;}
        if(googleSaving||googleBusy){toast("Termina la operación de calendario primero.");return;}
        new AlertDialog.Builder(this).setTitle("Usar calendario del celular").setMessage("Se dejará de consultar Google directamente. No se borrará ni copiará ningún evento. Puedes revocar el acceso desde tu cuenta de Google.").setNegativeButton("Cancelar",null).setPositiveButton("Cambiar",(d,w)->{googleGeneration++;googleBusy=false;google.disconnect();googleEvents.clear();googleReady=false;calendarHandler.removeCallbacks(googleTick);loadCalendars();observeCalendar();calendarStatus();refreshAgenda();chooseCalendar();}).show();
    }
    private Event googleEvent(JSONObject j,String calendarName)throws Exception{
        Event e=new Event();e.title=j.optString("summary","Sin título");e.location=j.optString("location");e.description=j.optString("description");e.calendarName=calendarName;e.googleLink=j.optString("htmlLink","https://calendar.google.com/calendar/");e.googleId=j.optString("id");
        JSONObject a=j.getJSONObject("start"),b=j.getJSONObject("end");e.allDay=a.has("date");e.begin=GoogleCalendar.millis(a,zone);e.end=GoogleCalendar.millis(b,zone);return e;
    }
    private void refreshGoogle(boolean manual){
        if(!google.enabled()||googleBusy||googleSaving||google.selected().isEmpty())return;
        googleBusy=true;final long gen=googleGeneration;final String id=google.selected(),account=google.account(),name=google.name();
        if(!googleReady){googleMessage="Consultando Google Calendar…";calendarStatus();refreshAgenda();}
        long from=LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli(),to=LocalDate.now(zone).plusDays(31).atStartOfDay(zone).toInstant().toEpochMilli();
        google.run(false,access->{
            List<GoogleCalendar.Cal> list=google.calendars(access);boolean identity=false,allowed=false;for(GoogleCalendar.Cal c:list){if(c.primary&&c.id.equals(account))identity=true;if(c.id.equals(id)&&c.writable())allowed=true;}if(!identity||!allowed)throw new SecurityException("Google account changed");
            ArrayList<Event> out=new ArrayList<>();for(JSONObject j:google.events(access,id,from,to)){try{out.add(googleEvent(j,name));}catch(Exception ignored){}}return out;
        },new GoogleCalendar.Done<ArrayList<Event>>(){
            public void ok(ArrayList<Event> out){if(gen!=googleGeneration)return;googleBusy=false;googleEvents.clear();googleEvents.addAll(out);googleReady=true;googleReadAt=System.currentTimeMillis();googleMessage="Google Calendar · última consulta: "+DateTimeFormatter.ofPattern("HH:mm:ss").format(LocalDateTime.now(zone));calendarStatus();refreshAgenda();if(manual)toast("Agenda consultada directamente en Google.");}
            public void fail(String m){if(gen!=googleGeneration)return;googleBusy=false;googleMessage=m+(googleReady?"\nMostrando última consulta; puede estar desactualizada.":"");calendarStatus();refreshAgenda();if(manual)toast(m);}
        });
    }
    private void reviewGoogle(){
        if(googleSaving||googleBusy){toast("Espera a que termine la consulta actual.");return;}
        String o=val(origin),d=val(destination),p=val(passengers),rate=val(price),n=val(notes);
        if(o.isEmpty()||d.isEmpty()){toast("Escribe origen y destino.");return;}
        try{if(Integer.parseInt(p)<1||Integer.parseInt(p)>100||(!rate.isEmpty()&&new java.math.BigDecimal(rate).signum()<0))throw new Exception();}catch(Exception e){toast("Revisa pasajeros y tarifa.");return;}
        if(!departureConfirmed||!end.isAfter(start)||millis(start)<System.currentTimeMillis()){toast("Confirma una fecha y hora futura y un fin posterior.");return;}
        final ClientBook.Contact contact=draftContact();final String scope=clientScope();final long a=millis(start),b=millis(end),gen=googleGeneration;final String id=google.selected(),account=google.account(),title=PREFIX+o+" → "+d,desc="Origen: "+o+"\nDestino: "+d+"\nPasajeros: "+p+"\nTarifa: "+(rate.isEmpty()?"Pendiente":"$"+rate)+(val(driver).isEmpty()?"":"\nConductor: "+val(driver))+(n.isEmpty()?"":"\nNotas: "+n);
        googleSaving=true;
        google.run(false,access->{boolean identity=false,allowed=false;for(GoogleCalendar.Cal c:google.calendars(access)){if(c.primary&&c.id.equals(account))identity=true;if(c.id.equals(id)&&c.writable())allowed=true;}if(!identity||!allowed)throw new SecurityException();return google.events(access,id,a,b);},new GoogleCalendar.Done<List<JSONObject>>(){
            public void fail(String m){googleSaving=false;toast("No se comprobó disponibilidad. "+m);}
            public void ok(List<JSONObject> list){googleSaving=false;if(gen!=googleGeneration)return;String warning;try{warning=googleConflicts(list,a,b);}catch(Exception e){toast("No se pudo validar el horario; no se guardó nada.");return;}if(!warning.isEmpty()){blocked(warning);return;}new AlertDialog.Builder(MainActivity.this).setTitle("Confirmar reserva en Google").setMessage(title+"\n"+stamp(a)+" – "+stamp(b)+"\n"+desc+"\n\n"+google.name()+"\nSin coincidencias en el calendario seleccionado. Se verificará nuevamente antes de guardar.").setNegativeButton("Volver",null).setPositiveButton("Guardar en Google",(x,w)->saveGoogle(gen,id,a,b,title,o,desc,scope,contact)).show();}
        });
    }
    private String conflictTitle(String title){
        if(title==null||title.trim().isEmpty())return "Evento sin título";
        return title.trim().replaceFirst("(?i)^Viaje\\s*\\|\\s*","Viaje de ").replace("→"," a ");
    }
    private String googleConflicts(List<JSONObject> list,long a,long b)throws Exception{
        StringBuilder warning=new StringBuilder();
        for(JSONObject j:list){if("cancelled".equals(j.optString("status")))continue;long from=GoogleCalendar.millis(j.getJSONObject("start"),zone),to=GoogleCalendar.millis(j.getJSONObject("end"),zone);if(BookingRules.overlaps(a,b,from,to))warning.append("\n• ").append(conflictTitle(j.optString("summary","Evento"))).append(", desde ").append(stamp(from)).append(" hasta ").append(stamp(to)).append(".");}
        return warning.toString();
    }
    private void saveGoogle(long gen,String id,long a,long b,String title,String location,String desc,String scope,ClientBook.Contact contact){
        if(gen!=googleGeneration||googleSaving||!google.enabled()||!id.equals(google.selected()))return;
        final String account=google.account(),central=centralEndpoint();googleSaving=true;
        // Keep the same event ID across retries of an ambiguous network response.
        String fingerprint=UUID.nameUUIDFromBytes((google.account()+"\n"+id+"\n"+a+"\n"+b+"\n"+title+"\n"+location+"\n"+desc).getBytes(StandardCharsets.UTF_8)).toString();
        String key="pending_google_"+fingerprint,eventId=prefs.getString(key,"");
        if(eventId.isEmpty()){eventId=UUID.randomUUID().toString().replace("-","");prefs.edit().putString(key,eventId).apply();}
        final String stableId=eventId;
        google.run(false,access->{boolean identity=false,allowed=false;for(GoogleCalendar.Cal c:google.calendars(access)){if(c.primary&&c.id.equals(account))identity=true;if(c.id.equals(id)&&c.writable())allowed=true;}if(!identity||!allowed)throw new SecurityException("Google account changed");if(!central.isEmpty())return CentralBookings.reserve(central,access,id,stableId,a,b,title,location,desc);String warning=googleConflicts(google.events(access,id,a,b),a,b);if(!warning.isEmpty())throw new GoogleCalendar.BookingConflict(warning);return google.create(access,id,stableId,a,b,title,location,desc);},new GoogleCalendar.Done<JSONObject>(){
            public void fail(String m){googleSaving=false;if(m.startsWith("BOOKING_CONFLICT:")){blocked(m.substring("BOOKING_CONFLICT:".length()));refreshGoogle(false);return;}toast("Google no confirmó el guardado. Revisa la agenda antes de reintentar la misma reserva. "+m);}
            public void ok(JSONObject j){googleSaving=false;prefs.edit().remove(key).apply();if(gen!=googleGeneration)return;Event savedEvent=null;try{savedEvent=googleEvent(j,google.name());rememberClient(scope,savedEvent,contact);}catch(Exception ignored){}clearClient();origin.setText("");destination.setText("");passengers.setText("");price.setText("");driver.setText("");notes.setText("");prompt.setText("");showPage(0);refreshGoogle(false);AlertDialog.Builder saved=new AlertDialog.Builder(MainActivity.this).setTitle("Reserva guardada en Google Calendar").setMessage(title+"\n"+stamp(a)+"\nGoogle confirmó la creación del evento.\n"+GoogleCalendar.reminderMessage(j)).setNegativeButton("Cerrar",null).setPositiveButton("Abrir en Google",(x,w)->{try{openEvent(googleEvent(j,google.name()));}catch(Exception e){openUrl("https://calendar.google.com/calendar/");}});final Event linked=savedEvent;if(linked!=null&&contact!=null&&whatsappEnabled())saved.setNeutralButton("Confirmar por WhatsApp",(x,w)->messageClient(contact,linked,0));saved.show();}
        });
    }
    private void openAssistant(){try{startActivity(new Intent(Intent.ACTION_ASSIST));}catch(Exception e){openUrl("https://gemini.google.com/app");}}
    private void openUrl(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){toast("No hay aplicación para abrir el enlace.");}}
    private void copy(String s){((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Comando Gemini",s));toast("Comando copiado. Pégalo en Gemini.");}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void voice(){Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-SV");try{startActivityForResult(i,VOICE);}catch(Exception e){toast("No hay servicio de dictado disponible.");}}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==VoiceBookingDialog.REQUEST_CODE){if(voiceChat!=null)voiceChat.result(result,data);return;}if(req==GoogleCalendar.AUTH){google.result(result,data);return;}if(req==VOICE&&result==RESULT_OK&&data!=null){ArrayList<String> words=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(words!=null&&!words.isEmpty()){prompt.setText(words.get(0));localDraft(words.get(0));}else toast("No se recibió texto del dictado.");}}
    private void addQuickTile(){
        if(android.os.Build.VERSION.SDK_INT>=33){
            android.app.StatusBarManager manager=getSystemService(android.app.StatusBarManager.class);
            if(manager!=null)try{manager.requestAddTileService(new ComponentName(this,QuickBookingTile.class),"JARVIS · Agendar",android.graphics.drawable.Icon.createWithResource(this,android.R.drawable.ic_menu_my_calendar),getMainExecutor(),result->{if(result==android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED||result==android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)toast("Acceso rápido disponible en el centro de control.");else toast("Puedes añadir JARVIS manualmente desde Editar accesos rápidos.");});return;}catch(Exception ignored){}
        }
        new AlertDialog.Builder(this).setTitle("Añadir acceso rápido").setMessage("Desliza el centro de control, pulsa Editar (lápiz), busca JARVIS · Agendar y arrástralo a tus accesos activos.").setPositiveButton("Entendido",null).show();
    }
    private boolean whatsappEnabled(){return prefs.getBoolean("wa_experiment",true);}
    private String clientScope(){return google.enabled()?"google:"+google.account()+":"+google.selected():"local:"+selected;}
    private ClientBook clients(){return new ClientBook(this,clientScope());}
    private void clearClient(){if(clientName!=null)clientName.setText("");if(clientPhone!=null)clientPhone.setText("");}
    private ClientBook.Contact draftContact(){if(!whatsappEnabled()||clientPhone==null||val(clientPhone).isEmpty())return null;String number=WhatsAppText.phone(val(clientPhone));return number.isEmpty()?null:new ClientBook.Contact(val(clientName),number);}
    private boolean validClient(){if(!whatsappEnabled())return true;if(clientPhone==null)return true;if(val(clientPhone).isEmpty()&&val(clientName).isEmpty())return true;if(draftContact()==null){toast("Escribe el WhatsApp del cliente con código de país, o deja ambos campos vacíos.");return false;}return true;}
    private String eventKey(Event e){return e.googleId!=null&&!e.googleId.isEmpty()?"g:"+e.googleId:"l:"+e.calendarId+":"+e.id;}
    private String eventScope(Event e){return e.googleId!=null&&!e.googleId.isEmpty()?clientScope():"local:"+e.calendarId;}
    private void rememberClient(String scope,Event event,ClientBook.Contact c){if(c==null||!whatsappEnabled())return;new ClientBook(this,scope).link(eventKey(event),c);}
    private void importWhatsApp(String initial){
        if(!whatsappEnabled()){toast("Activa la integración experimental en Ajustes.");return;}
        if(googleSaving||voiceSettings!=null||importingWhatsApp){toast("Termina la operación actual e importa de nuevo.");return;}
        if(voiceChat!=null&&voiceChat.active()){toast("Cierra el chat de voz e importa de nuevo.");return;}
        WakeService.stop(this);calendarHandler.removeCallbacks(restoreWake);importingWhatsApp=true;
        LinearLayout l=vertical();l.setPadding(dp(18),dp(8),dp(18),dp(8));
        add(l,text("Pega el texto del cliente. Se interpreta localmente; no se copiará el mensaje completo a Google Calendar. Comprueba fecha, hora y ruta.",13,INK,false));
        EditText msg=field("Solicitud de transporte",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);msg.setMinLines(4);msg.setText(initial.length()>4000?initial.substring(0,4000):initial);add(l,msg);
        EditText name=field("Nombre del cliente (opcional)",InputType.TYPE_CLASS_TEXT);add(l,name);
        EditText phone=field("Teléfono con código de país (opcional)",InputType.TYPE_CLASS_PHONE);add(l,phone);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("Importar desde WhatsApp").setView(l).setNegativeButton("Cancelar",null).setPositiveButton("Preparar borrador",null).create();
        dlg.setOnDismissListener(x->{importingWhatsApp=false;calendarHandler.postDelayed(restoreWake,700);});dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String raw=val(msg),num=WhatsAppText.phone(val(phone));if(raw.isEmpty()||raw.length()>4000){msg.setError("Escribe entre 1 y 4000 caracteres");return;}
            if(!val(phone).isEmpty()&&num.isEmpty()){phone.setError("Incluye el código de país, por ejemplo +503");return;}
            if(!val(name).isEmpty()&&num.isEmpty()){phone.setError("Indica el teléfono para vincular el cliente");return;}
            TripParser.Draft d=WhatsAppText.parse(raw,LocalDate.now(zone));clearClient();origin.setText(d.origin);destination.setText(d.destination);passengers.setText(d.passengers);price.setText(d.price);driver.setText("");notes.setText("");
            clientName.setText(val(name));clientPhone.setText(num.isEmpty()?"":"+"+num);
            departureConfirmed=d.date!=null&&d.time!=null;
            LocalDate date=d.date==null?LocalDate.now(zone):d.date;LocalTime time=d.time==null?LocalDateTime.now(zone).plusHours(1).withMinute(0).toLocalTime():d.time;
            start=LocalDateTime.of(date,time);end=start.plusHours(1);updateTimes();dlg.dismiss();showPage(3);toast("Borrador importado. Verifica los datos y confirma el horario. No se ha guardado nada.");
        });
    }
    private void chooseClient(){
        if(!whatsappEnabled())return;List<ClientBook.Contact> list=clients().all();
        if(list.isEmpty()){toast("Todavía no hay clientes guardados. Escribe nombre y teléfono.");return;}
        String[] labels=new String[list.size()];for(int i=0;i<list.size();i++)labels[i]=list.get(i).label();
        new AlertDialog.Builder(this).setTitle("Seleccionar cliente").setItems(labels,(d,i)->{ClientBook.Contact c=list.get(i);clientName.setText(c.name);clientPhone.setText("+"+c.phone);}).setNegativeButton("Cancelar",null).show();
    }
    private void showClients(){
        if(!whatsappEnabled()){toast("Activa la integración experimental en Ajustes.");return;}
        ClientBook book=clients();List<ClientBook.Contact> list=book.all();String[] labels=new String[list.size()];
        for(int i=0;i<list.size();i++)labels[i]=list.get(i).label()+" · "+book.count(list.get(i).phone)+" reservas vinculadas";
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("Clientes · WhatsApp");
        if(list.isEmpty())b.setMessage("Aún no tienes clientes registrados. Agrega uno o vincúlalo al guardar un viaje.");
        else b.setItems(labels,(d,i)->{ClientBook.Contact c=list.get(i);new AlertDialog.Builder(this).setTitle(c.label()).setItems(new String[]{"Abrir conversación","Preparar nueva reserva","Eliminar cliente local"},(x,n)->{if(n==0)openWhatsApp(c.phone,"");else if(n==1){clientName.setText(c.name);clientPhone.setText("+"+c.phone);showPage(3);}else new AlertDialog.Builder(this).setTitle("Eliminar contacto local").setMessage("Se quitará el contacto y sus vínculos locales, no las reservas del calendario.").setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(y,w)->{book.remove(c.phone);showClients();}).show();}).show();});
        b.setNeutralButton("Agregar cliente",(d,w)->editClient(book,null)).setNegativeButton("Cerrar",null).show();
    }
    private void editClient(ClientBook book,Event event){
        LinearLayout l=vertical();l.setPadding(dp(18),dp(8),dp(18),dp(8));EditText n=field("Nombre",InputType.TYPE_CLASS_TEXT),p=field("WhatsApp + código de país",InputType.TYPE_CLASS_PHONE);add(l,n);add(l,p);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(event==null?"Agregar cliente":"Vincular cliente al viaje").setView(l).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",null).create();d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String phone=WhatsAppText.phone(val(p));if(phone.isEmpty()){p.setError("Número internacional válido requerido");return;}ClientBook.Contact c=new ClientBook.Contact(val(n),phone);if(event==null)book.put(c);else book.link(eventKey(event),c);d.dismiss();if(event==null)showClients();else tripActions(event);});
    }
    private void tripActions(Event e){
        if(!whatsappEnabled()){openEvent(e);return;}ClientBook book=new ClientBook(this,eventScope(e));ClientBook.Contact c=book.forEvent(eventKey(e));
        String[] actions=c==null?new String[]{"Abrir evento en calendario","Vincular cliente"}:new String[]{"Abrir evento en calendario","Abrir chat de "+c.label(),"Preparar confirmación","Avisar que voy en camino","Avisar llegada en 10 minutos","Preparar recordatorio","Desvincular cliente"};
        new AlertDialog.Builder(this).setTitle(route(e)).setItems(actions,(d,i)->{if(i==0){openEvent(e);return;}if(c==null){editClient(book,e);return;}if(i==1)openWhatsApp(c.phone,"");else if(i>=2&&i<=5)messageClient(c,e,i-2);else {book.unlink(eventKey(e));toast("Cliente desvinculado");}}).setNegativeButton("Cerrar",null).show();
    }
    private void messageClient(ClientBook.Contact c,Event e,int type){
        String p=match(e.description,"(?im)^Pasajeros:\\s*(\\d+)");String amount=fare(e);
        String msg=WhatsAppText.message(type,c.name,route(e),stamp(e.begin),p,amount);
        EditText preview=field("Mensaje para el cliente",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);preview.setText(msg);preview.setMinLines(5);
        new AlertDialog.Builder(this).setTitle("Revisar mensaje de WhatsApp").setMessage("Destinatario: "+c.label()+". No se enviará automáticamente.").setView(preview).setNegativeButton("Cancelar",null).setPositiveButton("Abrir WhatsApp Business",(d,w)->openWhatsApp(c.phone,val(preview))).show();
    }
    private void openWhatsApp(String phone,String text){
        if(!whatsappEnabled()||WhatsAppText.phone("+"+phone).isEmpty())return;
        Uri url=Uri.parse("https://wa.me/"+phone).buildUpon().appendQueryParameter("text",text).build();
        Intent i=new Intent(Intent.ACTION_VIEW,url).setPackage("com.whatsapp.w4b");
        try{startActivity(i);}catch(ActivityNotFoundException ex){new AlertDialog.Builder(this).setTitle("WhatsApp Business no disponible").setMessage("¿Abrir el enlace con otra aplicación compatible?").setNegativeButton("Cancelar",null).setPositiveButton("Abrir",(d,w)->{try{startActivity(new Intent(Intent.ACTION_VIEW,url));}catch(Exception e){toast("No se pudo abrir WhatsApp.");}}).show();}
    }
    private void localDraft(String message){
        if(message.isEmpty()){toast("Escribe o dicta un viaje primero.");return;}
        clearClient();TripParser.Draft d=TripParser.parse(message,LocalDate.now(zone));origin.setText(d.origin);destination.setText(d.destination);passengers.setText(d.passengers);price.setText(d.price);driver.setText(d.driver);notes.setText("Dictado: "+message);
        departureConfirmed=d.date!=null&&d.time!=null;
        if(d.date!=null&&d.time!=null)start=LocalDateTime.of(d.date,d.time);
        else if(d.date!=null)start=LocalDateTime.of(d.date,start.toLocalTime());
        else if(d.time!=null)start=LocalDateTime.of(LocalDate.now(zone),d.time);
        end=start.plusHours(1);updateTimes();showPage(3);
        ArrayList<String> missing=new ArrayList<>();if(d.origin.isEmpty())missing.add("origen");if(d.destination.isEmpty())missing.add("destino");if(d.passengers.isEmpty())missing.add("pasajeros");if(!departureConfirmed)missing.add("fecha y hora exactas");
        new AlertDialog.Builder(this).setTitle("Revisar reserva dictada").setMessage((missing.isEmpty()?"Revisa los datos interpretados.":"Completa: "+String.join(", ",missing)+".")+" La duración inicial es de una hora, editable. No se ha guardado ningún evento.").setPositiveButton("Revisar",null).show();
    }
    private String centralEndpoint(){return prefs.getString("booking_central",google.enabled()?"https://taxireserva-bookings.laineztaxi.workers.dev":"");}
    private void centralSettings(){
        if(googleSaving||googleBusy){toast("Termina la operación en curso.");return;}
        EditText input=field("https://taxireserva-bookings...workers.dev",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(centralEndpoint());
        new AlertDialog.Builder(this).setTitle("Servidor central de reservas").setMessage("Configura únicamente un Worker propio y confiable. Para guardar, se enviará el token temporal de Google al servidor por HTTPS; no se almacenará allí. El servidor bloqueará intervalos de forma transaccional. Sin URL se conserva el modo directo (sin bloqueo global).").setView(input).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",(d,w)->{
            String raw=val(input);if(!raw.isEmpty()&&!google.enabled()){toast("Conecta Google Calendar primero.");return;}
            try{String url=raw.isEmpty()?"":CentralBookings.endpoint(raw);prefs.edit().putString("booking_central",url).apply();if(centralStatus!=null)centralStatus.setText("Modo central: "+(url.isEmpty()?"sin configurar":"habilitado; no guarda directamente"));toast(url.isEmpty()?"Modo directo activado":"Modo central configurado. No se permite guardar sin el servidor.");}catch(Exception e){toast("Introduce el origen HTTPS del Worker propio, sin rutas ni parámetros.");}
        }).show();
    }
    private void settings(){
        LinearLayout l=vertical();l.setPadding(dp(20),dp(10),dp(20),dp(10));
        add(l,text("Gemini integrado es la opción predeterminada. No requiere URL, token ni clave API en el teléfono. Solo vincula Google Calendar. Si ya usabas un servidor propio, puedes conservarlo como alternativa.",14,INK,false));
        Switch alternate=new Switch(this);alternate.setText("Usar servidor alternativo");alternate.setChecked(prefs.getBoolean("ai_alternate",false));add(l,alternate);
        EditText endpoint=field("URL HTTPS alternativa",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);endpoint.setText(prefs.getString("endpoint",""));add(l,endpoint);
        EditText token=field("Token alternativo",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);token.setText(prefs.getString("token",""));add(l,token);
        endpoint.setVisibility(alternate.isChecked()?View.VISIBLE:View.GONE);token.setVisibility(alternate.isChecked()?View.VISIBLE:View.GONE);
        alternate.setOnCheckedChangeListener((v,c)->{endpoint.setVisibility(c?View.VISIBLE:View.GONE);token.setVisibility(c?View.VISIBLE:View.GONE);});
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Conexión de inteligencia artificial").setView(l).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            String url=val(endpoint),secret=val(token);
            if(alternate.isChecked()){try{java.net.URI uri=new java.net.URI(url);if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||secret.isEmpty())throw new Exception();}catch(Exception e){toast("Completa URL HTTPS y token.");return;}}
            prefs.edit().putBoolean("ai_alternate",alternate.isChecked()).putString("endpoint",url).putString("token",secret).apply();dialog.dismiss();toast(alternate.isChecked()?"Conexión alternativa guardada.":"Gemini integrado seleccionado.");
        }));dialog.show();
    }
    private void interpret(){String message=val(prompt),endpoint=prefs.getString("endpoint",""),token=prefs.getString("token","");if(busy)return;if(message.isEmpty()){toast("Escribe o dicta un mensaje.");return;}if(endpoint.isEmpty()||token.isEmpty()){localDraft(message);return;}new AlertDialog.Builder(this).setTitle("Enviar mensaje a Gemini").setMessage("El texto se enviará al servidor configurado y a Google Gemini. Evita datos personales innecesarios. No se guardará ningún viaje automáticamente.").setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(x,y)->{busy=true;new Thread(()->{HttpURLConnection c=null;try{c=(HttpURLConnection)new URL(endpoint).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Authorization","Bearer "+token);JSONObject request=new JSONObject().put("message",message);try(OutputStream s=c.getOutputStream()){s.write(request.toString().getBytes(StandardCharsets.UTF_8));}int code=c.getResponseCode();if(code!=200)throw new IOException("HTTP "+code);StringBuilder raw=new StringBuilder();try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){String line;while((line=r.readLine())!=null){raw.append(line);if(raw.length()>20000)throw new IOException("Respuesta demasiado grande");}}JSONObject j=new JSONObject(raw.toString());runOnUiThread(()->{busy=false;if(isFinishing())return;applyDraft(j);});}catch(Exception e){runOnUiThread(()->{busy=false;toast("Gemini no respondió: "+e.getMessage());});}finally{if(c!=null)c.disconnect();}}).start();}).show();}
    private String jsonText(JSONObject j,String key){return j.isNull(key)?"":j.optString(key,"");}
    private void applyDraft(JSONObject j){if(j.optString("status").equals("clarify")){toast(j.optString("question","Faltan datos del viaje."));return;}try{if(!j.optString("status").equals("draft"))throw new Exception();LocalDateTime a=LocalDateTime.parse(j.getString("start")),b=LocalDateTime.parse(j.getString("end"));if(!b.isAfter(a))throw new Exception();clearClient();origin.setText(jsonText(j,"origin"));destination.setText(jsonText(j,"destination"));passengers.setText(jsonText(j,"passengers"));price.setText(jsonText(j,"price"));notes.setText(jsonText(j,"notes"));start=a;end=b;departureConfirmed=true;driver.setText("");updateTimes();showPage(3);toast("Borrador preparado. Revisa los campos y confirma.");}catch(Exception e){toast("Gemini devolvió datos incompletos o inválidos. No se guardó nada.");}}
}
