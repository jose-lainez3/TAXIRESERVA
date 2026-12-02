package com.taxisurfcity.agenda;
import java.time.LocalDate;
import java.util.Objects;

/** Conservative local merge: conflicting facts require review, never guess a value. */
final class QuickBookingText {
    static TripParser.Draft parse(String raw,LocalDate today){
        // Remove common WhatsApp copied transcript prefixes; timestamps are not trip dates.
        String text=raw.replaceAll("(?m)^\\s*\\[[^\\]\\r\\n]{1,80}\\]\\s*[^:\\r\\n]{1,80}:\\s*","");
        TripParser.Draft result=new TripParser.Draft();
        String[] lines=text.split("\\r?\\n");
        if(lines.length==1)return WhatsAppText.parse(text,today);
        boolean[] conflict=new boolean[6];
        for(String line:lines){
            if(line.trim().isEmpty())continue;
            TripParser.Draft d=WhatsAppText.parse(line,today);
            result.origin=merge(result.origin,d.origin,conflict,0);
            result.destination=merge(result.destination,d.destination,conflict,1);
            result.passengers=merge(result.passengers,d.passengers,conflict,2);
            result.price=merge(result.price,d.price,conflict,3);
            if(d.date!=null){if(result.date!=null&&!Objects.equals(result.date,d.date))conflict[4]=true;else result.date=d.date;}
            if(d.time!=null){if(result.time!=null&&!Objects.equals(result.time,d.time))conflict[5]=true;else result.time=d.time;}
        }
        if(conflict[4])result.date=null;if(conflict[5])result.time=null;
        return result;
    }
    private static String merge(String old,String value,boolean[] conflict,int i){
        if(conflict[i]||value.isEmpty())return conflict[i]?"":old;
        if(old.isEmpty()||old.equalsIgnoreCase(value))return value;
        conflict[i]=true;return "";
    }
}
