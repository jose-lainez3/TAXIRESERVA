package com.taxisurfcity.agenda;

import android.content.Context;
import android.content.Intent;
import android.os.*;
import android.speech.*;
import java.util.*;

/** Explicit, bounded on-device standby owned by a microphone foreground service. */
final class WakeListener {
    interface Host {void state(String text,boolean active);void activated(String command);}
    private final Context activity;
    private final Host host;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private boolean active;
    private int generation,failures;
    private long deadline;
    private String name;
    WakeListener(Context activity,Host host){this.activity=activity;this.host=host;}
    boolean active(){return active;}
    boolean supported(){return Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(activity);}
    void start(String requestedName){
        if(active)return;
        if(!supported()){host.state("Este dispositivo no ofrece reconocimiento local compatible. Usa el chat de voz normal.",false);return;}
        name=WakePhrase.name(requestedName);active=true;failures=0;deadline=SystemClock.elapsedRealtime()+115*60*1000L;
        handler.postDelayed(()->stop("Modo de espera finalizado. Actívalo nuevamente cuando lo necesites."),5*60*1000L);
        listen();
    }
    private void listen(){
        if(!active)return;
        if(Build.VERSION.SDK_INT<31){stop("El reconocimiento local necesita Android 12 o superior.");return;}
        if(SystemClock.elapsedRealtime()>=deadline){stop("Modo de espera finalizado.");return;}
        release();
        final int turn=++generation;
        try{
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);
            recognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){if(valid(turn))host.state("En espera: di «Hey, "+name+"»",true);}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float r){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){}
                public void onPartialResults(Bundle b){}
                public void onEvent(int e,Bundle b){}
                public void onResults(Bundle b){
                    if(!valid(turn))return;
                    ArrayList<String> words=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    // Use the top recognition hypothesis only, to reduce unintended activation.
                    String command=words==null||words.isEmpty()?null:WakePhrase.command(words.get(0),name);
                    if(command!=null){active=false;handler.removeCallbacksAndMessages(null);release();host.activated(command);return;}
                    failures=0;again(600);
                }
                public void onError(int e){
                    if(!valid(turn))return;
                    if(e==SpeechRecognizer.ERROR_NO_MATCH||e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){failures=0;again(800);return;}
                    if(e==SpeechRecognizer.ERROR_RECOGNIZER_BUSY&&++failures<=2){again(1200);return;}
                    stop("No se pudo iniciar la escucha local. Revisa el reconocimiento de voz sin conexión en Android.");
                }
            });
            Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-SV");
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            host.state("Preparando escucha local…",true);recognizer.startListening(intent);
        }catch(Exception e){stop("No se pudo activar el reconocimiento local. Usa el chat normal.");}
    }
    private boolean valid(int turn){return active&&generation==turn;}
    private void again(long delay){release();handler.postDelayed(()->{if(active)listen();},delay);}
    private void release(){generation++;if(recognizer!=null){try{recognizer.cancel();}catch(Exception ignored){}try{recognizer.destroy();}catch(Exception ignored){}recognizer=null;}}
    void stop(String message){boolean was=active;active=false;handler.removeCallbacksAndMessages(null);release();if(was)host.state(message,false);}
}
