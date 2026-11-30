package com.taxisurfcity.agenda;

import android.app.Activity;
import android.content.*;
import android.os.*;
import com.google.android.gms.auth.api.identity.*;
import com.google.android.gms.common.api.Scope;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

final class GoogleCalendar {
    static final int AUTH=73;
    private static final String BASE="https://www.googleapis.com/calendar/v3/";
    private static final String EVENTS="https://www.googleapis.com/auth/calendar.events";
    private static final String LIST="https://www.googleapis.com/auth/calendar.calendarlist.readonly";
    static final class Cal {
        final String id,name,role;final boolean primary;
        Cal(JSONObject j){id=j.optString("id");name=j.optString("summaryOverride",j.optString("summary",id));role=j.optString("accessRole");primary=j.optBoolean("primary");}
        boolean writable(){return "owner".equals(role)||"writer".equals(role);}
        String label(){return name+(name.equals(id)?"":" · "+id)+(primary?" (principal)":"");}
    }
    interface Done<T>{void ok(T value);void fail(String message);}
    interface Work<T>{T run(String token)throws Exception;}
    private final Activity activity;
    private final SharedPreferences prefs;
    private String token="";
    private long tokenAt;
    private Done<String> pending;
    GoogleCalendar(Activity a){activity=a;prefs=a.getSharedPreferences("google_calendar",Context.MODE_PRIVATE);}
    boolean enabled(){return prefs.getBoolean("enabled",false);}
    String selected(){return prefs.getString("calendar","");}
    String name(){return prefs.getString("label","Google Calendar");}
    String account(){return prefs.getString("account","");}
    void select(Cal c,String primary){prefs.edit().putBoolean("enabled",true).putString("calendar",c.id).putString("label",c.label()).putString("account",primary).apply();}
    void resetToken(){token="";tokenAt=0;}
    void disconnect(){token="";tokenAt=0;pending=null;prefs.edit().remove("enabled").remove("calendar").remove("label").remove("account").apply();}
    private void deliver(AuthorizationResult r,boolean interactive,Done<String> done){
        if(r.hasResolution()){
            if(!interactive){done.fail("Google requiere renovar la autorización. Pulsa Conectar con Google.");return;}
            pending=done;
            try{activity.startIntentSenderForResult(r.getPendingIntent().getIntentSender(),AUTH,null,0,0,0);}
            catch(Exception e){pending=null;done.fail("No se pudo abrir la autorización de Google.");}
            return;
        }
        String t=r.getAccessToken();
        if(t==null||t.isEmpty()){done.fail("Google no concedió acceso a Calendar.");return;}
        token=t;tokenAt=SystemClock.elapsedRealtime();done.ok(t);
    }
    void authorize(boolean interactive,Done<String> done){
        if(!interactive&&!token.isEmpty()&&SystemClock.elapsedRealtime()-tokenAt<45*60*1000L){done.ok(token);return;}
        if(pending!=null){done.fail("Ya hay una autorización en curso.");return;}
        AuthorizationRequest.Builder b=AuthorizationRequest.builder().setRequestedScopes(Arrays.asList(new Scope(EVENTS),new Scope(LIST)));
        if(!interactive&&!account().isEmpty())b.setAccount(new android.accounts.Account(account(),"com.google"));
        Identity.getAuthorizationClient(activity).authorize(b.build()).addOnSuccessListener(r->deliver(r,interactive,done)).addOnFailureListener(e->done.fail("No se pudo autorizar Google. Verifica la credencial Android, SHA-1 y usuario de prueba. "+(e instanceof com.google.android.gms.common.api.ApiException?"Código "+((com.google.android.gms.common.api.ApiException)e).getStatusCode():"")));
    }
    void result(int result,Intent data){
        Done<String> done=pending;pending=null;if(done==null)return;
        if(result!=Activity.RESULT_OK||data==null){done.fail("Autorización cancelada.");return;}
        try{deliver(Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data),false,done);}catch(Exception e){done.fail("Google no pudo completar la autorización.");}
    }
    static final class BookingConflict extends IOException {BookingConflict(String details){super("BOOKING_CONFLICT:"+details);}}
    private static final class HttpError extends IOException {final int code;HttpError(int c){super("Google Calendar respondió HTTP "+c+".");code=c;}}
    <T> void run(boolean interactive,Work<T> work,Done<T> done){
        authorize(interactive,new Done<String>(){public void fail(String m){done.fail(m);}public void ok(String access){
            new Thread(()->{try{T value=work.run(access);activity.runOnUiThread(()->{if(!activity.isDestroyed())done.ok(value);});}
            catch(Exception e){activity.runOnUiThread(()->{if(activity.isDestroyed())return;if((e instanceof HttpError&&((HttpError)e).code==401)||(e instanceof CentralBookings.ServerError&&((CentralBookings.ServerError)e).status==401)){token="";tokenAt=0;}done.fail(e instanceof BookingConflict?e.getMessage():e instanceof SecurityException?"La cuenta o el calendario autorizado no coincide. Vuelve a conectar con Google.":e instanceof HttpError||e instanceof CentralBookings.ServerError?e.getMessage():"No se pudo consultar Google Calendar. Comprueba la conexión y vuelve a intentar.");});}},"GoogleCalendar-API").start();
        }});
    }
    private static String enc(String s){return UriEncoder.encode(s);}
    private static final class UriEncoder {static String encode(String s){return android.net.Uri.encode(s);}}
    private JSONObject request(String token,String method,String path,JSONObject data)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+path).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(15000);c.setRequestMethod(method);
            c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/json");
            if(data!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=UTF-8");try(OutputStream out=c.getOutputStream()){out.write(data.toString().getBytes(StandardCharsets.UTF_8));}}
            int code=c.getResponseCode();if(code<200||code>=300)throw new HttpError(code);if(code==204)return new JSONObject();
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>8*1024*1024)throw new IOException("Response too large");out.write(buf,0,n);}return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));}
        }finally{c.disconnect();}
    }
    List<Cal> calendars(String access)throws Exception{
        ArrayList<Cal> list=new ArrayList<>();String page="";
        do{JSONObject j=request(access,"GET","users/me/calendarList?maxResults=250&showHidden=true"+(page.isEmpty()?"":"&pageToken="+enc(page)),null);JSONArray items=j.optJSONArray("items");if(items!=null)for(int i=0;i<items.length();i++){Cal c=new Cal(items.getJSONObject(i));if(!c.id.isEmpty()&&(c.writable()||c.primary))list.add(c);}page=j.optString("nextPageToken");}while(!page.isEmpty());
        list.sort(Comparator.comparingInt((Cal c)->c.primary?0:1).thenComparing(c->c.name,String.CASE_INSENSITIVE_ORDER));return list;
    }
    List<JSONObject> events(String access,String id,long from,long to)throws Exception{
        ArrayList<JSONObject> list=new ArrayList<>();String page="";
        do{JSONObject j=request(access,"GET","calendars/"+enc(id)+"/events?singleEvents=true&showDeleted=false&orderBy=startTime&maxResults=2500&timeMin="+enc(Instant.ofEpochMilli(from).toString())+"&timeMax="+enc(Instant.ofEpochMilli(to).toString())+(page.isEmpty()?"":"&pageToken="+enc(page)),null);JSONArray items=j.optJSONArray("items");if(items!=null)for(int i=0;i<items.length();i++)list.add(items.getJSONObject(i));page=j.optString("nextPageToken");}while(!page.isEmpty());
        return list;
    }
    JSONObject create(String access,String id,String eventId,long from,long to,String title,String location,String description)throws Exception{
        JSONObject payload=new JSONObject().put("id",eventId).put("summary",title).put("location",location).put("description",description)
            .put("start",new JSONObject().put("dateTime",Instant.ofEpochMilli(from).toString()).put("timeZone","America/El_Salvador"))
            .put("end",new JSONObject().put("dateTime",Instant.ofEpochMilli(to).toString()).put("timeZone","America/El_Salvador"))
            .put("reminders",new JSONObject().put("useDefault",false).put("overrides",new JSONArray().put(new JSONObject().put("method","popup").put("minutes",1440)).put(new JSONObject().put("method","popup").put("minutes",120)).put(new JSONObject().put("method","popup").put("minutes",30))));
        String path="calendars/"+enc(id)+"/events";
        try{return request(access,"POST",path,payload);}catch(HttpError e){if(e.code!=409)throw e;JSONObject existing=request(access,"GET",path+"/"+enc(eventId),null);if(!title.equals(existing.optString("summary"))||!description.equals(existing.optString("description"))||!location.equals(existing.optString("location"))||Instant.parse(existing.getJSONObject("start").getString("dateTime")).toEpochMilli()!=from||Instant.parse(existing.getJSONObject("end").getString("dateTime")).toEpochMilli()!=to)throw e;return existing;}
    }
    static String reminderMessage(JSONObject event){
        JSONObject r=event.optJSONObject("reminders");JSONArray overrides=r==null?null:r.optJSONArray("overrides");
        Set<Integer> found=new HashSet<>();if(overrides!=null)for(int i=0;i<overrides.length();i++){JSONObject x=overrides.optJSONObject(i);if(x!=null&&"popup".equals(x.optString("method")))found.add(x.optInt("minutes",-1));}
        return found.containsAll(Arrays.asList(1440,120,30))?"Recordatorios configurados para un día, dos horas y treinta minutos antes del viaje.":"Revisa los recordatorios en Google Calendar; no se confirmaron los tres avisos.";
    }
    static long millis(JSONObject j,ZoneId zone)throws Exception{
        if(j.has("dateTime"))return OffsetDateTime.parse(j.getString("dateTime")).toInstant().toEpochMilli();
        return LocalDate.parse(j.getString("date")).atStartOfDay(zone).toInstant().toEpochMilli();
    }
}
