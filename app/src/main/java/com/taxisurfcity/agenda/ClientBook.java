package com.taxisurfcity.agenda;
import android.content.*;
import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

final class ClientBook {
    static final class Contact {
        final String name,phone;
        Contact(String name,String phone){String clean=name==null?"":name.trim();this.name=clean.substring(0,Math.min(100,clean.length()));this.phone=phone;}
        String label(){return (name.isEmpty()?"":name+" · ")+"+"+phone;}
    }
    private final SharedPreferences prefs;
    ClientBook(Context c,String scope){prefs=c.getSharedPreferences("wa_clients_"+UUID.nameUUIDFromBytes(scope.getBytes(StandardCharsets.UTF_8)),Context.MODE_PRIVATE);}
    private JSONObject read(String key){try{return new JSONObject(prefs.getString(key,"{}"));}catch(Exception e){return new JSONObject();}}
    List<Contact> all(){JSONObject j=read("contacts");ArrayList<Contact> list=new ArrayList<>();Iterator<String> i=j.keys();while(i.hasNext()){String p=i.next();list.add(new Contact(j.optString(p),p));}list.sort(Comparator.comparing(Contact::label,String.CASE_INSENSITIVE_ORDER));return list;}
    void put(Contact c){JSONObject j=read("contacts");try{j.put(c.phone,c.name);prefs.edit().putString("contacts",j.toString()).apply();}catch(JSONException ignored){}}
    void link(String event,Contact c){put(c);JSONObject j=read("links");try{j.put(event,c.phone);prefs.edit().putString("links",j.toString()).apply();}catch(JSONException ignored){}}
    Contact forEvent(String event){String phone=read("links").optString(event,"");JSONObject j=read("contacts");return j.has(phone)?new Contact(j.optString(phone),phone):null;}
    int count(String phone){JSONObject links=read("links");int total=0;Iterator<String> it=links.keys();while(it.hasNext())if(phone.equals(links.optString(it.next())))total++;return total;}
    void unlink(String event){JSONObject j=read("links");j.remove(event);prefs.edit().putString("links",j.toString()).apply();}
    void remove(String phone){JSONObject contacts=read("contacts"),links=read("links");contacts.remove(phone);List<String> remove=new ArrayList<>();Iterator<String> it=links.keys();while(it.hasNext()){String k=it.next();if(phone.equals(links.optString(k)))remove.add(k);}for(String k:remove)links.remove(k);prefs.edit().putString("contacts",contacts.toString()).putString("links",links.toString()).apply();}
}
