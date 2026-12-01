package com.taxisurfcity.agenda;
import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import org.json.*;
import org.vosk.Model;
import org.vosk.Recognizer;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Streaming Spanish recognition. PCM is processed in memory, never stored or uploaded. */
final class WakeListener {
    interface Host {void state(String text,boolean active);void activated(String command);}
    private static final String ARCHIVE="vosk-es-0.42.zip",ROOT="vosk-model-small-es-0.42";
    private static final int RATE=16000;
    private static final java.util.concurrent.atomic.AtomicInteger MIC_USERS=new java.util.concurrent.atomic.AtomicInteger();
    static boolean microphoneInUse(){return MIC_USERS.get()>0;}
    private final Context context;
    private final Host host;
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean active;
    private volatile int generation;
    private volatile AudioRecord recording;
    private Thread thread;
    WakeListener(Context c,Host h){context=c.getApplicationContext();host=h;}
    boolean active(){return active;}
    static boolean supported(Context c){
        if(!c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE))return false;
        try(InputStream in=c.getAssets().open(ARCHIVE)){return true;}catch(IOException e){return false;}
    }
    private boolean valid(int g){return active&&generation==g;}
    void start(String requestedName){
        if(active)return;
        if(!supported(context)){host.state("Modelo de voz local no disponible.",false);return;}
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){host.state("Autoriza el micrófono.",false);return;}
        active=true;final int g=++generation;final String name=WakePhrase.name(requestedName);
        host.state("Preparando modelo español local…",true);
        thread=new Thread(()->run(g,name),"Vosk-wake");thread.start();
    }
    private File modelDirectory(int g)throws IOException{
        synchronized(WakeListener.class){
            File folder=new File(context.getFilesDir(),"voice-model-es-042"),marker=new File(folder,".ready");
            if(marker.isFile())return new File(folder,ROOT);
            if(!valid(g))throw new IOException("cancelled");
            deleteTree(folder);if(!folder.mkdirs()&&!folder.isDirectory())throw new IOException("folder");
            long total=0;int count=0;
            try(ZipInputStream zip=new ZipInputStream(context.getAssets().open(ARCHIVE))){
                ZipEntry e;byte[] bytes=new byte[32768];
                while((e=zip.getNextEntry())!=null){
                    if(!valid(g))throw new IOException("cancelled");
                    if(++count>4096||!e.getName().startsWith(ROOT+"/"))throw new IOException("model entry");
                    File file=new File(folder,e.getName());
                    if(!file.getCanonicalPath().startsWith(folder.getCanonicalPath()+File.separator))throw new IOException("unsafe path");
                    if(e.isDirectory()){if(!file.mkdirs()&&!file.isDirectory())throw new IOException("directory");continue;}
                    File parent=file.getParentFile();if(!parent.mkdirs()&&!parent.isDirectory())throw new IOException("directory");
                    try(OutputStream out=new FileOutputStream(file)){int n;while((n=zip.read(bytes))!=-1){if(!valid(g))throw new IOException("cancelled");total+=n;if(total>220L*1024*1024)throw new IOException("size");out.write(bytes,0,n);}}
                }
                if(!new File(folder,ROOT+"/am/final.mdl").isFile()||!new File(folder,ROOT+"/conf/model.conf").isFile())throw new IOException("incomplete model");
                if(!marker.createNewFile())throw new IOException("marker");
            }catch(IOException e){deleteTree(folder);throw e;}
            return new File(folder,ROOT);
        }
    }
    private static void deleteTree(File f){File[] children=f.listFiles();if(children!=null)for(File child:children)deleteTree(child);if(f.exists())f.delete();}
    @android.annotation.SuppressLint("MissingPermission")
    private void run(int g,String name){
        AudioRecord mic=null;boolean claimed=false;
        try{
            File path=modelDirectory(g);if(!valid(g))return;
            try(Model model=new Model(path.getAbsolutePath());Recognizer rec=new Recognizer(model,RATE)){
                if(!valid(g))return;
                rec.setMaxAlternatives(3);
                if(!valid(g))return;
                MIC_USERS.incrementAndGet();claimed=true;
                int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
                if(min<=0)throw new IOException("unsupported microphone");
                mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,6400));
                if(mic.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("microphone");
                recording=mic;if(!valid(g))return;
                mic.startRecording();if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("recording");
                main.post(()->{if(valid(g))host.state("Escucha local continua · di «Oye, "+name+"».",true);});
                short[] pcm=new short[1600];
                while(valid(g)){
                    int n=mic.read(pcm,0,pcm.length);if(!valid(g))break;
                    if(n<0)throw new IOException("audio "+n);if(n==0){Thread.sleep(40);continue;}
                    if(rec.acceptWaveForm(pcm,n)){
                        JSONObject j=new JSONObject(rec.getResult());ArrayList<String> hypotheses=new ArrayList<>();
                        JSONArray alt=j.optJSONArray("alternatives");
                        if(alt!=null){for(int i=0;i<Math.min(3,alt.length());i++){JSONObject a=alt.optJSONObject(i);if(a!=null)hypotheses.add(a.optString("text"));}}
                        else hypotheses.add(j.optString("text"));
                        String command=WakePhrase.firstCommand(hypotheses,name);
                        if(command!=null){
                            final String found=command;mic.stop();mic.release();recording=null;mic=null;
                            main.post(()->{if(valid(g)){active=false;generation++;host.activated(found);}});return;
                        }
                    }
                }
            }
        }catch(Exception|LinkageError e){
            main.post(()->{if(valid(g)){active=false;generation++;host.state("Motor local detenido. Comprueba el micrófono y vuelve a abrir TaxiReserva. ("+e.getClass().getSimpleName()+")",false);}});
        }finally{
            if(mic!=null){try{mic.stop();}catch(Exception ignored){}try{mic.release();}catch(Exception ignored){}}
            if(recording==mic)recording=null;
            if(claimed)MIC_USERS.decrementAndGet();
        }
    }
    void stop(String message){
        boolean was=active;active=false;generation++;
        AudioRecord mic=recording;if(mic!=null)try{mic.stop();}catch(Exception ignored){}
        if(thread!=null){thread.interrupt();thread=null;}
        if(was)host.state(message,false);
    }
}
