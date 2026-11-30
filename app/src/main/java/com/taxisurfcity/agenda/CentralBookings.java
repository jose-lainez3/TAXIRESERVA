package com.taxisurfcity.agenda;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

final class CentralBookings {
    static final class ServerError extends IOException {
        final int status;
        ServerError(int status,String message){super("Servidor de reservas (HTTP "+status+"): "+message);this.status=status;}
    }
    static String endpoint(String raw)throws Exception {
        URI u=new URI(raw.trim());
        if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||u.getPort()!=-1||!(u.getPath().isEmpty()||"/".equals(u.getPath())))throw new IllegalArgumentException();
        return "https://"+u.getHost();
    }
    static JSONObject reserve(String endpoint,String token,String calendar,String id,long start,long end,String title,String location,String desc)throws Exception {
        JSONObject data=new JSONObject().put("id",id).put("calendar",calendar).put("start",start).put("end",end).put("title",title).put("location",location).put("description",desc);
        HttpURLConnection c=(HttpURLConnection)new URL(endpoint(endpoint)+"/v1/reservations").openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(60000);c.setRequestMethod("POST");c.setDoOutput(true);
            c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");
            try(OutputStream out=c.getOutputStream()){out.write(data.toString().getBytes(StandardCharsets.UTF_8));}
            int code=c.getResponseCode();InputStream stream=code>=200&&code<300?c.getInputStream():c.getErrorStream();
            if(stream==null)throw new ServerError(code,"Sin respuesta del servidor central.");
            JSONObject j;try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>1048576)throw new IOException("Respuesta demasiado grande");out.write(buf,0,n);}j=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));}
            if(code==409)throw new GoogleCalendar.BookingConflict(j.optString("message","Horario no disponible"));
            if(code<200||code>=300)throw new ServerError(code,j.optString("message","No se confirmó la reserva."));
            if(!id.equals(j.optString("id")))throw new ServerError(code,"El identificador de la reserva no coincide.");
            return j;
        }catch(java.net.SocketTimeoutException e){throw new ServerError(0,"Tiempo de espera agotado; comprueba la agenda antes de repetir.");}catch(java.net.UnknownHostException e){throw new ServerError(0,"No se pudo localizar Cloudflare.");}catch(org.json.JSONException e){throw new ServerError(0,"Respuesta no válida del servidor central.");}finally{c.disconnect();}
    }
}
