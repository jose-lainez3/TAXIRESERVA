package com.taxisurfcity.agenda;

import java.time.*;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.*;

final class TripParser {
    static final class Draft {
        String origin="",destination="",passengers="",price="",driver="";
        LocalDate date;
        LocalTime time;
    }
    private static final String NUMBER="\\d{1,3}|un(?:a|o)?|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce";
    private static String group(String s,String pattern,int n){Matcher m=Pattern.compile(pattern,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(s);return m.find()?m.group(n).trim():"";}
    private static String plain(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);}
    private static int number(String s){switch(plain(s)){case "un":case "una":case "uno":return 1;case "dos":return 2;case "tres":return 3;case "cuatro":return 4;case "cinco":return 5;case "seis":return 6;case "siete":return 7;case "ocho":return 8;case "nueve":return 9;case "diez":return 10;case "once":return 11;case "doce":return 12;default:try{return Integer.parseInt(s);}catch(Exception e){return -1;}}}
    private static String place(String s){return s.trim().replaceAll("^[\\s,;:]+|[\\s,;:.]+$","");}
    static Draft parse(String input,LocalDate today){
        Draft d=new Draft();String s=input.trim(),p=plain(s);
        // Route matching preserves place spelling and accents. Stop at a recognized clause.
        String end="(?=\\s*(?:[,;]|$|\\b(?:a\\s+las?|hoy|ma[ñn]ana|pasado\\s+ma[ñn]ana|para\\s+(?:"+NUMBER+")\\s+(?:pasajeros?|personas?)|con\\s+(?:"+NUMBER+")\\s+(?:pasajeros?|personas?)|(?:"+NUMBER+")\\s+(?:pasajeros?|personas?)|por\\s+(?:\\$\\s*)?\\d|tarifa|conductor|chofer|ch[oó]fer)\\b))";
        Matcher route=Pattern.compile("\\bdesde\\s+(.+?)\\s+(?:hacia|hasta|al|a)\\s+(.+?)"+end,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(s);
        boolean found=route.find();
        if(!found){route=Pattern.compile("\\bde\\s+(?!la\\s+(?:ma[ñn]ana|tarde|noche|madrugada)\\b)(.+?)\\s+(?:hacia|hasta|al|a)\\s+(.+?)"+end,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(s);found=route.find();}
        if(found){d.origin=place(route.group(1));d.destination=place(route.group(2));}
        String passengers=group(p,"\\b("+NUMBER+")\\s+(?:pasajeros?|personas?)\\b",1);
        int n=number(passengers);if(n>0&&n<=100)d.passengers=Integer.toString(n);
        String amount=group(p,"\\$\\s*(\\d+(?:[.,]\\d{1,2})?)",1);
        if(amount.isEmpty())amount=group(p,"\\b(\\d+(?:[.,]\\d{1,2})?)\\s*(?:dolares?|usd)\\b",1);
        if(!amount.isEmpty())d.price=amount.replace(',','.');
        d.driver=place(group(s,"\\b(?:conductor|chofer|chófer)\\s*:?\\s+([^,;.]+)",1));
        Matcher iso=Pattern.compile("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b").matcher(p);
        Matcher dm=Pattern.compile("\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?\\b").matcher(p);
        try {
            if(iso.find())d.date=LocalDate.of(Integer.parseInt(iso.group(1)),Integer.parseInt(iso.group(2)),Integer.parseInt(iso.group(3)));
            else if(dm.find()){int year=dm.group(3)==null?today.getYear():Integer.parseInt(dm.group(3));LocalDate date=LocalDate.of(year,Integer.parseInt(dm.group(2)),Integer.parseInt(dm.group(1)));if(dm.group(3)==null&&date.isBefore(today))date=date.plusYears(1);d.date=date;}
            else if(p.matches("(?s).*\\bpasado manana\\b.*"))d.date=today.plusDays(2);
            else if(p.matches("(?s).*\\bhoy\\b.*"))d.date=today;
            else if(Pattern.compile("\\bmanana\\b").matcher(p.replaceAll("\\b(?:de|por|en) la manana\\b","")).find())d.date=today.plusDays(1);
        }catch(DateTimeException ignored){}
        Matcher hour=Pattern.compile("\\b(?:a\\s+las?|a\\s+la)\\s+("+NUMBER+")(?:\\s*[:.]\\s*(\\d{2})|\\s+y\\s+(media|cuarto))?\\s*(a\\.?\\s*m\\.?|p\\.?\\s*m\\.?|de la manana|de la tarde|de la noche|del mediodia|de la madrugada)?",Pattern.CASE_INSENSITIVE).matcher(p);
        if(hour.find()){
            int h=number(hour.group(1)),m=hour.group(2)!=null?Integer.parseInt(hour.group(2)):"media".equals(hour.group(3))?30:"cuarto".equals(hour.group(3))?15:0;
            String mer=hour.group(4)==null?"":hour.group(4).replaceAll("[.\\s]","");
            boolean explicit24=h==0||h>=13;
            if(!mer.isEmpty()&&h>=1&&h<=12){boolean pm=mer.startsWith("pm")||mer.contains("tarde")||mer.contains("noche")||mer.contains("mediodia");h=h%12+(pm?12:0);explicit24=true;}
            if(explicit24)try{d.time=LocalTime.of(h,m);}catch(DateTimeException ignored){}
        }
        return d;
    }
}
