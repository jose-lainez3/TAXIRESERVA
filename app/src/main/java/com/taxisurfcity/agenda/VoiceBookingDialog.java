package com.taxisurfcity.agenda;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.speech.RecognizerIntent;
import android.speech.RecognitionListener;
import android.speech.SpeechRecognizer;
import android.content.pm.PackageManager;
import android.Manifest;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

final class VoiceBookingDialog {
    static final int REQUEST_CODE=74, MICROPHONE_PERMISSION=75;
    interface Host {void submit(VoiceBookingDialog chat,VoiceBookingFlow flow);}
    private final Activity activity;
    private final Host host;
    private final ZoneId zone=ZoneId.of("America/El_Salvador");
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final VoiceBookingFlow flow=new VoiceBookingFlow();
    private final Dialog dialog;
    private final LinearLayout messages;
    private final ScrollView scroll;
    private final EditText input;
    private final Button mic,send;
    private TextToSpeech tts;
    private boolean ready=false,closed=false,listening=false,autoPending=false,foreground=true,external=false,permissionPending=false,permissionDenied=false;
    private SpeechRecognizer recognizer;
    private int listenGeneration=0,silentRetries=0;
    private String deferredAnswer=null;
    private final TextView voiceState;
    private int generation=0;
    private String pendingSpeech="";
    VoiceBookingDialog(Activity a,Host h){
        activity=a;host=h;dialog=new Dialog(a);
        LinearLayout root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(16),dp(18),dp(12));root.setBackgroundColor(0xff10241f);
        LinearLayout heading=new LinearLayout(a);heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=label("Asistente de voz",22,0xffedc16b);title.setTypeface(null,Typeface.BOLD);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button close=new Button(a);close.setText("Cerrar");close.setOnClickListener(v->dialog.dismiss());heading.addView(close);root.addView(heading);
        TextView subtitle=label("TaxiReserva · confirma antes de agendar",13,0xffb8cec5);root.addView(subtitle);
        voiceState=label("Preparando conversación…",14,0xffedc16b);root.addView(voiceState);
        scroll=new ScrollView(a);scroll.setFillViewport(true);messages=new LinearLayout(a);messages.setOrientation(LinearLayout.VERTICAL);scroll.addView(messages);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        input=new EditText(a);input.setSingleLine(false);input.setMaxLines(3);input.setTextColor(Color.WHITE);input.setHintTextColor(0xffb8cec5);input.setHint("Escribe si prefieres...");root.addView(input);
        LinearLayout controls=new LinearLayout(a);mic=new Button(a);mic.setText("🎙 Hablar");mic.setOnClickListener(v->{silentRetries=0;permissionDenied=false;listen();});send=new Button(a);send.setText("Enviar");send.setOnClickListener(v->{String s=input.getText().toString().trim();if(!s.isEmpty()){input.setText("");stopNative();answer(s);}});controls.addView(mic,new LinearLayout.LayoutParams(0,-2,1));controls.addView(send,new LinearLayout.LayoutParams(0,-2,1));root.addView(controls);
        dialog.setContentView(root);dialog.setOnDismissListener(d->shutdown());dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-1);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}
        String welcome=flow.prompt();bubble(welcome,false);pendingSpeech=welcome;autoPending=true;
        tts=new TextToSpeech(a,status->handler.post(()->{
            if(closed||tts==null)return;
            if(status==TextToSpeech.SUCCESS){
                int lang=tts.setLanguage(new Locale("es","SV"));if(lang<0)lang=tts.setLanguage(new Locale("es","ES"));ready=lang>=0;
                if(ready){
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
    }
    boolean active(){return !closed&&dialog.isShowing();}
    void close(){if(dialog.isShowing())dialog.dismiss();else shutdown();}
    private int dp(int x){return Math.round(x*activity.getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size,int color){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private void bubble(String text,boolean user){
        TextView t=label(text,16,Color.WHITE);t.setPadding(dp(13),dp(10),dp(13),dp(10));GradientDrawable bg=new GradientDrawable();bg.setColor(user?0xff3f6555:0xff243e35);bg.setCornerRadius(dp(14));t.setBackground(bg);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.gravity=user?Gravity.END:Gravity.START;p.setMargins(0,dp(8),0,0);t.setMaxWidth(Math.max(dp(180),activity.getResources().getDisplayMetrics().widthPixels-dp(72)));messages.addView(t,p);scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }
    private boolean canListen(){return active()&&foreground&&!activity.isFinishing()&&!activity.isDestroyed()&&flow.step!=VoiceBookingFlow.Step.SAVING&&flow.step!=VoiceBookingFlow.Step.FINISHED;}
    private void state(String text){if(!closed)voiceState.setText(text);}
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
    private void listen(){
        if(!canListen()||listening||external||permissionPending)return;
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
                public void onReadyForSpeech(Bundle params){if(attempt==listenGeneration)state("Escuchando… habla ahora");}
                public void onBeginningOfSpeech(){if(attempt==listenGeneration)state("Escuchando tu respuesta…");}
                public void onRmsChanged(float rms){}
                public void onBufferReceived(byte[] buffer){}
                public void onEndOfSpeech(){if(attempt==listenGeneration)state("Interpretando respuesta…");}
                public void onPartialResults(Bundle results){}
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
            listening=true;state("Activando micrófono…");recognizer.startListening(i);
        }catch(Exception e){stopNative();externalListen();}
    }
    private Intent recognitionIntent(){
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-SV");i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT,"TaxiReserva · habla ahora");return i;
    }
    private void stopNative(){
        listenGeneration++;
        if(recognizer!=null){try{recognizer.cancel();recognizer.destroy();}catch(Exception ignored){}recognizer=null;}
        if(!external)listening=false;
    }
    private void recognitionError(int code){
        if(!canListen())return;
        if(code==SpeechRecognizer.ERROR_NO_MATCH||code==SpeechRecognizer.ERROR_SPEECH_TIMEOUT||code==SpeechRecognizer.ERROR_RECOGNIZER_BUSY){
            if(silentRetries++<2){state("Volviendo a escuchar…");scheduleListen(750);return;}
            state("No escuché una respuesta. Pulsa Hablar o escribe.");return;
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
        else if(autoPending&&!permissionPending&&!external){autoPending=false;scheduleListen(450);}
    }
    void paused(){
        foreground=false;if(external||permissionPending)return;
        autoPending=false;generation++;stopNative();if(tts!=null)tts.stop();state("Conversación pausada · pulsa Hablar para continuar");
    }
    private void answer(String s){
        if(!active()||!foreground||external||flow.step==VoiceBookingFlow.Step.SAVING||flow.step==VoiceBookingFlow.Step.FINISHED)return;
        autoPending=false;generation++;stopNative();silentRetries=0;if(tts!=null)tts.stop();bubble(s,true);
        boolean confirmed=flow.accept(s,LocalDateTime.now(zone));
        if(confirmed){mic.setEnabled(false);send.setEnabled(false);ask(flow.prompt(),false);host.submit(this,flow);return;}
        if(flow.step==VoiceBookingFlow.Step.FINISHED){ask("Reserva cancelada. No se guardó nada.",false);mic.setEnabled(false);send.setEnabled(false);return;}
        ask(flow.prompt(),true);
    }
    void conflict(String detail){if(!active())return;flow.conflict();mic.setEnabled(true);send.setEnabled(true);ask("No puedo agendar ese horario. "+detail.trim().replace("\n• "," ").replace("• ","")+" Elige otro horario. "+flow.prompt(),true);}
    void retry(String msg){if(!active())return;flow.retryConfirmation();mic.setEnabled(true);send.setEnabled(true);ask(msg+" "+flow.prompt(),true);}
    void finish(String msg){if(!active())return;flow.step=VoiceBookingFlow.Step.FINISHED;mic.setEnabled(false);send.setEnabled(false);ask(msg,false);}
    private void shutdown(){if(closed)return;closed=true;stopNative();handler.removeCallbacksAndMessages(null);if(tts!=null){tts.stop();tts.shutdown();tts=null;}}
}
