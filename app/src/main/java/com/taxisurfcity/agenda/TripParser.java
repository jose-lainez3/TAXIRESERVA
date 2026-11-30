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
    private static final String MONTHS="enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|octubre|noviembre|diciembre";
    private static final String NAMED_DATE="\\b(?:el\\s+)?(\\d{1,2})\\s+de\\s+("+MONTHS+")(?:\\s+(?:de|del)\\s+(\\d{4}))?\\b";
    private static final String HOUR="\\b(?:a\\s+las?|a\\s+la)\\s+("+NUMBER+")(?:\\s*[:.]\\s*(\\d{2})|\\s+y\\s+(media|cuarto))?\\s*(a\\.?\\s*m\\.?|p\\.?\\s*m\\.?|(?:de|por|en) la manana|(?:de|por|en) la tarde|(?:de|por|en) la noche|del mediodia|de la madrugada)?";
    private static final int FLAGS=Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE;
    private static String cleanPlace(String s){
        return place(s).replaceFirst("(?iu)^(?:desde|del|de|hacia|hasta|al|a)\\s+","")
            .replaceFirst("(?iu)\\s+(?:(?:para|por)\\s+)?(?:con|para|por|son|somos)(?:\\s+un[ao]?)?$","").trim();
    }
    static boolean validPlace(String s){
        if(s==null||s.trim().isEmpty()||s.length()>200)return false;
        String n=plain(s).trim();
        if(!n.matches(".*\\p{L}.*"))return false;
        if(n.matches("(?s)^(?:el|la|los|las|un|una|de|del|desde|a|al|hacia|hasta|con|para|por|si|no|correcto|confirmar|confirma|cancelar|viaje|reserva|agenda|saliendo|salir|salimos|sale|partiendo|partir|partimos|origen|destino|quiero|necesito)(?:\\s+(?:de|del|desde|a|al|el|la|los|las|un|una|hacia|hasta|con|para|por))*$"))return false;
        if(n.matches("(?s).*\\b(?:saliendo|salimos|salir|partiendo|partimos|pasajeros?|personas?|dolares?|precio|tarifa|costo|hoy|manana|confirmar|confirmo|agendar|reservar)\\b.*"))return false;
        return !n.matches("(?s).*\\b(?:con|para|por|hacia|hasta|desde|a|al|de|del|un|una)$");
    }
    static Draft parse(String input,LocalDate today){
        Draft d=new Draft();String s=input.trim(),p=plain(s);
        // Remove temporal clauses before looking for a route, so "de diciembre"
        // and "de la mañana" cannot be interpreted as a departure location.
        String routeText=s.replaceAll("(?iu)\\b(?:a\\s+las?|a\\s+la)\\s+(?:"+NUMBER+")(?:\\s*[:.]\\s*\\d{2}|\\s+y\\s+(?:media|cuarto))?\\s*(?:a\\.?\\s*m\\.?|p\\.?\\s*m\\.?|(?:de|por|en) la ma[ñn]ana|(?:de|por|en) la tarde|(?:de|por|en) la noche|del mediod[ií]a|de la madrugada)?",", ")
            .replaceAll("(?iu)"+NAMED_DATE,", ")
            .replaceAll("\\b(?:\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}[/-]\\d{1,2}(?:[/-]\\d{4})?)\\b",", ")
            .replaceAll("(?iu)\\b(?:pasado\\s+ma[ñn]ana|hoy|ma[ñn]ana)\\b",", ");
        String people="(?:"+NUMBER+")\\s+(?:pasajeros?|personas?)";
        String stop="(?=\\s*(?:[,;]|$|\\b(?:(?:para|con|son|somos|ser[ií]an|van|viajan)\\s+"+people+"|"+people+"|por\\s+(?:\\$\\s*)?\\d|(?:(?:para|por)\\s+)?(?:con|por)\\s+(?:un[ao]?\\s+)?(?:precio|tarifa|costo)|(?:el\\s+)?precio|(?:la\\s+)?tarifa|(?:el\\s+)?costo|conductor|chofer|ch[oó]fer|el\\s+d[ií]a)\\b|\\$))";
        String departure="(?:saliendo|salir|salimos|sale|partiendo|partir|partimos)\\s+(?:desde|del|de)|(?:origen|punto\\s+de\\s+salida)\\s*[: ]\\s*|desde|del|de";
        String direction="(?:hacia|hasta|con\\s+destino\\s+a|rumbo\\s+a|llegando\\s+a|al|a)";
        // The origin cannot cross a comma or another clause boundary.
        Matcher route=Pattern.compile("\\b(?:"+departure+")\\s+([^,;]+?)\\s+"+direction+"\\s+([^,;]+?)"+stop,FLAGS).matcher(routeText);
        boolean found=route.find();
        if(!found){
            // Natural route without a leading preposition, e.g. "El Tunco al aeropuerto".
            String bare=routeText.replaceAll("(?iu)\\b(?:ok google|agenda(?:me)?|reserva(?:me)?|programa(?:me)?|quiero|necesito|un viaje|una reserva|viaje|reserva)\\b"," ").replaceAll("(?iu)\\bpara\\s*(?=[,;]|$)"," ");
            route=Pattern.compile("(?:^|[,;])\\s*([^,;]+?)\\s+"+direction+"\\s+([^,;]+?)"+stop,FLAGS).matcher(bare);
            found=route.find();
        }
        if(found){
            String o=cleanPlace(route.group(1)),dest=cleanPlace(route.group(2));
            // Never convert a verb such as "saliendo" into a location.
            if(validPlace(o))d.origin=o;
            if(validPlace(dest))d.destination=dest;
        }
        if(d.origin.isEmpty()){
            String o=group(routeText,"\\b(?:"+departure+")\\s+([^,;]+?)"+stop,1);
            o=cleanPlace(o);if(validPlace(o))d.origin=o;
        }
        if(d.destination.isEmpty()){
            String dest=group(routeText,"\\b(?:destino\\s*[: ]\\s*|hacia\\s+|hasta\\s+|rumbo\\s+a\\s+|al\\s+)([^,;]+?)"+stop,1);
            dest=cleanPlace(dest);
            if(!validPlace(dest))dest=cleanPlace(group(routeText,"(?:^|[,;])\\s*(?:(?:saliendo|salir|voy|ir)\\s+)?a\\s+([^,;]+?)"+stop,1));
            if(validPlace(dest))d.destination=dest;
        }
        String passengers=group(p,"\\b("+NUMBER+")\\s+(?:pasajeros?|personas?)\\b",1);
        int n=number(passengers);if(n>0&&n<=100)d.passengers=Integer.toString(n);
        String amount=group(p,"\\$\\s*(\\d+(?:[.,]\\d{1,2})?)",1);
        if(amount.isEmpty())amount=group(p,"\\b(\\d+(?:[.,]\\d{1,2})?)\\s*(?:dolares?|usd)\\b",1);
        if(!amount.isEmpty())d.price=amount.replace(',','.');
        d.driver=place(group(s,"\\b(?:conductor|chofer|chófer)\\s*:?\\s+([^,;.]+)",1));
        Matcher iso=Pattern.compile("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b").matcher(p);
        Matcher dm=Pattern.compile("\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?\\b").matcher(p);
        Matcher named=Pattern.compile(NAMED_DATE).matcher(p);
        try {
            if(iso.find())d.date=LocalDate.of(Integer.parseInt(iso.group(1)),Integer.parseInt(iso.group(2)),Integer.parseInt(iso.group(3)));
            else if(dm.find()){int year=dm.group(3)==null?today.getYear():Integer.parseInt(dm.group(3));LocalDate date=LocalDate.of(year,Integer.parseInt(dm.group(2)),Integer.parseInt(dm.group(1)));if(dm.group(3)==null&&date.isBefore(today))date=date.plusYears(1);d.date=date;}
            else if(named.find()){
                int month=java.util.Arrays.asList(MONTHS.split("\\|")).indexOf(named.group(2))+1;
                LocalDate date=LocalDate.of(named.group(3)==null?today.getYear():Integer.parseInt(named.group(3)),month,Integer.parseInt(named.group(1)));
                if(named.group(3)==null&&date.isBefore(today))date=date.plusYears(1);d.date=date;
            }
            else if(p.matches("(?s).*\\bpasado manana\\b.*"))d.date=today.plusDays(2);
            else if(p.matches("(?s).*\\bhoy\\b.*"))d.date=today;
            else if(Pattern.compile("\\bmanana\\b").matcher(p.replaceAll("\\b(?:de|por|en) la manana\\b","")).find())d.date=today.plusDays(1);
        }catch(DateTimeException ignored){}
        Matcher hour=Pattern.compile(HOUR,FLAGS).matcher(p);
        if(hour.find()){
            int h=number(hour.group(1)),m=hour.group(2)!=null?Integer.parseInt(hour.group(2)):"media".equals(hour.group(3))?30:"cuarto".equals(hour.group(3))?15:0;
            String mer=hour.group(4)==null?"":hour.group(4).replaceAll("[.\\s]","");
            boolean explicit24=h==0||h>=13||(hour.group(2)!=null&&hour.group(1).startsWith("0"));
            if(!mer.isEmpty()&&h>=1&&h<=12){boolean pm=mer.startsWith("pm")||mer.contains("tarde")||mer.contains("noche")||mer.contains("mediodia");h=h%12+(pm?12:0);explicit24=true;}
            if(explicit24)try{d.time=LocalTime.of(h,m);}catch(DateTimeException ignored){}
        }
        return d;
    }
}
