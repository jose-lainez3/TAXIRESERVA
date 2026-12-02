package com.taxisurfcity.agenda;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.speech.RecognizerIntent;
import android.speech.RecognitionListener;
import android.speech.SpeechRecognizer;
import android.content.pm.PackageManager;
import android.Manifest;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.speech.tts.UtteranceProgressListener;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

final class VoiceBookingDialog {
    static final int REQUEST_CODE=74, MICROPHONE_PERMISSION=75;
    interface Host {void submit(VoiceBookingDialog chat,VoiceBookingFlow flow);void query(VoiceBookingDialog chat,AgendaAssistant.Query query,String text);void clipboard(VoiceBookingDialog chat); }
    private final Activity activity;
    private final Host host;
    private final ZoneId zone=ZoneId.of("America/El_Salvador");
    private final Handler handler=new Handler(Looper.getMainLooper());
    private VoiceBookingFlow flow=new VoiceBookingFlow();
    private AgendaAssistant.Query previousQuery;
    private boolean querying=false;
    private final org.json.JSONArray generalHistory=new org.json.JSONArray();
    private boolean cloudAllowed=false;
    private final String assistantName;
    private final Dialog dialog;
    private final LinearLayout messages;
    private final ScrollView scroll;
    private final EditText input;
    private final VoiceOrb mic;
    private final Button send;
    private final VoiceWave wave;
    private final TextView voiceHint;
    private TextToSpeech tts;
    private boolean choosingVoice=false;
    private Voice defaultSpanishVoice;
    private boolean ready=false,closed=false,listening=false,autoPending=false,foreground=true,external=false,permissionPending=false,permissionDenied=false;
    private SpeechRecognizer recognizer;
    private int listenGeneration=0,silentRetries=0,busyRetries=0;
    private boolean resumeListening=false;
    private long lastVoiceActivity=0;
    private String deferredAnswer=null;
    private final TextView voiceState;
    private int generation=0;
    private String pendingSpeech="";
    VoiceBookingDialog(Activity a,Host h,String assistantName,String initialRequest,Runnable onClosed){
        activity=a;host=h;this.assistantName=assistantName;dialog=new Dialog(a);
        LinearLayout root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(16),dp(18),dp(12));root.setBackgroundColor(0xff10241f);
        LinearLayout heading=new LinearLayout(a);heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=label(assistantName+" · Asistente de voz",22,0xffedc16b);title.setTypeface(null,Typeface.BOLD);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button close=new Button(a);close.setText("Cerrar");close.setAllCaps(false);close.setTextColor(0xffedc16b);close.setBackground(makeBg(0xff243e35,16));close.setOnClickListener(v->dialog.dismiss());heading.addView(close);root.addView(heading);
        LinearLayout voiceRow=new LinearLayout(a);voiceRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView subtitle=label("Asistente personal · en línea cuando lo necesites",13,0xffb8cec5);voiceRow.addView(subtitle,new LinearLayout.LayoutParams(0,-2,1));
        Button voiceButton=new Button(a);voiceButton.setText("Cambiar voz");voiceButton.setAllCaps(false);voiceButton.setTextColor(0xffedc16b);voiceButton.setBackground(makeBg(0xff243e35,16));voiceButton.setOnClickListener(v->chooseVoice());root.addView(voiceRow);LinearLayout.LayoutParams voiceParams=new LinearLayout.LayoutParams(-1,dp(48));voiceParams.topMargin=dp(6);root.addView(voiceButton,voiceParams);
        scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);messages=new LinearLayout(a);messages.setOrientation(LinearLayout.VERTICAL);scroll.addView(messages);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);panel.setGravity(Gravity.CENTER_HORIZONTAL);panel.setPadding(dp(4),dp(8),dp(4),dp(12));root.addView(panel,new LinearLayout.LayoutParams(-1,-2));
        wave=new VoiceWave(a);panel.addView(wave,new LinearLayout.LayoutParams(dp(210),dp(70)));
        mic=new VoiceOrb(a);mic.setContentDescription("Activar micrófono");mic.setOnClickListener(v->rearm());LinearLayout.LayoutParams orbParams=new LinearLayout.LayoutParams(dp(66),dp(66));orbParams.topMargin=dp(4);panel.addView(mic,orbParams);
        voiceState=label("Preparando conversación…",16,0xffedc16b);voiceState.setGravity(Gravity.CENTER);voiceState.setTypeface(null,Typeface.BOLD);LinearLayout.LayoutParams statusParams=new LinearLayout.LayoutParams(-1,-2);statusParams.topMargin=dp(10);panel.addView(voiceState,statusParams);
        voiceHint=label("No necesitas pulsar ningún botón.",13,0xffb8cec5);voiceHint.setGravity(Gravity.CENTER);LinearLayout.LayoutParams hintParams=new LinearLayout.LayoutParams(-1,-2);hintParams.topMargin=dp(5);panel.addView(voiceHint,hintParams);
        LinearLayout controls=new LinearLayout(a);controls.setGravity(Gravity.CENTER_VERTICAL);
        input=new EditText(a);input.setSingleLine(false);input.setMaxLines(3);input.setTextColor(Color.WHITE);input.setHintTextColor(0xffb8cec5);input.setTextSize(14);input.setHint("Escribe si prefieres…");controls.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        send=new Button(a);send.setText("Enviar");send.setAllCaps(false);send.setTextColor(0xffedc16b);send.setBackground(makeBg(0xff243e35,16));send.setOnClickListener(v->{String s=input.getText().toString().trim();if(!s.isEmpty()){input.setText("");stopNative();answer(s);}});LinearLayout.LayoutParams sendParams=new LinearLayout.LayoutParams(dp(80),dp(44));sendParams.leftMargin=dp(8);controls.addView(send,sendParams);root.addView(controls);
        dialog.setContentView(root);dialog.setOnDismissListener(d->{shutdown();onClosed.run();});dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-1);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}
        boolean initial=initialRequest!=null&&!initialRequest.trim().isEmpty();
        String welcome=AgendaAssistant.greeting(LocalDateTime.now(zone),assistantName);
        if(!initial){bubble(welcome,false);pendingSpeech=welcome;autoPending=true;}
        tts=new TextToSpeech(a,status->handler.post(()->{
            if(closed||tts==null)return;
            if(status==TextToSpeech.SUCCESS){
                int lang=tts.setLanguage(new Locale("es","SV"));if(lang<0)lang=tts.setLanguage(new Locale("es","ES"));ready=lang>=0;
                if(ready){
                    defaultSpanishVoice=tts.getVoice();applyVoiceProfile();
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                        @Override public void onStart(String id){}
                        @Override public void onDone(String id){handler.post(()->speechEnded(id));}
                        @Override public void onError(String id){handler.post(()->speechEnded(id));}
                    });
                    if(!pendingSpeech.isEmpty())speak(pendingSpeech,autoPending);
                }
            }
            if(!ready&&autoPending){autoPending=false;listen();}
        }));
        handler.postDelayed(()->{if(!closed&&!ready&&autoPending){autoPending=false;listen();}},3500);
        if(initial)handler.post(()->answer(initialRequest));
    }
    boolean active(){return !closed&&dialog.isShowing();}
    void close(){if(dialog.isShowing())dialog.dismiss();else shutdown();}
    private int dp(int x){return Math.round(x*activity.getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size,int color){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private void bubble(String text,boolean user){
        TextView t=label(text,16,Color.WHITE);t.setPadding(dp(13),dp(10),dp(13),dp(10));GradientDrawable bg=new GradientDrawable();bg.setColor(user?0xff3f6555:0xff243e35);bg.setCornerRadius(dp(14));t.setBackground(bg);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.gravity=user?Gravity.END:Gravity.START;if(!user)p.width=-1;p.setMargins(0,dp(8),0,0);t.setMaxWidth(Math.max(dp(180),activity.getResources().getDisplayMetrics().widthPixels-dp(72)));messages.addView(t,p);scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }
    private android.content.SharedPreferences voicePreferences(){return activity.getSharedPreferences("voice_style",Context.MODE_PRIVATE);}
    private List<Voice> spanishVoices(){
        List<Voice> list=new ArrayList<>();
        if(tts==null)return list;
        Set<Voice> voices=tts.getVoices();
        if(voices!=null)for(Voice v:voices)if(v!=null&&"es".equals(v.getLocale().getLanguage())&&(v.getFeatures()==null||!v.getFeatures().contains("notInstalled")))list.add(v);
        list.sort(Comparator.comparingInt((Voice v)->v.isNetworkConnectionRequired()?1:0).thenComparing(Comparator.comparingInt(Voice::getQuality).reversed()).thenComparing(v->v.getLocale().toLanguageTag()).thenComparing(Voice::getName));
        return list;
    }
    private void applyVoiceProfile(){
        if(tts==null)return;
        String selected=voicePreferences().getString("voice_name","");
        if(defaultSpanishVoice!=null)tts.setVoice(defaultSpanishVoice);
        if(!selected.isEmpty())for(Voice v:spanishVoices())if(selected.equals(v.getName())){tts.setVoice(v);break;}
        boolean cinematic=voicePreferences().getBoolean("cinematic",true);
        tts.setPitch(cinematic?0.82f:1.0f);tts.setSpeechRate(cinematic?0.90f:0.93f);
    }
    private void chooseVoice(){
        if(!active()||!ready||tts==null){Toast.makeText(activity,"El motor de voz todavía no está disponible.",Toast.LENGTH_SHORT).show();return;}
        if(querying||external||permissionPending||flow.step==VoiceBookingFlow.Step.SAVING||choosingVoice)return;
        choosingVoice=true;autoPending=false;generation++;stopNative();tts.stop();state("Seleccionando voz…");
        android.content.SharedPreferences prefs=voicePreferences();
        List<Voice> voices=spanishVoices();
        ArrayList<String> names=new ArrayList<>(),ids=new ArrayList<>();
        names.add("Voz predeterminada de Android");ids.add("");
        int selected=0;String current=prefs.getString("voice_name","");
        for(Voice v:voices){
            String country=v.getLocale().getDisplayCountry(new Locale("es"));if(country.isEmpty())country="Español";
            names.add(country+" · "+v.getName()+(v.isNetworkConnectionRequired()?" · requiere internet":" · local"));ids.add(v.getName());
            if(current.equals(v.getName()))selected=ids.size()-1;
        }
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(18),dp(8),dp(18),dp(8));
        TextView description=label("Perfil cinematográfico inspirado en un asistente futurista. El timbre depende de la voz instalada; escucha las opciones para elegir una voz masculina si está disponible.",14,0xffb8cec5);content.addView(description);
        Switch style=new Switch(activity);style.setText("Estilo JARVIS: grave y pausado");style.setChecked(prefs.getBoolean("cinematic",true));content.addView(style);
        Spinner selector=new Spinner(activity);ArrayAdapter<String> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,names);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);selector.setAdapter(adapter);selector.setSelection(selected);content.addView(selector);
        final boolean[] preview={false};
        AlertDialog picker=new AlertDialog.Builder(activity).setTitle("Voz del asistente").setView(content).setNegativeButton("Cancelar",null).setPositiveButton("Guardar y escuchar",(x,w)->{
            int i=selector.getSelectedItemPosition();if(i<0||i>=ids.size())i=0;
            prefs.edit().putString("voice_name",ids.get(i)).putBoolean("cinematic",style.isChecked()).apply();applyVoiceProfile();preview[0]=true;
        }).create();
        picker.setOnDismissListener(x->{choosingVoice=false;if(!active()||!foreground)return;if(preview[0])speak("A su disposición. Estoy listo para consultar su agenda y gestionar sus reservas.",canListen());else if(canListen())scheduleListen(450);});
        picker.show();
    }
    private boolean canListen(){return !choosingVoice&&!querying&&active()&&foreground&&!activity.isFinishing()&&!activity.isDestroyed()&&flow.step!=VoiceBookingFlow.Step.SAVING&&flow.step!=VoiceBookingFlow.Step.FINISHED;}
    private void state(String text){
        if(closed)return;voiceState.setText(text);
        boolean hearing=text.startsWith("Escuchando")||text.startsWith("Activando")||text.startsWith("Volviendo");
        boolean speaking=text.startsWith("Asistente hablando");
        boolean thinking=text.startsWith("Analizando")||text.startsWith("Consultando");
        wave.mode=hearing?1:speaking?2:thinking?3:0;wave.invalidate();mic.invalidate();
        voiceHint.setText(thinking?"Estoy preparando una respuesta. El micrófono está pausado.":hearing?"No necesitas pulsar ningún botón.":speaking?"El micrófono se activará al terminar.":flow.step==VoiceBookingFlow.Step.FINISHED?"Puedes cerrar esta conversación.":querying?"Consultando información…":flow.step==VoiceBookingFlow.Step.SAVING?"Validando el horario de tu viaje.":"Pulsa el micrófono o escribe para continuar.");
    }
    private GradientDrawable makeBg(int color,int radius){GradientDrawable shape=new GradientDrawable();shape.setColor(color);shape.setCornerRadius(dp(radius));return shape;}
    private final class VoiceWave extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float[] bars={.12f,.25f,.43f,.62f,.35f,.83f,.56f,.94f,.47f,.66f,.28f,.48f,.19f,.12f};
        int mode=0;float level=.35f;
        VoiceWave(Context context){super(context);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float spacing=getWidth()/16f,center=getHeight()/2f,now=SystemClock.uptimeMillis()/260f;
            paint.setColor(0xffedc16b);paint.setAlpha(mode==0?100:mode==3?165:255);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(dp(4));
            for(int i=0;i<bars.length;i++){
                float pulse=mode==0?.36f:(.76f+.24f*(float)Math.sin(now+i*.67f))*(mode==1?.65f+.35f*level:1f);
                float half=Math.max(dp(2),bars[i]*getHeight()*.39f*pulse);
                float x=getWidth()/2f+(i-(bars.length-1)/2f)*spacing;
                canvas.drawLine(x,center-half,x,center+half,paint);
            }
            if(mode!=0&&active()&&foreground)postInvalidateDelayed(45);
        }
    }
    private final class VoiceOrb extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        VoiceOrb(Context context){super(context);setClickable(true);setFocusable(true);}
        @Override public void setEnabled(boolean enabled){super.setEnabled(enabled);invalidate();}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);float cx=getWidth()/2f,cy=getHeight()/2f,r=Math.min(cx,cy);
            paint.setStyle(Paint.Style.FILL);paint.setColor(isEnabled()?0xffedc16b:0xff527064);canvas.drawCircle(cx,cy,r-dp(2),paint);
            paint.setColor(0xff10241f);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(3));paint.setStrokeCap(Paint.Cap.ROUND);
            float unit=r/32f;
            canvas.drawRoundRect(new RectF(cx-4.5f*unit,cy-13*unit,cx+4.5f*unit,cy+3*unit),5*unit,5*unit,paint);
            canvas.drawArc(new RectF(cx-10*unit,cy-8*unit,cx+10*unit,cy+10*unit),0,180,false,paint);
            canvas.drawLine(cx,cy+10*unit,cx,cy+15*unit,paint);canvas.drawLine(cx-5*unit,cy+15*unit,cx+5*unit,cy+15*unit,paint);
        }
    }
    private void speak(String text,boolean follow){
        if(closed)return;stopNative();pendingSpeech=text;autoPending=follow;
        if(!foreground){autoPending=false;return;}
        state("Asistente hablando…");
        if(!ready){if(follow){autoPending=false;scheduleListen(500);}else state("Respuesta del asistente");return;}
        String id=Integer.toString(++generation);int r=tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,id);
        if(r==TextToSpeech.ERROR){speechEnded(id);return;}
        // Some device TTS engines omit the completion callback. Check speech state as a fallback.
        if(follow)handler.postDelayed(()->watchSpeech(id,0),Math.max(1800,text.length()*45L));
    }
    private void watchSpeech(String id,int attempts){
        if(closed||!foreground||!autoPending||!id.equals(Integer.toString(generation)))return;
        if(tts==null||!tts.isSpeaking()){speechEnded(id);return;}
        if(attempts>=60){autoPending=false;state("Pulsa Hablar cuando termine la respuesta");return;}
        handler.postDelayed(()->watchSpeech(id,attempts+1),500);
    }
    private void speechEnded(String id){
        if(closed||!foreground||!id.equals(Integer.toString(generation)))return;
        if(autoPending){autoPending=false;scheduleListen(450);}
        else state(flow.step==VoiceBookingFlow.Step.SAVING?"Comprobando disponibilidad…":flow.step==VoiceBookingFlow.Step.FINISHED?"Conversación finalizada":"Pulsa Hablar o escribe");
    }
    private void scheduleListen(long delay){
        final int turn=generation;
        handler.postDelayed(()->{if(turn==generation&&canListen())listen();},delay);
    }
    private void ask(String s,boolean follow){bubble(s,false);speak(s,follow);}
    void rearm(){if(!canListen()||permissionPending||external)return;silentRetries=0;busyRetries=0;permissionDenied=false;autoPending=false;generation++;stopNative();if(tts!=null)tts.stop();scheduleListen(650);}
    private void listen(){
        if(!canListen()||listening||external||permissionPending)return;
        if(WakeListener.microphoneInUse()){state("Liberando micrófono de activación…");if(busyRetries++<12)scheduleListen(500);else state("Micrófono ocupado. Pulsa el micrófono para reintentar.");return;}
        if(tts!=null&&tts.isSpeaking()){scheduleListen(500);return;}
        autoPending=false;pendingSpeech="";generation++;
        if(activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            if(permissionDenied){state("Micrófono no autorizado · escribe o pulsa Hablar");return;}
            permissionPending=true;state("Autoriza el micrófono para conversar");
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MICROPHONE_PERMISSION);return;
        }
        if(!SpeechRecognizer.isRecognitionAvailable(activity)){externalListen();return;}
        final int attempt=++listenGeneration;
        try{
            recognizer=SpeechRecognizer.createSpeechRecognizer(activity);
            recognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle params){if(attempt==listenGeneration){busyRetries=0;lastVoiceActivity=SystemClock.elapsedRealtime();state("Escuchando… habla ahora");}}
                public void onBeginningOfSpeech(){if(attempt==listenGeneration){lastVoiceActivity=SystemClock.elapsedRealtime();state("Escuchando tu respuesta…");}}
                public void onRmsChanged(float rms){if(attempt==listenGeneration){wave.level=Math.max(0f,Math.min(1f,(rms+2f)/12f));}}
                public void onBufferReceived(byte[] buffer){}
                public void onEndOfSpeech(){if(attempt==listenGeneration)state("Interpretando respuesta…");}
                public void onPartialResults(Bundle results){if(attempt==listenGeneration){lastVoiceActivity=SystemClock.elapsedRealtime();state("Escuchando… puedes continuar hablando");}}
                public void onEvent(int eventType,Bundle params){}
                public void onResults(Bundle results){
                    if(attempt!=listenGeneration||!active())return;
                    ArrayList<String> words=results==null?null:results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    stopNative();
                    if(words!=null&&!words.isEmpty()&&!words.get(0).trim().isEmpty()){silentRetries=0;answer(words.get(0));}
                    else recognitionError(SpeechRecognizer.ERROR_NO_MATCH);
                }
                public void onError(int error){if(attempt!=listenGeneration||!active())return;stopNative();recognitionError(error);}
            });
            Intent i=recognitionIntent();
            listening=true;lastVoiceActivity=SystemClock.elapsedRealtime();state("Activando micrófono…");recognizer.startListening(i);handler.postDelayed(()->watchRecognition(attempt),25000L);
        }catch(Exception e){stopNative();externalListen();}
    }
    private void watchRecognition(int attempt){
        if(attempt!=listenGeneration||!listening||!canListen())return;
        if(SystemClock.elapsedRealtime()-lastVoiceActivity<25000L){handler.postDelayed(()->watchRecognition(attempt),10000L);return;}
        stopNative();recognitionError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT);
    }
    private Intent recognitionIntent(){
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-US");i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3);i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT,"TaxiReserva · habla ahora");return i;
    }
    private void stopNative(){
        listenGeneration++;
        if(recognizer!=null){try{recognizer.cancel();recognizer.destroy();}catch(Exception ignored){}recognizer=null;}
        if(!external)listening=false;
    }
    private void recognitionError(int code){
        if(!canListen())return;
        if(code==SpeechRecognizer.ERROR_RECOGNIZER_BUSY||code==SpeechRecognizer.ERROR_AUDIO||code==SpeechRecognizer.ERROR_CLIENT){
            if(busyRetries++<4){state("Recuperando el micrófono…");scheduleListen(1000L*busyRetries);return;}
            state("No se pudo recuperar el micrófono. Pulsa Hablar o escribe.");return;
        }
        if(code==SpeechRecognizer.ERROR_NO_MATCH||code==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){
            // Continue only while the visible chat is open, with a pause after repeated silence.
            silentRetries=Math.min(silentRetries+1,8);state("Volviendo a escuchar…");scheduleListen(silentRetries<=2?750:3000);return;
        }
        if(code==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS){permissionDenied=true;state("Micrófono no autorizado. Revisa los permisos o escribe.");return;}
        // Fall back to the installed Android dictation UI if native recognition is unsupported.
        externalListen();
    }
    private void externalListen(){
        if(!canListen()||external)return;
        try{external=true;listening=true;state("Escuchando con el dictado del sistema…");activity.startActivityForResult(recognitionIntent(),REQUEST_CODE);}
        catch(Exception e){external=false;listening=false;state("No hay dictado disponible. Puedes escribir.");}
    }
    void result(int code,Intent data){
        external=false;listening=false;if(!active())return;
        ArrayList<String> words=code==Activity.RESULT_OK&&data!=null?data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS):null;
        if(words!=null&&!words.isEmpty()){silentRetries=0;if(foreground)answer(words.get(0));else deferredAnswer=words.get(0);}
        else state("Dictado pausado. Pulsa Hablar o escribe para continuar.");
    }
    void permissionResult(int[] grants){
        permissionPending=false;if(!active())return;
        permissionDenied=grants.length==0||grants[0]!=PackageManager.PERMISSION_GRANTED;
        if(permissionDenied){state("Micrófono no autorizado. Puedes escribir.");return;}
        autoPending=true;if(foreground){autoPending=false;scheduleListen(450);}
    }
    void resumed(){
        if(!active())return;foreground=true;
        if(deferredAnswer!=null){String s=deferredAnswer;deferredAnswer=null;answer(s);}
        else if((autoPending||resumeListening)&&!permissionPending&&!external){autoPending=false;resumeListening=false;silentRetries=0;busyRetries=0;if(canListen())scheduleListen(750);}
    }
    void paused(){
        resumeListening=canListen()&&!external&&!permissionPending;foreground=false;if(external||permissionPending)return;
        autoPending=false;generation++;stopNative();if(tts!=null)tts.stop();state("Conversación pausada · pulsa Hablar para continuar");
    }
    private void answer(String s){
        if(!active()||!foreground||external||querying||flow.step==VoiceBookingFlow.Step.SAVING||flow.step==VoiceBookingFlow.Step.FINISHED)return;
        autoPending=false;generation++;stopNative();silentRetries=0;if(tts!=null)tts.stop();bubble(s,true);
        LocalDateTime now=LocalDateTime.now(zone);
        String n=AgendaAssistant.norm(s);
        if(flow.step==VoiceBookingFlow.Step.REQUEST&&ClipboardCommand.matches(s)){host.clipboard(this);return;}
        if(n.matches("no gracias|nada mas|eso es todo|cerrar|salir|hasta luego")){dialog.dismiss();return;}
        if(n.matches("gracias|muchas gracias|perfecto gracias")){ask("Con gusto. Estoy a tu disposición.",true);return;}
        if(n.matches("olvida la conversacion|borra el contexto|desactiva la ia externa")){while(generalHistory.length()>0)generalHistory.remove(0);cloudAllowed=false;queryResult("He borrado el contexto temporal de esta sesión y desactivado el permiso de IA externa.");return;}
        boolean drafting=flow.step!=VoiceBookingFlow.Step.REQUEST;
        if(!drafting){String reply=AgendaAssistant.smallTalk(s,assistantName,now);if(reply==null)reply=AgendaAssistant.calculate(s);if(reply!=null){queryResult(reply);return;}}
        AgendaAssistant.Query q=AgendaAssistant.parse(s,now,previousQuery,drafting);
        if(!drafting&&q!=null&&q.kind==AgendaAssistant.Kind.GENERAL&&AgendaAssistant.booking(s,now.toLocalDate()))q=null;
        if(q!=null){
            if(q.calendar())previousQuery=q;
            if(!q.calendar()&&q.kind!=AgendaAssistant.Kind.GENERAL){queryResult(AgendaAssistant.local(q,now,assistantName));return;}
            querying=true;mic.setEnabled(false);send.setEnabled(false);state(q.kind==AgendaAssistant.Kind.GENERAL?"Analizando tu pregunta…":"Consultando agenda…");host.query(this,q,s);return;
        }
        if(!drafting&&!AgendaAssistant.booking(s,now.toLocalDate())){
            ask("Dime qué quieres consultar o indica los datos del viaje. "+AgendaAssistant.HELP,true);return;
        }
        boolean confirmed=flow.accept(s,now);
        if(confirmed){mic.setEnabled(false);send.setEnabled(false);ask(flow.prompt(),false);host.submit(this,flow);return;}
        if(flow.step==VoiceBookingFlow.Step.FINISHED){ask("Reserva cancelada. No se guardó nada.",false);mic.setEnabled(false);send.setEnabled(false);return;}
        ask(flow.prompt(),true);
    }
    void conflict(String detail){if(!active())return;flow.conflict();mic.setEnabled(true);send.setEnabled(true);ask("No puedo agendar ese horario. "+detail.trim().replace("\n• "," ").replace("• ","")+" Elige otro horario. "+flow.prompt(),true);}
    void retry(String msg){if(!active())return;flow.retryConfirmation();mic.setEnabled(true);send.setEnabled(true);ask(msg+" "+flow.prompt(),true);}
    void finish(String msg){if(!active())return;flow=new VoiceBookingFlow();mic.setEnabled(true);send.setEnabled(true);ask(msg,true);}
    String assistantName(){return assistantName;}
    boolean cloudAllowed(){return cloudAllowed;}
    void allowCloud(){cloudAllowed=true;}
    org.json.JSONArray cloudHistory(){
        try{return new org.json.JSONArray(generalHistory.toString());}catch(Exception e){return new org.json.JSONArray();}
    }
    void generalResult(String question,String answer){
        if(!active())return;
        try{
            while(generalHistory.length()>=6){generalHistory.remove(0);generalHistory.remove(0);}
            generalHistory.put(new org.json.JSONObject().put("role","user").put("text",question.substring(0,Math.min(1200,question.length()))));
            generalHistory.put(new org.json.JSONObject().put("role","assistant").put("text",answer.substring(0,Math.min(1400,answer.length()))));
        }catch(Exception ignored){}
        queryResult(answer);
    }
    void queryResult(String message){
        if(!active())return;querying=false;mic.setEnabled(true);send.setEnabled(true);
        String next=flow.step==VoiceBookingFlow.Step.REQUEST?"":" Volviendo a la reserva: "+flow.prompt();
        ask(message+next,true);
    }
    private void shutdown(){if(closed)return;closed=true;wave.mode=0;stopNative();handler.removeCallbacksAndMessages(null);if(tts!=null){tts.stop();tts.shutdown();tts=null;}}
}
