package com.taxisurfcity.agenda;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.util.Base64;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;

/** Production APK updates. Never sends the repository token to an asset CDN. */
final class UpdateManager {
    private static final String API="https://api.github.com/repos/jose-lainez3/TAXIRESERVA/releases";
    private static final String KEY="taxireserva_update_token_v1";
    private static final long INTERVAL=15L*60*1000, MAX_APK=100L*1024*1024;
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=()->check(false);
    private boolean active, running, waitingPermission, dialogOpen;
    private long lastCheck=-INTERVAL, offered=-1, generation=0;
    private Ready ready;
    private TextView state;
    private static final class Ready {
        final long code; final String name; final File file;
        Ready(long code,String name,File file){this.code=code;this.name=name;this.file=file;}
    }
    UpdateManager(Activity a){activity=a;prefs=a.getSharedPreferences("updates",Context.MODE_PRIVATE);}
    void bind(TextView view){state=view;status(hasToken()?"Actualizaciones automáticas activadas":"Configura el acceso de lectura una sola vez.");}
    private void status(String value){if(state!=null)state.setText(value);}
    private void toast(String value){Toast.makeText(activity,value,Toast.LENGTH_LONG).show();}
    private boolean hasToken(){return prefs.contains("ciphertext")&&prefs.contains("iv");}
    private SecretKey key() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(store.containsAlias(KEY))return (SecretKey)store.getKey(KEY,null);
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
    private void storeToken(String token) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        prefs.edit().putString("ciphertext",Base64.encodeToString(c.doFinal(token.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP)).putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)).apply();
    }
    private String token() throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.DEFAULT)));
        return new String(c.doFinal(Base64.decode(prefs.getString("ciphertext",""),Base64.DEFAULT)),StandardCharsets.UTF_8);
    }
    void configure(){
        LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);int pad=(int)(20*activity.getResources().getDisplayMetrics().density);box.setPadding(pad,pad,pad,0);
        TextView label=new TextView(activity);label.setText("TAXIRESERVA es privado. Crea un token fine-grained limitado a este repositorio con Contents: Read-only. No uses las contraseñas de firma. El token se cifra en este celular.");box.addView(label);
        EditText input=new EditText(activity);input.setHint("Token de lectura de GitHub");input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);box.addView(input);
        new AlertDialog.Builder(activity).setTitle("Actualizaciones automáticas").setView(box).setNeutralButton("Crear token",(d,w)->{try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/settings/personal-access-tokens/new")));}catch(Exception ignored){toast("Abre GitHub desde tu navegador.");}}).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",(d,w)->{String value=input.getText().toString().trim();if(!value.startsWith("github_pat_")){toast("Introduce un token fine-grained de GitHub.");return;}try{storeToken(value);generation++;ready=null;offered=-1;lastCheck=-INTERVAL;status("Acceso guardado. Buscando actualizaciones…");check(true);}catch(Exception e){toast("No se pudo proteger el token en este dispositivo.");}}).show();
    }
    void disable(){new AlertDialog.Builder(activity).setTitle("Desactivar actualizaciones").setMessage("Se eliminará el token guardado en este celular. Revócalo también en GitHub si ya no lo necesitas.").setNegativeButton("Cancelar",null).setPositiveButton("Desactivar",(d,w)->{generation++;prefs.edit().clear().apply();ready=null;offered=-1;handler.removeCallbacks(tick);status("Actualizaciones automáticas desactivadas.");}).show();}
    void resume(){
        active=true;
        if(waitingPermission){waitingPermission=false;if(activity.getPackageManager().canRequestPackageInstalls()&&ready!=null){install();schedule();return;}}
        check(false);
    }
    void pause(){active=false;handler.removeCallbacks(tick);}
    private void schedule(){handler.removeCallbacks(tick);if(active&&hasToken())handler.postDelayed(tick,INTERVAL);}
    void check(boolean manual){
        if(!hasToken()){if(manual)configure();return;}
        if(running){if(manual)toast("Buscando o descargando una actualización…");return;}
        if(!manual&&SystemClock.elapsedRealtime()-lastCheck<INTERVAL){if(active&&ready!=null&&ready.file.isFile()&&offered!=ready.code)offer();schedule();return;}
        running=true;lastCheck=SystemClock.elapsedRealtime();status("Buscando actualizaciones…");final long requestGeneration=generation;
        new Thread(()->{
            Ready found=null;String result;
            try{found=findAndDownload(token());result=found==null?"Tienes la versión más reciente.":"Versión "+found.name+" lista para instalar.";}
            catch(Exception e){result="No se pudo comprobar la actualización. "+(e instanceof UpdateException?e.getMessage():"Comprueba la conexión o configura de nuevo el token.");}
            final Ready downloaded=found;final String message=result;
            handler.post(()->{running=false;if(activity.isDestroyed()||activity.isFinishing())return;if(requestGeneration!=generation){if(hasToken())check(true);return;}if(downloaded!=null)ready=downloaded;else if(message.startsWith("Tienes"))ready=null;status(message);if(active&&ready!=null&&ready.file.isFile()&&(manual||offered!=ready.code))offer();else if(active&&manual)toast(message);schedule();});
        },"TaxiReserva-update").start();
    }
    private static final class UpdateException extends IOException {UpdateException(String value){super(value);}}
    private HttpsURLConnection connection(String address,String auth,String accept) throws Exception {
        URL url=new URL(address);
        for(int redirects=0;redirects<6;redirects++){
            String host=url.getHost().toLowerCase(Locale.ROOT);
            if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||!(host.equals("api.github.com")||host.equals("github.com")||host.endsWith(".githubusercontent.com")))throw new UpdateException("Origen de descarga no válido.");
            HttpsURLConnection c=(HttpsURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(45000);
            c.setRequestProperty("Accept",accept);c.setRequestProperty("User-Agent","TaxiReserva-Android");
            if(host.equals("api.github.com")){c.setRequestProperty("Authorization","Bearer "+auth);c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");}
            int code=c.getResponseCode();
            if(code>=300&&code<400){String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new UpdateException("Redirección incompleta.");url=new URL(url,location);continue;}
            if(code==200)return c;c.disconnect();
            if(code==401||code==403||code==404)throw new UpdateException("Revisa que el token no haya vencido y tenga acceso de lectura a TAXIRESERVA.");
            throw new UpdateException("GitHub respondió HTTP "+code+".");
        }
        throw new UpdateException("Demasiadas redirecciones.");
    }
    private byte[] small(String url,String auth,String accept) throws Exception {
        HttpsURLConnection c=connection(url,auth,accept);
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>1024*1024)throw new UpdateException("Metadatos demasiado grandes.");out.write(b,0,n);}return out.toByteArray();
        }finally{c.disconnect();}
    }
    private JSONObject json(String url,String auth,String accept) throws Exception {return new JSONObject(new String(small(url,auth,accept),StandardCharsets.UTF_8));}
    @SuppressWarnings("deprecation")
    private long version(PackageInfo info){return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;}
    @SuppressWarnings("deprecation")
    private int signerFlags(){return Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;}
    @SuppressWarnings("deprecation")
    private Set<String> signers(PackageInfo info) throws Exception {
        android.content.pm.Signature[] sigs=Build.VERSION.SDK_INT>=28?(info.signingInfo==null?null:info.signingInfo.getApkContentsSigners()):info.signatures;
        if(sigs==null||sigs.length==0)throw new UpdateException("No se pudo verificar la firma del APK.");
        Set<String> set=new HashSet<>();for(android.content.pm.Signature sig:sigs)set.add(hex(MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())));return set;
    }
    private void verifyPackage(File file,long code) throws Exception {
        PackageManager pm=activity.getPackageManager();PackageInfo installed=pm.getPackageInfo(activity.getPackageName(),signerFlags());PackageInfo next=pm.getPackageArchiveInfo(file.getAbsolutePath(),signerFlags());
        if(next==null||!activity.getPackageName().equals(next.packageName)||version(next)!=code||version(next)<=version(installed)||!signers(installed).equals(signers(next)))throw new UpdateException("La versión, el identificador o la firma del APK no coinciden.");
        if(next.applicationInfo!=null&&(next.applicationInfo.flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0)throw new UpdateException("No se permiten actualizaciones debug.");
    }
    private static String hex(byte[] bytes){StringBuilder b=new StringBuilder();for(byte x:bytes)b.append(String.format(Locale.ROOT,"%02x",x&255));return b.toString();}
    private String digest(File file) throws Exception {MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)d.update(buf,0,n);}return hex(d.digest());}
    private String assetUrl(long id){return API+"/assets/"+id;}
    private Ready findAndDownload(String auth) throws Exception {
        JSONObject release=json(API+"/latest",auth,"application/vnd.github+json");JSONArray assets=release.getJSONArray("assets");
        long metadata=0,apk=0,size=0;
        for(int i=0;i<assets.length();i++){JSONObject a=assets.getJSONObject(i);if("update.json".equals(a.optString("name")))metadata=a.getLong("id");if("TaxiReserva.apk".equals(a.optString("name"))){apk=a.getLong("id");size=a.getLong("size");}}
        if(metadata<=0||apk<=0)throw new UpdateException("La publicación aún no contiene los archivos de actualización.");
        JSONObject manifest=json(assetUrl(metadata),auth,"application/octet-stream");
        long code=manifest.getLong("versionCode");String name=manifest.getString("versionName");String hash=manifest.getString("sha256").toLowerCase(Locale.ROOT);
        if(!hash.matches("[0-9a-f]{64}")||!activity.getPackageName().equals(manifest.optString("applicationId"))||size<=0||size>MAX_APK||code<=0||!name.matches("[0-9A-Za-z._-]{1,60}"))throw new UpdateException("Metadatos de actualización inválidos.");
        if(code<=version(activity.getPackageManager().getPackageInfo(activity.getPackageName(),0)))return null;
        File directory=new File(activity.getCacheDir(),"updates");if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("cache");
        File file=new File(directory,"TaxiReserva-"+code+".apk");
        if(file.isFile()&&file.length()==size&&digest(file).equals(hash)){verifyPackage(file,code);return new Ready(code,name,file);}
        handler.post(()->{if(!activity.isDestroyed()&&hasToken())status("Descargando TaxiReserva "+name+"…");});
        File part=File.createTempFile("update-",".part",directory);HttpsURLConnection c=null;
        try{
            c=connection(assetUrl(apk),auth,"application/octet-stream");
            try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(part)){byte[] buffer=new byte[32768];int n;long total=0;while((n=in.read(buffer))!=-1){total+=n;if(total>size||total>MAX_APK)throw new UpdateException("Tamaño del APK inválido.");out.write(buffer,0,n);}if(total!=size)throw new UpdateException("Descarga incompleta.");}
            if(!digest(part).equals(hash))throw new UpdateException("La huella SHA-256 del APK no coincide.");
            if(file.exists()&&!file.delete())throw new IOException("cache");
            if(!part.renameTo(file))throw new IOException("cache");
            try{verifyPackage(file,code);}catch(Exception e){file.delete();throw e;}
            return new Ready(code,name,file);
        }finally{if(c!=null)c.disconnect();part.delete();}
    }
    private void offer(){if(!active||ready==null||dialogOpen||activity.isFinishing())return;offered=ready.code;dialogOpen=true;AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Nueva actualización disponible").setMessage("TaxiReserva "+ready.name+" está descargada y verificada. Instala sobre tu versión actual para conservar las reservas y configuración.").setNegativeButton("Más tarde",null).setPositiveButton("Instalar",(d,w)->install()).create();dialog.setOnDismissListener(d->dialogOpen=false);dialog.show();}
    private void install(){
        if(ready==null||!ready.file.isFile()){toast("Vuelve a buscar la actualización.");return;}
        try{
            if(!activity.getPackageManager().canRequestPackageInstalls()){waitingPermission=true;activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));return;}
            Uri uri=Uri.parse("content://"+activity.getPackageName()+".updates/"+ready.file.getName());
            Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(uri,"application/vnd.android.package-archive");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);i.setClipData(ClipData.newRawUri("TaxiReserva.apk",uri));activity.startActivity(i);
        }catch(Exception e){waitingPermission=false;toast("No se pudo abrir el instalador. Revisa el permiso de instalación.");}
    }
}
