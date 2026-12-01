package com.taxisurfcity.agenda;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.math.BigDecimal;

/** Read-only, deterministic assistant queries. No model may execute calendar writes. */
final class AgendaAssistant {
    enum Kind { LIST, COUNT, NEXT, INCOME, PASSENGERS, FREE, EVENTS, HELP, CLOCK, DATE, GENERAL, UNSUPPORTED }
    static final ZoneId ZONE=ZoneId.of("America/El_Salvador");
    private static final Locale ES=new Locale("es","SV");
    private static final DateTimeFormatter DAY=DateTimeFormatter.ofPattern("EEEE d 'de' MMMM",ES);
    private static final DateTimeFormatter HOUR=DateTimeFormatter.ofPattern("h:mm a",ES);
    static final String HELP="Puedes preguntarme qué viajes tienes hoy, mañana o esta semana, cuál es el próximo, cuántos tienes, cuánto suman las tarifas, cuántos pasajeros hay o si tienes libre una hora. También puedes reservar un viaje.";
    static final class Query {
        final Kind kind;final LocalDateTime from,to;final String label,filter;
        Query(Kind kind,LocalDateTime from,LocalDateTime to,String label,String filter){this.kind=kind;this.from=from;this.to=to;this.label=label;this.filter=filter;}
        boolean calendar(){return from!=null&&to!=null;}
        long start(){return from.atZone(ZONE).toInstant().toEpochMilli();}
        long end(){return to.atZone(ZONE).toInstant().toEpochMilli();}
    }
    static final class Entry {
        final long start,end;final String title,description,location,rate,passengers;final boolean trip,allDay;
        Entry(long start,long end,String title,String description,String location,String rate,String passengers,boolean trip,boolean allDay){
            this.start=start;this.end=end;this.title=title;this.description=description;this.location=location;this.rate=rate;this.passengers=passengers;this.trip=trip;this.allDay=allDay;
        }
    }
    static String norm(String s){return VoiceBookingFlow.norm(s).replaceAll("\\s+"," ");}
    static String greeting(LocalDateTime now,String name){
        String greeting=now.getHour()<12?"Buenos días":now.getHour()<19?"Buenas tardes":"Buenas noches";
        return greeting+". "+name+" a tu disposición. ¿En qué puedo ayudarte?";
    }
    static String smallTalk(String raw,String name,LocalDateTime now){
        String n=norm(raw);
        if(n.matches("hola|buenos dias|buenas tardes|buenas noches|hola "+java.util.regex.Pattern.quote(norm(name))))return greeting(now,name);
        if(n.matches("como estas|que tal|como te va"))return "Todo en orden por aquí. Estoy a tu disposición.";
        if(n.matches("estas ahi|me escuchas|estas lista|estas listo"))return "Aquí estoy. Te escucho.";
        return null;
    }
    private static final Map<String,Integer> NUMBERS=new HashMap<>();
    static {String[] names={"cero","uno","dos","tres","cuatro","cinco","seis","siete","ocho","nueve","diez","once","doce","trece","catorce","quince","dieciseis","diecisiete","dieciocho","diecinueve","veinte"};for(int i=0;i<names.length;i++)NUMBERS.put(names[i],i);NUMBERS.put("un",1);NUMBERS.put("una",1);}
    private static BigDecimal number(String s){Integer i=NUMBERS.get(s);return i==null?new BigDecimal(s.replace(',','.')):BigDecimal.valueOf(i);}
    static String calculate(String raw){
        String n=java.text.Normalizer.normalize(raw.trim(),java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[¿?¡!]","").replaceFirst("\\.$","").trim();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("^(?:(?:cuanto es|cuanto son|cuanto da|calcula|calcular|resultado de|dime cuanto es)\\s+)?(-?\\d{1,12}(?:[.,]\\d{1,6})?|[a-z]+)\\s*(mas|menos|por|entre|dividido entre|multiplicado por|[+*/-])\\s*(-?\\d{1,12}(?:[.,]\\d{1,6})?|[a-z]+)$").matcher(n);
        if(!m.matches())return null;
        try{
            BigDecimal x=number(m.group(1)),y=number(m.group(3)),result;
            switch(m.group(2)){
                case "mas":case "+":result=x.add(y);break;
                case "menos":case "-":result=x.subtract(y);break;
                case "por":case "multiplicado por":case "*":result=x.multiply(y);break;
                default:if(y.signum()==0)return "No es posible dividir entre cero.";result=x.divide(y,8,java.math.RoundingMode.HALF_UP);break;
            }
            return "El resultado es "+result.stripTrailingZeros().toPlainString()+".";
        }catch(NumberFormatException e){return null;}
    }
    private static boolean has(String s,String words){return s.matches("(?s).*\\b(?:"+words+")\\b.*");}
    private static Query simple(Kind k){return new Query(k,null,null,"","");}
    static boolean booking(String raw,LocalDate today){
        String n=norm(raw);
        if(has(n,"cancelar reserva|eliminar reserva|borrar reserva|modificar reserva|cambiar reserva"))return false;
        if(n.matches("^(?:(?:por favor|quiero|necesito)\\s+)*(?:agenda(?:me|r)?|reserva(?:me|r)?|programa(?:me|r)?|crea(?:r)?|anota(?:r)?|registra(?:r)?)(?:\\s+.*)?$"))return true;
        TripParser.Draft d=TripParser.parse(raw,today);
        return !d.origin.isEmpty()&&!d.destination.isEmpty()&&(d.date!=null||d.time!=null||!d.passengers.isEmpty()||!d.price.isEmpty()||n.matches("^(?:viaje|traslado|taxi|desde|del|de)\\b.*"));
    }
    static Query parse(String raw,LocalDateTime now,Query previous,boolean drafting){
        String n=norm(raw);if(n.isEmpty())return null;
        if(n.matches("^(?:cancelar|cancela|salir|cerrar|si|no|confirmar|confirmo|confirma|si confirma|si confirmo|si confirmar|confirmalo|si confirmalo|gracias|no gracias|nada mas|eso es todo)$"))return null;
        if(has(n,"que puedes hacer|como funcionas|ayuda|quien eres|como te llamas"))return simple(Kind.HELP);
        if(has(n,"que hora es|hora actual|dime la hora"))return simple(Kind.CLOCK);
        if(has(n,"que dia es hoy|que fecha es|fecha de hoy|en que dia estamos"))return simple(Kind.DATE);
        boolean travel=has(n,"taxis?|viajes?|reservas?|traslados?|tours?|transporte");
        boolean query=has(n,"que|cual|cuales|cuantos?|cuantas?|cuanto|tengo|hay|dime|muestra|consulta|revisa|lista|agendados?|programados?|pendientes?");
        boolean free=has(n,"disponibilidad|disponible|libre|ocupado|ocupada|ocupados|puedo reservar|puedo agendar|puedo hacer un viaje");
        boolean cash=has(n,"ingresos|dinero|ganar|ganancia|ganancias|generar|facturar|total de tarifas|cuanto cobrare|cuanto voy a cobrar")||(has(n,"tarifas?|precios?|cobros?")&&has(n,"cuanto|cuanta|cuantos|cuantas|suma|sumar|total|dime|muestra|hoy|este dia|manana|semana|mes"));
        boolean passengers=has(n,"cuantos pasajeros|cuantas personas|total de pasajeros");
        boolean event=has(n,"eventos?|citas?|agenda")&&query&&!booking(raw,now.toLocalDate());
        boolean next=has(n,"proximo|proxima|siguiente");
        boolean follow=previous!=null&&previous.calendar()&&n.matches("^(?:y\\s+)?(?:para\\s+)?(?:hoy|manana|pasado manana|ayer|esta semana|la proxima semana|proxima semana|este mes|el proximo mes|proximo mes|\\d{1,2} de [a-z]+(?: de \\d{4})?)(?:\\s*)$");
        Kind k;
        if(previous!=null&&previous.calendar()&&!drafting&&!has(n,"hoy|este dia|el dia de hoy|manana|ayer|semana|mes")&&TripParser.parse(raw,now.toLocalDate()).date==null){
            Kind derived=cash?Kind.INCOME:passengers?Kind.PASSENGERS:n.matches("^(?:y )?(?:cuantos|cuantas|cuantos son|cuantas son|cuantos en total|cuantas en total)(?: viajes| reservas| taxis)?$")?Kind.COUNT:null;
            if(derived!=null&&previous.kind!=Kind.FREE)return new Query(derived,previous.from,previous.to,previous.label,previous.filter);
        }
        if(has(n,"eliminar|borrar|cancelar|modificar|reprogramar")&&travel)return simple(Kind.UNSUPPORTED);
        if(follow)k=previous.kind;
        else if(free)k=Kind.FREE;
        else if(booking(raw,now.toLocalDate())&&!has(n,"que viajes|cuantos viajes|cuantas reservas|cual es"))return null;
        else if(cash)k=Kind.INCOME;
        else if(passengers)k=Kind.PASSENGERS;
        else if(next&&(travel||event))k=Kind.NEXT;
        else if(travel&&query)k=has(n,"cuantos|cuantas|cantidad|numero de")?Kind.COUNT:Kind.LIST;
        else if(event)k=Kind.EVENTS;
        else return drafting?null:simple(Kind.GENERAL);
        LocalDate today=now.toLocalDate(),a=today,b=today.plusDays(1);
        String label="hoy";
        TripParser.Draft d=TripParser.parse(raw,today);
        boolean explicit=d.date!=null||has(n,"hoy|este dia|el dia de hoy|ayer|semana|mes");
        if(has(n,"proxima semana|semana que viene")){a=today.with(DayOfWeek.MONDAY).plusWeeks(1);b=a.plusWeeks(1);label="la próxima semana";}
        else if(has(n,"esta semana|semana actual|semana")){a=today.with(DayOfWeek.MONDAY);b=a.plusWeeks(1);label="esta semana";}
        else if(has(n,"proximo mes|mes que viene")){a=today.withDayOfMonth(1).plusMonths(1);b=a.plusMonths(1);label="el próximo mes";}
        else if(has(n,"este mes|mes actual|mes")){a=today.withDayOfMonth(1);b=a.plusMonths(1);label="este mes";}
        else if(has(n,"ayer")){a=today.minusDays(1);b=a.plusDays(1);label="ayer";}
        else if(has(n,"hoy|este dia|el dia de hoy")){a=today;b=a.plusDays(1);label="hoy";}
        else if(d.date!=null){a=d.date;b=a.plusDays(1);label=DAY.format(a);}
        else if(k==Kind.NEXT||((k==Kind.LIST||k==Kind.COUNT||k==Kind.EVENTS)&&has(n,"agendados?|programados?|pendientes?|proximos?"))){b=today.plusDays(30);label="los próximos 30 días";}
        if(k==Kind.FREE){
            if(d.time==null)return new Query(k,null,null,"","");
            LocalDateTime t=a.atTime(d.time);return new Query(k,t,t.plusHours(1),DAY.format(a)+" a las "+HOUR.format(d.time),"");
        }
        String filter=follow?previous.filter:"";
        if(!follow&&travel){
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?iu)\\b(?:viajes?|taxis?|traslados?|reservas?)\\s+(?:al|hacia|hasta|a)\\s+(.+?)(?=\\s+(?:hoy|mañana|pasado mañana|esta semana|este mes|tengo|hay|agendados?|programados?)\\b|[?.,;]|$)").matcher(raw);
            if(m.find())filter=m.group(1).trim();
        }
        LocalDateTime from=a.atStartOfDay(),to=b.atStartOfDay();
        if(k==Kind.NEXT&&!explicit||!explicit&&label.equals("los próximos 30 días"))from=now;
        return new Query(k,from,to,label,filter);
    }
    static String local(Query q,LocalDateTime now,String name){
        switch(q.kind){
            case HELP:return "Soy "+name+", tu asistente de TaxiReserva. "+HELP;
            case CLOCK:return "Son las "+HOUR.format(now)+", hora de El Salvador.";
            case DATE:return "Hoy es "+DAY.format(now)+" de "+now.getYear()+".";
            case FREE:return "Para consultar disponibilidad, dime el día y una hora exacta, por ejemplo mañana a las tres de la tarde.";
            case UNSUPPORTED:return "No puedo modificar ni eliminar reservas por voz todavía. Puedes revisar el evento en la agenda.";
            default:return "";
        }
    }
    private static String line(Entry e){
        ZonedDateTime a=Instant.ofEpochMilli(e.start).atZone(ZONE),b=Instant.ofEpochMilli(e.end).atZone(ZONE);
        String title=e.title==null||e.title.trim().isEmpty()?"Evento sin título":e.title.replaceFirst("(?i)^Viaje\\s*\\|\\s*","Viaje de ").replace("→"," a ");
        return title+", "+DAY.format(a)+(e.allDay?", día completo":", de "+HOUR.format(a)+" a "+(a.toLocalDate().equals(b.toLocalDate())?"":DAY.format(b)+" ")+HOUR.format(b))+(e.trip?(e.passengers.isEmpty()?"":", "+e.passengers+" pasajeros")+(e.rate.isEmpty()?", tarifa pendiente":", "+e.rate+" dólares"):"");
    }
    static String summarize(Query q,List<Entry> entries,LocalDateTime now){
        List<Entry> selected=new ArrayList<>();
        for(Entry e:entries){
            if(e.start>=q.end()||e.end<=q.start())continue;
            if(q.kind!=Kind.FREE&&q.kind!=Kind.EVENTS&&!e.trip)continue;
            if(q.kind==Kind.NEXT&&e.start<now.atZone(ZONE).toInstant().toEpochMilli())continue;
            if((q.kind==Kind.INCOME||q.kind==Kind.PASSENGERS||q.kind==Kind.COUNT)&&e.start<q.start())continue;
            if(!q.filter.isEmpty()&&!norm(String.valueOf(e.title)+" "+String.valueOf(e.location)).contains(norm(q.filter)))continue;
            selected.add(e);
        }
        selected.sort(Comparator.comparingLong(e->e.start));
        if(q.kind==Kind.FREE){
            if(selected.isEmpty())return "No hay eventos en el calendario seleccionado durante la hora consultada: "+q.label+". La disponibilidad es informativa; el servidor volverá a comprobarla antes de guardar.";
            return "Ese horario está ocupado por "+line(selected.get(0))+(selected.size()>1?" y "+(selected.size()-1)+" eventos más":"")+".";
        }
        String period=q.label+(q.filter.isEmpty()?"":" hacia "+q.filter);
        if(q.kind==Kind.NEXT)return selected.isEmpty()?"No encontré próximos viajes en "+period+".":"Tu próximo viaje es "+line(selected.get(0))+".";
        int n=selected.size();String count="He revisado tu agenda: "+n+(q.kind==Kind.EVENTS?(n==1?" evento":" eventos"):(n==1?" viaje":" viajes"))+" en "+period+".";
        if(q.kind==Kind.COUNT)return count;
        if(n==0)return q.kind==Kind.INCOME?count+" No hay tarifas registradas para ese período.":count;
        if(q.kind==Kind.INCOME){
            BigDecimal sum=BigDecimal.ZERO;int unknown=0;
            for(Entry e:selected)try{if(e.rate.isEmpty())throw new Exception();sum=sum.add(new BigDecimal(e.rate.replace(',','.')));}catch(Exception ex){unknown++;}
            return "Las tarifas registradas para "+period+" suman "+sum.stripTrailingZeros().toPlainString()+" dólares, correspondientes a "+n+(n==1?" viaje.":" viajes.")+" Son ingresos previstos, no cobros confirmados."+(unknown>0?" Hay "+unknown+(unknown==1?" viaje sin tarifa registrada.":" viajes sin tarifa registrada."):"");
        }
        if(q.kind==Kind.PASSENGERS){
            long total=0;int unknown=0;for(Entry e:selected)try{total+=Integer.parseInt(e.passengers);}catch(Exception ex){unknown++;}
            return count+" Hay "+total+" pasajeros registrados."+ (unknown>0?" Hay "+unknown+" viajes sin cantidad de pasajeros.":"");
        }
        StringBuilder result=new StringBuilder(count);
        for(int i=0;i<Math.min(n,8);i++)result.append("\n").append(i+1).append(". ").append(line(selected.get(i))).append(".");
        if(n>8)result.append("\nHay ").append(n-8).append(" más. Puedes preguntar por otro día o consultar la Agenda.");
        return result.toString();
    }
}
