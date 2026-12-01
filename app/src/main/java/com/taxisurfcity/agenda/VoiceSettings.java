package com.taxisurfcity.agenda;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.View;
import android.widget.*;
import java.util.*;

/** Independent voice settings: no chat, microphone, account or network request from the app. */
final class VoiceSettings {
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final AlertDialog dialog;
    private final TextView status;
    private final Spinner selector;
    private final Switch style;
    private final List<Voice> voices=new ArrayList<>();
    private TextToSpeech tts;
    private Voice defaultVoice;
    private boolean ready=false,closed=false;
    VoiceSettings(Activity a,Runnable onClosed){
        activity=a;prefs=a.getSharedPreferences("voice_style",Context.MODE_PRIVATE);
        LinearLayout layout=new LinearLayout(a);layout.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(20*a.getResources().getDisplayMetrics().density);layout.setPadding(pad,pad,pad,pad);
        TextView help=new TextView(a);help.setText("Elige una voz disponible en español y prueba el estilo antes de guardar. Las voces dependen del motor instalado en Android.");layout.addView(help);
        style=new Switch(a);style.setText("Estilo JARVIS · grave y pausado");style.setChecked(prefs.getBoolean("cinematic",true));layout.addView(style);
        status=new TextView(a);status.setText("Cargando voces…");layout.addView(status);
        selector=new Spinner(a);selector.setEnabled(false);layout.addView(selector);
        dialog=new AlertDialog.Builder(a).setTitle("Cambiar voz del asistente").setView(layout).setNegativeButton("Cancelar",null).setNeutralButton("Escuchar",null).setPositiveButton("Guardar",null).create();
        dialog.setOnDismissListener(v->{shutdown();onClosed.run();});dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->preview());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int i=selector.getSelectedItemPosition();String name=i>0&&i<=voices.size()?voices.get(i-1).getName():"";
            prefs.edit().putString("voice_name",name).putBoolean("cinematic",style.isChecked()).apply();
            Toast.makeText(a,"Voz guardada",Toast.LENGTH_SHORT).show();dialog.dismiss();
        });
        tts=new TextToSpeech(a,result->handler.post(()->initialize(result)));
        handler.postDelayed(()->{if(!closed&&!ready)status.setText("No se han cargado las voces. Revisa el motor de texto a voz de Android.");},5000);
    }
    private void initialize(int result){
        if(closed||tts==null)return;
        if(result!=TextToSpeech.SUCCESS){status.setText("Motor de voz no disponible. Revisa los ajustes de texto a voz de Android.");return;}
        int lang=tts.setLanguage(new Locale("es","SV"));if(lang<0)lang=tts.setLanguage(new Locale("es","ES"));
        if(lang<0){status.setText("Instala una voz en español en los ajustes de texto a voz de Android.");return;}
        defaultVoice=tts.getVoice();Set<Voice> available=tts.getVoices();
        if(available!=null)for(Voice v:available)if(v!=null&&"es".equals(v.getLocale().getLanguage())&&(v.getFeatures()==null||!v.getFeatures().contains("notInstalled")))voices.add(v);
        voices.sort(Comparator.comparingInt((Voice v)->v.isNetworkConnectionRequired()?1:0).thenComparing(Comparator.comparingInt(Voice::getQuality).reversed()).thenComparing(Voice::getName));
        List<String> labels=new ArrayList<>();labels.add("Predeterminada de Android");int selected=0;String name=prefs.getString("voice_name","");
        for(Voice v:voices){labels.add(v.getLocale().getDisplayName(new Locale("es"))+" · "+v.getName()+(v.isNetworkConnectionRequired()?" · internet":" · local"));if(v.getName().equals(name))selected=labels.size()-1;}
        ArrayAdapter<String> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,labels);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);selector.setAdapter(adapter);selector.setSelection(selected);selector.setEnabled(true);
        ready=true;status.setText("Voz disponible. Puedes escucharla sin abrir el micrófono.");dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
    }
    private void preview(){
        if(!ready||closed||tts==null)return;
        int i=selector.getSelectedItemPosition();Voice v=i>0&&i<=voices.size()?voices.get(i-1):defaultVoice;
        if(v!=null&&tts.setVoice(v)==TextToSpeech.ERROR){status.setText("No se pudo cargar esta voz. Selecciona otra.");return;}
        tts.setPitch(style.isChecked()?0.82f:1.0f);tts.setSpeechRate(style.isChecked()?0.90f:0.93f);
        int result=tts.speak("A su disposición. Estoy listo para consultar su agenda y gestionar sus reservas.",TextToSpeech.QUEUE_FLUSH,null,"voice-preview");
        if(result==TextToSpeech.ERROR)status.setText("No se pudo reproducir esta voz.");
    }
    void close(){if(dialog.isShowing())dialog.dismiss();else shutdown();}
    private void shutdown(){if(closed)return;closed=true;handler.removeCallbacksAndMessages(null);if(tts!=null){tts.stop();tts.shutdown();tts=null;}}
}
