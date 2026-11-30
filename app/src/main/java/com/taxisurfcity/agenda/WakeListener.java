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
    private static final long SESSION_MS=15*60*1000L;
    private static final String[] LANGUAGES={"es-SV","es-US","es-MX","es-ES","es"};
    private int languageIndex=0,misses=0;
    private Runnable watchdog;
    WakeListener(Context activity,Host host){this.activity=activity;this.host=host;}
    boolean active(){return active;}
    boolean supported(){return Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(activity);}
    void start(String requestedName){
        if(active)return;
        if(!supported()){host.state("Este dispositivo no ofrece reconocimiento local compatible. Usa el chat de voz normal.",false);return;}
        name=WakePhrase.name(requestedName);active=true;failures=0;misses=0;languageIndex=0;deadline=SystemClock.elapsedRealtime()+SESSION_MS;
        handler.postDelayed(()->stop("Modo de espera finalizado. Actívalo nuevamente cuando lo necesites."),SESSION_MS);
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
                public void onReadyForSpeech(Bundle b){if(valid(turn))host.state("Escuchando ("+LANGUAGES[languageIndex]+"). Di «Oye, "+name+"».",true);}
                public void onBeginningOfSpeech(){if(valid(turn))host.state("Voz detectada · comprobando frase de activación…",true);}
                public void onRmsChanged(float r){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){}
                public void onPartialResults(Bundle b){}
                public void onEvent(int e,Bundle b){}
                public void onResults(Bundle b){
                    if(!valid(turn))return;
                    ArrayList<String> words=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    // Examine up to three complete hypotheses. Never activate on a partial transcript.
                    String command=WakePhrase.firstCommand(words,name);
                    if(command!=null){active=false;handler.removeCallbacksAndMessages(null);release();host.activated(command);return;}
                    failures=0;misses++;host.state("Frase no reconocida. Di «Oye, "+name+"». Intentos: "+misses,true);again(850);
                }
                public void onError(int e){
                    if(!valid(turn))return;
                    if(e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED||e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE){
                        if(languageIndex+1<LANGUAGES.length){languageIndex++;host.state("Probando reconocimiento local "+LANGUAGES[languageIndex]+"…",true);again(1000);return;}
                        stop("No hay un modelo de español sin conexión disponible. Descarga español en los ajustes de reconocimiento de voz de Android. Código "+e+".");return;
                    }
                    if(e==SpeechRecognizer.ERROR_NO_MATCH||e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){failures=0;again(1000);return;}
                    if(e==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS){stop("Android no permite usar el micrófono. Comprueba los permisos. Código "+e+".");return;}
                    if(++failures<=3){host.state("Reconocimiento temporalmente no disponible. Reintentando ("+e+")…",true);again(e==SpeechRecognizer.ERROR_TOO_MANY_REQUESTS?12000:2500);return;}
                    stop("No se pudo mantener la escucha local. Código Android "+e+". Vuelve a activar la escucha.");
                }
            });
            Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,LANGUAGES[languageIndex]);
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3);
            host.state("Preparando escucha local "+LANGUAGES[languageIndex]+"…",true);recognizer.startListening(intent);
            watchdog=()->{if(valid(turn)){if(++failures>3){stop("El motor de voz dejó de responder. Vuelve a activar la escucha.");return;}again(1800);}};handler.postDelayed(watchdog,30000L);
        }catch(Exception e){stop("No se pudo activar el reconocimiento local. Usa el chat normal.");}
    }
    private boolean valid(int turn){return active&&generation==turn;}
    private void again(long delay){release();handler.postDelayed(()->{if(active)listen();},delay);}
    private void release(){if(watchdog!=null){handler.removeCallbacks(watchdog);watchdog=null;}generation++;if(recognizer!=null){try{recognizer.cancel();}catch(Exception ignored){}try{recognizer.destroy();}catch(Exception ignored){}recognizer=null;}}
    void stop(String message){boolean was=active;active=false;handler.removeCallbacksAndMessages(null);release();if(was)host.state(message,false);}
}
