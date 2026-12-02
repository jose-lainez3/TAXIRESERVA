package com.taxisurfcity.agenda;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.*;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONObject;

/** Receives only explicitly shared text. Never writes until the user confirms. */
public class QuickBookingActivity extends Activity {
    private static final int BG=0xff10241f,GOLD=0xffedc16b,INK=0xfff5f8f6,MUTED=0xffb8cec5;
    private static final int DICTATE=91;
    private static final ZoneId ZONE=ZoneId.of("America/El_Salvador");
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("EEE d MMM yyyy · HH:mm",new Locale("es","SV"));
    private android.content.SharedPreferences prefs;
    private GoogleCalendar google;
    private TripParser.Draft draft=new TripParser.Draft();
    private LinearLayout root,fields;
    private TextView status;
    private Button save,voice,check,paste;
    private boolean busy=false,saving=false,available=false,restoringWake=false,ambiguous=false,completed=false;
    private int revision=0,duration=60;
    private String raw="";
    private boolean clipboardPending,autoVoice,dictating,resumed,voicePromptPending;
    private android.speech.tts.TextToSpeech previewTts;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private boolean internalClipboard(){return this instanceof QuickClipboardActivity;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);prefs=getSharedPreferences("agenda",MODE_PRIVATE);google=new GoogleCalendar(this);
        if(!prefs.getBoolean("wa_experiment",true)){new AlertDialog.Builder(this).setMessage("Activa la integración experimental de WhatsApp en Ajustes de TaxiReserva.").setPositiveButton("Cerrar",(d,w)->finish()).setOnCancelListener(d->finish()).show();return;}
        setFinishOnTouchOutside(false);
        ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(20),dp(16),dp(20),dp(16));root.setBackgroundColor(BG);scroll.addView(root);setContentView(scroll);
        TextView heading=label("Reserva rápida · JARVIS",22,GOLD);heading.setTypeface(null,Typeface.BOLD);root.addView(heading);
        root.addView(label("Revisa el viaje sin abrir la agenda. Solo se guarda con tu confirmación.",13,MUTED));
        paste=button("Pegar / cambiar texto",()->editText());root.addView(paste);
        fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);root.addView(fields);
        status=label("",14,MUTED);status.setPadding(0,dp(8),0,dp(8));root.addView(status);
        check=button("Comprobar disponibilidad",()->verify());root.addView(check);
        save=button("Confirmar y agendar",()->commit());save.setTextColor(BG);save.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));root.addView(save);
        voice=button("Confirmar por voz",()->confirmVoice());root.addView(voice);
        root.addView(button("Cerrar y volver",()->{if(!saving)finish();else status.setText("Hay un guardado en curso. No repitas la reserva.");}));
        clipboardPending=internalClipboard()&&state==null;
        autoVoice=clipboardPending&&getIntent().getBooleanExtra("voice_confirmation",false);
        restoringWake=clipboardPending&&getIntent().getBooleanExtra("restore_wake",false);
        String shared=sharedText(getIntent());if(shared.length()>8000){render();status.setText("El texto es demasiado largo. Pega solo los datos del viaje.");return;}
        if(!shared.trim().isEmpty())parse(shared);else {render();status.setText("Pega el mensaje copiado o comparte texto desde WhatsApp.");}
    }
    @Override protected void onResume(){super.onResume();resumed=true;}
    @Override protected void onPause(){resumed=false;super.onPause();}
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(!focused||!clipboardPending||status==null||isFinishing())return;
        clipboardPending=false;
        // Android allows clipboard reads only once our visible window has focus.
        try{
            ClipboardManager cm=getSystemService(ClipboardManager.class);ClipData c=cm==null?null:cm.getPrimaryClip();
            StringBuilder text=new StringBuilder();
            if(c!=null)for(int n=0;n<c.getItemCount()&&n<30;n++){CharSequence t=c.getItemAt(n).getText();if(t!=null)text.append(t).append('\n');if(text.length()>8000)break;}
            String value=text.toString().trim();
            if(value.isEmpty()||value.length()>8000){status.setText("No hay texto copiado válido. Copia el mensaje de WhatsApp y vuelve a intentarlo.");autoVoice=false;return;}
            parse(value);
        }catch(RuntimeException e){status.setText("No se pudo leer el portapapeles. Pulsa Pegar / cambiar texto.");autoVoice=false;}
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(4),0,dp(4));return t;}
    private Button button(String title,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setOnClickListener(v->action.run());return b;}
    private static String sharedText(Intent i){
        if(i==null)return "";
        try{
            if(Intent.ACTION_PROCESS_TEXT.equals(i.getAction())){CharSequence s=i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);return s==null?"":s.toString();}
            if(Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())){
                ArrayList<CharSequence> texts=i.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT);if(texts!=null&&!texts.isEmpty()){StringBuilder b=new StringBuilder();for(CharSequence t:texts){if(t!=null)b.append(t).append('\n');if(b.length()>8000)break;}return b.toString();}
            }
            if(Intent.ACTION_SEND.equals(i.getAction())){CharSequence s=i.getCharSequenceExtra(Intent.EXTRA_TEXT);if(s!=null)return s.toString();}
            if(Intent.ACTION_SEND.equals(i.getAction())||Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())){ClipData c=i.getClipData();if(c!=null){StringBuilder b=new StringBuilder();for(int n=0;n<c.getItemCount()&&n<30;n++){CharSequence t=c.getItemAt(n).getText();if(t!=null)b.append(t).append('\n');if(b.length()>8000)break;}return b.toString();}}
        }catch(RuntimeException ignored){}
        return "";
    }
    private void parse(String value){raw=value;draft=QuickBookingText.parse(value,LocalDate.now(ZONE));changed();}
    private void changed(){available=false;revision++;render();if(complete())verify();else status.setText("Completa solo los datos marcados como pendientes. No se ha guardado nada.");}
    private String date(){return draft.date==null?"Pendiente":draft.date.toString();}
    private String time(){return draft.time==null?"Pendiente":draft.time.toString();}
    private String show(String v){return v.isEmpty()?"Pendiente":v;}
    private void field(String title,String value,Runnable action){Button b=button(title+": "+value+"  ›",()->{if(!busy&&!saving&&!completed)action.run();});b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);fields.addView(b);}
    private void render(){
        if(fields==null)return;fields.removeAllViews();
        field("Origen",show(draft.origin),()->editField(0));field("Destino",show(draft.destination),()->editField(1));
        field("Fecha",date(),()->pickDate());field("Hora",time(),()->pickTime());
        field("Pasajeros",show(draft.passengers),()->editField(2));field("Tarifa",draft.price.isEmpty()?"Pendiente (opcional)":"$"+draft.price,()->editField(3));
        field("Duración",duration+" min",()->pickDuration());
        boolean editable=!busy&&!saving&&!completed&&!ambiguous&&!dictating&&!voicePromptPending;
        paste.setEnabled(editable);check.setEnabled(editable&&complete());save.setEnabled(!busy&&!saving&&!completed&&!dictating&&!voicePromptPending&&available&&complete());voice.setEnabled(!busy&&!saving&&!completed&&!dictating&&!voicePromptPending&&available&&complete());
        for(int i=0;i<fields.getChildCount();i++)fields.getChildAt(i).setEnabled(editable);
    }
    private void editText(){
        if(busy||saving||ambiguous)return;
        EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);e.setMinLines(4);e.setText(raw);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Texto de la solicitud").setView(e).setNeutralButton("Pegar",null).setNegativeButton("Cancelar",null).setPositiveButton("Interpretar",null).create();d.show();
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{ClipboardManager cm=getSystemService(ClipboardManager.class);if(cm!=null&&cm.hasPrimaryClip()){ClipData c=cm.getPrimaryClip();if(c!=null&&c.getItemCount()>0){CharSequence t=c.getItemAt(0).getText();if(t!=null)e.setText(t);}}});
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String t=e.getText().toString().trim();if(t.isEmpty()||t.length()>8000){e.setError("Pega entre 1 y 8000 caracteres");return;}d.dismiss();parse(t);});
    }
    private void editField(int which){
        EditText e=new EditText(this);String[] names={"Origen","Destino","Pasajeros","Tarifa USD"};String[] vals={draft.origin,draft.destination,draft.passengers,draft.price};e.setInputType(which==2?InputType.TYPE_CLASS_NUMBER:which==3?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL:InputType.TYPE_CLASS_TEXT);e.setText(vals[which]);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(names[which]).setView(e).setNegativeButton("Cancelar",null).setPositiveButton("Aceptar",null).create();d.show();d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String s=e.getText().toString().trim();
            if(which<2&&!TripParser.validPlace(s)){e.setError("Indica un lugar válido");return;}
            if(which==2&&!validPassengers(s)){e.setError("Entre 1 y 100");return;}
            if(which==3&&!validPrice(s)){e.setError("Importe válido o vacío");return;}
            if(which==0)draft.origin=s;else if(which==1)draft.destination=s;else if(which==2)draft.passengers=s;else draft.price=s;d.dismiss();changed();
        });
    }
    private void pickDate(){LocalDate d=draft.date==null?LocalDate.now(ZONE):draft.date;new DatePickerDialog(this,(v,y,m,day)->{draft.date=LocalDate.of(y,m+1,day);changed();},d.getYear(),d.getMonthValue()-1,d.getDayOfMonth()).show();}
    private void pickTime(){LocalTime t=draft.time==null?LocalTime.now(ZONE).plusHours(1):draft.time;new TimePickerDialog(this,(v,h,m)->{draft.time=LocalTime.of(h,m);changed();},t.getHour(),t.getMinute(),true).show();}
    private void pickDuration(){String[] labels={"30 minutos","1 hora","1 hora y media","2 horas","3 horas","4 horas","6 horas"};int[] values={30,60,90,120,180,240,360};new AlertDialog.Builder(this).setTitle("Duración estimada del viaje").setItems(labels,(d,i)->{duration=values[i];changed();}).show();}
    private boolean validPassengers(String p){try{int n=Integer.parseInt(p);return n>=1&&n<=100;}catch(Exception ex){return false;}}
    private boolean validPrice(String p){return p.isEmpty()||p.matches("\\d{1,8}(?:\\.\\d{1,2})?");}
    private boolean complete(){return TripParser.validPlace(draft.origin)&&TripParser.validPlace(draft.destination)&&draft.date!=null&&draft.time!=null&&LocalDateTime.of(draft.date,draft.time).isAfter(LocalDateTime.now(ZONE))&&validPassengers(draft.passengers)&&validPrice(draft.price);}
    private long start(){return LocalDateTime.of(draft.date,draft.time).atZone(ZONE).toInstant().toEpochMilli();}
    private long end(){return LocalDateTime.of(draft.date,draft.time).plusMinutes(duration).atZone(ZONE).toInstant().toEpochMilli();}
    private String stamp(long t){return TIME.format(Instant.ofEpochMilli(t).atZone(ZONE));}
    private String endpoint(){return prefs.getString("booking_central","https://taxireserva-bookings.laineztaxi.workers.dev");}
    private String title(){return "Viaje | "+draft.origin+" → "+draft.destination;}
    private String desc(){return "Origen: "+draft.origin+"\nDestino: "+draft.destination+"\nPasajeros: "+draft.passengers+"\nTarifa: "+(draft.price.isEmpty()?"Pendiente":"$"+draft.price);}
    private String key(String account,String calendar,long a,long b,String title,String location,String desc){
        return "pending_google_"+UUID.nameUUIDFromBytes((account+"\n"+calendar+"\n"+a+"\n"+b+"\n"+title+"\n"+location+"\n"+desc).getBytes(StandardCharsets.UTF_8));
    }
    private boolean configured(){return google.enabled()&&!google.selected().isEmpty()&&!google.account().isEmpty()&&!endpoint().isEmpty();}
    private void identity(String token,String account,String calendar)throws Exception{
        boolean same=false,owner=false;for(GoogleCalendar.Cal c:google.calendars(token)){if(c.primary&&c.id.equals(account))same=true;if(c.id.equals(calendar)&&"owner".equals(c.role))owner=true;}if(!same||!owner)throw new SecurityException();
    }
    private void verify(){
        if(busy||saving||completed||!complete())return;
        available=false;if(!configured()){render();status.setText("Conecta Google Calendar y el servidor central en TaxiReserva antes de usar la reserva rápida.");return;}
        final int gen=revision;final long a=start(),b=end();final String account=google.account(),calendar=google.selected(),pending=prefs.getString(key(account,calendar,a,b,title(),draft.origin,desc()),"");
        busy=true;render();status.setText("Consultando Google Calendar…");
        google.run(false,token->{identity(token,account,calendar);StringBuilder conflicts=new StringBuilder();for(JSONObject j:google.events(token,calendar,a,b)){
            if("cancelled".equals(j.optString("status"))||(!pending.isEmpty()&&pending.equals(j.optString("id"))))continue;
            long x=GoogleCalendar.millis(j.getJSONObject("start"),ZONE),y=GoogleCalendar.millis(j.getJSONObject("end"),ZONE);
            if(BookingRules.overlaps(a,b,x,y))conflicts.append("\n• ").append(j.optString("summary","Evento")).append(" · ").append(stamp(x)).append(" – ").append(stamp(y));
        }return conflicts.toString();},new GoogleCalendar.Done<String>(){
            public void fail(String message){if(isFinishing())return;busy=false;render();status.setText(message);}
            public void ok(String conflicts){if(isFinishing())return;busy=false;available=gen==revision&&account.equals(google.account())&&calendar.equals(google.selected())&&conflicts.isEmpty();render();
                status.setText(available?(pending.isEmpty()?"Horario disponible en Google Calendar. Se comprobará otra vez al guardar.":"Existe un intento pendiente. Confirma para recuperar el resultado sin duplicarlo."):"Horario no disponible o calendario cambiado."+conflicts);
                if(available&&autoVoice&&pending.isEmpty()){autoVoice=false;promptVoice();}
            }
        });
    }
    private void commit(){
        if(!available||busy||saving||completed||!complete()||!configured())return;
        final long a=start(),b=end();final String account=google.account(),calendar=google.selected(),endpoint=endpoint(),title=title(),location=draft.origin,desc=desc(),key=key(account,calendar,a,b,title,location,desc);
        String id=prefs.getString(key,"");if(id.isEmpty()){id=UUID.randomUUID().toString().replace("-","");if(!prefs.edit().putString(key,id).commit()){status.setText("No se pudo registrar el intento local. No se guardó nada.");return;}}
        final String stable=id;saving=true;available=false;render();status.setText("Verificando y guardando mediante el servidor central…");
        google.run(false,token->{identity(token,account,calendar);if(!account.equals(google.account())||!calendar.equals(google.selected())||!endpoint.equals(endpoint()))throw new SecurityException();
            return CentralBookings.reserve(endpoint,token,calendar,stable,a,b,title,location,desc);
        },new GoogleCalendar.Done<JSONObject>(){
            public void fail(String msg){if(isFinishing())return;saving=false;
                if(msg.startsWith("BOOKING_CONFLICT:")){ambiguous=false;available=false;render();status.setText("Horario no disponible: "+msg.substring("BOOKING_CONFLICT:".length()));}
                else{ambiguous=true;available=true;render();status.setText("No se confirmó el resultado. Reintenta los mismos datos sin duplicarlos o revisa Google Calendar. "+msg);}
            }
            public void ok(JSONObject j){if(isFinishing())return;saving=false;completed=true;prefs.edit().remove(key).apply();render();
                status.setText("Reserva guardada correctamente.");
                new AlertDialog.Builder(QuickBookingActivity.this).setTitle("Viaje agendado").setMessage(title+"\n"+stamp(a)+"\n"+GoogleCalendar.reminderMessage(j)).setPositiveButton("Volver a WhatsApp",(d,w)->finish()).setOnCancelListener(d->finish()).show();
            }
        });
    }
    private void promptVoice(){
        if(!resumed||!hasWindowFocus()||!available||busy||saving||completed)return;
        if(WakeService.active()){restoringWake=true;WakeService.stop(this);}
        voicePromptPending=true;render();status.setText("Escucha el resumen y confirma por voz.");
        String summary="Viaje de "+draft.origin+" a "+draft.destination+", "+stamp(start())+", "+draft.passengers+" pasajeros, "+(draft.price.isEmpty()?"tarifa pendiente":draft.price+" dólares")+", duración "+duration+" minutos. Horario disponible. Di confirmar para agendar.";
        previewTts=new android.speech.tts.TextToSpeech(this,result->ui.post(()->{
            if(!voicePromptPending||isFinishing()||isDestroyed()||previewTts==null)return;
            if(result!=android.speech.tts.TextToSpeech.SUCCESS){endPrompt();return;}
            if(previewTts.setLanguage(new Locale("es","SV"))<0&&previewTts.setLanguage(new Locale("es","ES"))<0){endPrompt();return;}
            previewTts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener(){
                public void onStart(String id){}
                public void onDone(String id){ui.post(()->endPrompt());}
                public void onError(String id){ui.post(()->endPrompt());}
            });
            if(previewTts.speak(summary,android.speech.tts.TextToSpeech.QUEUE_FLUSH,null,"quick-summary")==android.speech.tts.TextToSpeech.ERROR)endPrompt();
        }));
        ui.postDelayed(()->{if(voicePromptPending){stopPreview();voicePromptPending=false;render();status.setText("Revisa el resumen y pulsa Confirmar por voz.");}},35000);
    }
    private void stopPreview(){if(previewTts!=null){previewTts.stop();previewTts.shutdown();previewTts=null;}}
    private void endPrompt(){if(!voicePromptPending)return;voicePromptPending=false;stopPreview();render();if(resumed&&hasWindowFocus()&&!isFinishing())confirmVoice();}
    private void confirmVoice(){
        if(!available||busy||saving||completed||dictating||voicePromptPending)return;
        dictating=true;render();
        if(WakeService.active()){restoringWake=true;WakeService.stop(this);}
        status.setText("Di «confirmar» para agendar o cancela el dictado.");
        new Handler(Looper.getMainLooper()).postDelayed(()->{if(isFinishing()||isDestroyed())return;try{
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-SV");i.putExtra(RecognizerIntent.EXTRA_PROMPT,"Di confirmar para agendar");startActivityForResult(i,DICTATE);
        }catch(Exception e){dictating=false;render();status.setText("Dictado no disponible. Usa el botón Confirmar y agendar.");}},700);
    }
    private void restoreWake(){if(restoringWake){restoringWake=false;if(WakeService.enabled(this)&&!WakeService.active())try{startForegroundService(new Intent(this,WakeService.class));}catch(Exception ignored){}}}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req!=DICTATE)return;
        dictating=false;render();
        ArrayList<String> words=result==RESULT_OK&&data!=null?data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS):null;
        if(words!=null&&!words.isEmpty()&&VoiceBookingFlow.norm(words.get(0)).matches("confirmar|confirma|confirmo|si confirmar|si confirma|si confirmo|confirmar reserva"))commit();else status.setText("No se confirmó la reserva. Puedes volver a intentarlo.");
    }
    @Override public void finish(){stopPreview();if(resumed)restoreWake();super.finish();}
    @Override protected void onDestroy(){ui.removeCallbacksAndMessages(null);stopPreview();super.onDestroy();}
    @Override public void onBackPressed(){if(saving){status.setText("Guardado en curso. No repitas la reserva.");return;}super.onBackPressed();}
}
