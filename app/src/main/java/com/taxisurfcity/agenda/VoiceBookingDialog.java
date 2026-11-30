package com.taxisurfcity.agenda;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

final class VoiceBookingDialog {
    static final int REQUEST_CODE=74;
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
    private boolean ready=false,closed=false,listening=false,autoPending=false;
    private int generation=0;
    private String pendingSpeech="";
    VoiceBookingDialog(Activity a,Host h){
        activity=a;host=h;dialog=new Dialog(a);
        LinearLayout root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(16),dp(18),dp(12));root.setBackgroundColor(0xff10241f);
        LinearLayout heading=new LinearLayout(a);heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=label("Asistente de voz",22,0xffedc16b);title.setTypeface(null,Typeface.BOLD);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button close=new Button(a);close.setText("Cerrar");close.setOnClickListener(v->dialog.dismiss());heading.addView(close);root.addView(heading);
        TextView subtitle=label("TaxiReserva · confirma antes de agendar",13,0xffb8cec5);root.addView(subtitle);
        scroll=new ScrollView(a);scroll.setFillViewport(true);messages=new LinearLayout(a);messages.setOrientation(LinearLayout.VERTICAL);scroll.addView(messages);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        input=new EditText(a);input.setSingleLine(false);input.setMaxLines(3);input.setTextColor(Color.WHITE);input.setHintTextColor(0xffb8cec5);input.setHint("Escribe si prefieres...");root.addView(input);
        LinearLayout controls=new LinearLayout(a);mic=new Button(a);mic.setText("🎙 Hablar");mic.setOnClickListener(v->listen());send=new Button(a);send.setText("Enviar");send.setOnClickListener(v->{String s=input.getText().toString().trim();if(!s.isEmpty()){input.setText("");answer(s);}});controls.addView(mic,new LinearLayout.LayoutParams(0,-2,1));controls.addView(send,new LinearLayout.LayoutParams(0,-2,1));root.addView(controls);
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
    private void speak(String text,boolean follow){
        if(closed)return;pendingSpeech=text;autoPending=follow;
        if(!ready){if(follow){autoPending=false;listen();}return;}
        String id=Integer.toString(++generation);int r=tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,id);
        if(r==TextToSpeech.ERROR)speechEnded(id);
    }
    private void speechEnded(String id){if(closed||!id.equals(Integer.toString(generation)))return;if(autoPending){autoPending=false;handler.postDelayed(()->{if(!closed&&id.equals(Integer.toString(generation)))listen();},250);}}
    private void ask(String s,boolean follow){bubble(s,false);speak(s,follow);}
    private void listen(){
        if(!active()||listening||flow.step==VoiceBookingFlow.Step.SAVING||flow.step==VoiceBookingFlow.Step.FINISHED)return;
        autoPending=false;pendingSpeech="";generation++;if(tts!=null)tts.stop();
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-SV");i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);i.putExtra(RecognizerIntent.EXTRA_PROMPT,"TaxiReserva · habla ahora");
        try{listening=true;activity.startActivityForResult(i,REQUEST_CODE);}catch(Exception e){listening=false;bubble("No se encontró servicio de dictado. Puedes escribir tu respuesta.",false);}
    }
    void result(int code,Intent data){
        listening=false;if(!active())return;
        ArrayList<String> words=code==Activity.RESULT_OK&&data!=null?data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS):null;
        if(words!=null&&!words.isEmpty())answer(words.get(0));else bubble("Dictado pausado. Pulsa Hablar o escribe para continuar.",false);
    }
    private void answer(String s){
        if(!active()||listening||flow.step==VoiceBookingFlow.Step.SAVING||flow.step==VoiceBookingFlow.Step.FINISHED)return;
        autoPending=false;generation++;if(tts!=null)tts.stop();bubble(s,true);
        boolean confirmed=flow.accept(s,LocalDateTime.now(zone));
        if(confirmed){mic.setEnabled(false);send.setEnabled(false);ask(flow.prompt(),false);host.submit(this,flow);return;}
        if(flow.step==VoiceBookingFlow.Step.FINISHED){ask("Reserva cancelada. No se guardó nada.",false);mic.setEnabled(false);send.setEnabled(false);return;}
        ask(flow.prompt(),true);
    }
    void conflict(String detail){if(!active())return;flow.conflict();mic.setEnabled(true);send.setEnabled(true);ask("Horario no disponible. "+detail+". "+flow.prompt(),true);}
    void retry(String msg){if(!active())return;flow.retryConfirmation();mic.setEnabled(true);send.setEnabled(true);ask(msg+" "+flow.prompt(),false);}
    void finish(String msg){if(!active())return;flow.step=VoiceBookingFlow.Step.FINISHED;mic.setEnabled(false);send.setEnabled(false);ask(msg,false);}
    private void shutdown(){if(closed)return;closed=true;handler.removeCallbacksAndMessages(null);if(tts!=null){tts.stop();tts.shutdown();tts=null;}}
}
