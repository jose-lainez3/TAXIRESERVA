package com.taxisurfcity.agenda;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.text.Normalizer;
import java.util.Locale;

/** A deterministic, turn-by-turn booking dialogue. Only explicit confirmation permits a write. */
final class VoiceBookingFlow {
    enum Step { REQUEST, ORIGIN, DESTINATION, DATE, TIME, PASSENGERS, CONFIRM, SAVING, FINISHED }
    Step step=Step.REQUEST;
    String origin="",destination="",passengers="",price="",driver="";
    LocalDate date;
    LocalTime time;
    private static final Locale ES=new Locale("es","SV");
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy",ES);
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("h:mm a",ES);
    static String norm(String s){return Normalizer.normalize(s.trim(),Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[.!¡¿?,;]+","").trim();}
    String prompt(){switch(step){
        case REQUEST:return "¿Qué viaje deseas reservar? Dime origen, destino, fecha, hora y pasajeros.";
        case ORIGIN:return "¿Desde dónde saldrá el viaje?";
        case DESTINATION:return "¿Cuál es el destino?";
        case DATE:return "¿Qué día será el viaje? Puedes decir mañana o una fecha como 15 de diciembre.";
        case TIME:return "¿A qué hora? Indica mañana o tarde, por ejemplo ocho de la mañana.";
        case PASSENGERS:return "¿Cuántos pasajeros viajarán?";
        case CONFIRM:return "Confirma: viaje de "+origin+" a "+destination+", "+DATE.format(date)+", de "+TIME.format(time)+" a "+TIME.format(time.plusHours(1))+(time.plusHours(1).isBefore(time)?" del día siguiente":"")+", "+passengers+" pasajeros"+(price.isEmpty()?", tarifa pendiente":", tarifa "+price+" dólares")+". Di sí, confirmar, o no para cambiar los datos.";
        case SAVING:return "Comprobando disponibilidad y registrando la reserva.";
        default:return "Conversación terminada.";
    }}
    private Step next(LocalDateTime now){
        if(origin.isEmpty())return Step.ORIGIN;if(destination.isEmpty())return Step.DESTINATION;
        if(date==null||date.isBefore(now.toLocalDate())){date=null;time=null;return Step.DATE;}
        if(time==null)return Step.TIME;
        if(!LocalDateTime.of(date,time).isAfter(now)){date=null;time=null;return Step.DATE;}
        if(passengers.isEmpty())return Step.PASSENGERS;return Step.CONFIRM;
    }
    private static boolean safePlace(String s){return !s.isEmpty()&&s.length()<=200&&!norm(s).matches("si|no|confirmar|cancelar|no se|no lo se");}
    boolean accept(String answer,LocalDateTime now){
        String raw=answer.trim(),n=norm(raw);
        if(raw.isEmpty()||step==Step.SAVING||step==Step.FINISHED)return false;
        if(n.equals("cancelar")||n.equals("cancela")||n.equals("salir")){step=Step.FINISHED;return false;}
        if(step==Step.CONFIRM){
            if(n.matches("si|si confirma|si confirmalo|si confirmar|si confirmo|confirma|confirmalo|confirmar|confirmo|si reserva|si guardalo|si guarda|confirmar reserva")){
                if(next(now)==Step.CONFIRM){step=Step.SAVING;return true;}
                step=next(now);return false;
            }
            if(n.matches("no|no confirmar|cambiar|cambiar datos|cambiar horario|otra hora|otro horario")){origin="";destination="";passengers="";price="";driver="";date=null;time=null;step=Step.REQUEST;}
            return false;
        }
        TripParser.Draft d=TripParser.parse(raw,now.toLocalDate());
        switch(step){
            case REQUEST:
                origin=d.origin;destination=d.destination;passengers=d.passengers;price=d.price;driver=d.driver;date=d.date;time=d.time;break;
            case ORIGIN:case DESTINATION:
                if(!d.origin.isEmpty()&&!d.destination.isEmpty()){origin=d.origin;destination=d.destination;}
                else {
                    String place=raw.replaceFirst("(?iu)^(?:desde|del|de|hacia|hasta|al|a)\\s+","").replaceFirst("(?iu)\\s+(?:son|somos|para|con)\\s+.*$","").trim();
                    if(safePlace(place)&&!norm(place).matches(".*\\b(hacia|hasta|pasajeros|personas)\\b.*")){
                        if(step==Step.ORIGIN)origin=place;else destination=place;
                    }
                }
                break;
            case DATE:
                date=d.date;
                if(date==null){
                    java.util.regex.Matcher m=java.util.regex.Pattern.compile("^(?:el )?(\\d{1,2}) de (enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|octubre|noviembre|diciembre)(?: de (\\d{4}))?$").matcher(n);
                    if(m.matches())try{String[] months={"enero","febrero","marzo","abril","mayo","junio","julio","agosto","septiembre","octubre","noviembre","diciembre"};int month=java.util.Arrays.asList(months).indexOf(m.group(2))+1;date=LocalDate.of(m.group(3)==null?now.getYear():Integer.parseInt(m.group(3)),month,Integer.parseInt(m.group(1)));if(m.group(3)==null&&date.isBefore(now.toLocalDate()))date=date.plusYears(1);}catch(DateTimeException ignored){}
                }
                if(d.time!=null)time=d.time;break;
            case TIME:
                time=d.time;
                if(time==null)time=TripParser.parse("a las "+raw,now.toLocalDate()).time;
                if(time==null&&n.matches("(?:[01]?\\d|2[0-3]):[0-5]\\d"))try{String[] hm=n.split(":");time=LocalTime.of(Integer.parseInt(hm[0]),Integer.parseInt(hm[1]));}catch(Exception ignored){}
                break;
            case PASSENGERS:
                passengers=d.passengers;
                if(passengers.isEmpty())passengers=TripParser.parse(raw+" pasajeros",now.toLocalDate()).passengers;
                break;
            default:break;
        }
        // Merge facts from follow-up turns, rather than discarding them when a different field was requested.
        if(step!=Step.REQUEST){if(!d.origin.isEmpty()&&!d.destination.isEmpty()){origin=d.origin;destination=d.destination;}if(!d.passengers.isEmpty())passengers=d.passengers;if(!d.price.isEmpty())price=d.price;if(!d.driver.isEmpty())driver=d.driver;if(d.date!=null)date=d.date;if(d.time!=null)time=d.time;}
        step=next(now);return false;
    }
    void conflict(){date=null;time=null;step=Step.DATE;}
    void retryConfirmation(){step=Step.CONFIRM;}
    LocalDateTime start(){return LocalDateTime.of(date,time);}
    LocalDateTime end(){return start().plusHours(1);}
    String title(){return "Viaje | "+origin+" → "+destination;}
    String description(){return "Origen: "+origin+"\nDestino: "+destination+"\nPasajeros: "+passengers+"\nTarifa: "+(price.isEmpty()?"Pendiente":"$"+price)+(driver.isEmpty()?"":"\nConductor: "+driver);}
}
