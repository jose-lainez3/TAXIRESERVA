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
        case REQUEST:return "Estoy listo para ayudarte con la reserva. Dime los datos del viaje.";
        case ORIGIN:return "Entendido. ¿Desde dónde saldrá el viaje?";
        case DESTINATION:return "¿Cuál es el destino?";
        case DATE:return "¿Qué día será el viaje? Puedes decir mañana o una fecha como 15 de diciembre.";
        case TIME:return "¿A qué hora? Indica mañana o tarde, por ejemplo ocho de la mañana.";
        case PASSENGERS:return "¿Cuántos pasajeros viajarán?";
        case CONFIRM:return "Confirma: viaje de "+origin+" a "+destination+", "+DATE.format(date)+", de "+TIME.format(time)+" a "+TIME.format(time.plusHours(1))+(time.plusHours(1).isBefore(time)?" del día siguiente":"")+", "+passengers+" pasajeros"+(price.isEmpty()?", tarifa pendiente":", tarifa "+price+" dólares")+". Di sí, confirmar, o no para cambiar los datos.";
        case SAVING:return "Permíteme verificar la disponibilidad antes de registrar el viaje.";
        default:return "Conversación terminada.";
    }}
    private Step next(LocalDateTime now){
        if(!TripParser.validPlace(origin)){origin="";return Step.ORIGIN;}if(!TripParser.validPlace(destination)){destination="";return Step.DESTINATION;}
        if(date==null)return Step.DATE;if(date.isBefore(now.toLocalDate())){date=null;return Step.DATE;}
        if(time==null)return Step.TIME;
        if(!LocalDateTime.of(date,time).isAfter(now)){date=null;time=null;return Step.DATE;}
        if(passengers.isEmpty())return Step.PASSENGERS;return Step.CONFIRM;
    }
    private static boolean safePlace(String s){return TripParser.validPlace(s)&&!s.isEmpty()&&s.length()<=200&&!norm(s).matches("si|no|confirmar|cancelar|no se|no lo se|viaje|reserva|agenda|quiero reservar")&&!norm(s).matches(".*\\b(?:pasajeros?|personas?|dolares?|tarifa|precio|hoy|manana|a las|a la)\\b.*");}
    private void merge(TripParser.Draft d){
        if(!d.origin.isEmpty())origin=d.origin;if(!d.destination.isEmpty())destination=d.destination;
        if(!d.passengers.isEmpty())passengers=d.passengers;if(!d.price.isEmpty())price=d.price;
        if(!d.driver.isEmpty())driver=d.driver;if(d.date!=null)date=d.date;if(d.time!=null)time=d.time;
    }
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
        boolean hasFacts=!d.origin.isEmpty()||!d.destination.isEmpty()||!d.passengers.isEmpty()||!d.price.isEmpty()||!d.driver.isEmpty()||d.date!=null||d.time!=null;
        merge(d);
        switch(step){
            case REQUEST:
                if(!hasFacts&&safePlace(raw))origin=raw;
                break;
            case ORIGIN:case DESTINATION:
                // Only treat a bare reply as the requested place if no other facts were extracted.
                if(!hasFacts){
                    String place=raw.replaceFirst("(?iu)^(?:desde|del|de|hacia|hasta|al|a)\\s+","").trim();
                    if(safePlace(place)){if(step==Step.ORIGIN)origin=place;else destination=place;}
                }
                break;
            case TIME:
                if(d.time==null){
                    LocalTime parsed=TripParser.parse("a las "+raw,now.toLocalDate()).time;
                    if(parsed==null&&n.matches("(?:[01]?\\d|2[0-3]):[0-5]\\d"))try{String[] hm=n.split(":");parsed=LocalTime.of(Integer.parseInt(hm[0]),Integer.parseInt(hm[1]));}catch(Exception ignored){}
                    if(parsed!=null)time=parsed;
                }
                break;
            case PASSENGERS:
                if(d.passengers.isEmpty()&&!hasFacts) {String count=TripParser.parse(raw+" pasajeros",now.toLocalDate()).passengers;if(!count.isEmpty())passengers=count;}
                break;
            default:break;
        }
        step=next(now);return false;
    }
    void conflict(){date=null;time=null;step=Step.DATE;}
    void retryConfirmation(){step=Step.CONFIRM;}
    LocalDateTime start(){return LocalDateTime.of(date,time);}
    LocalDateTime end(){return start().plusHours(1);}
    String title(){return "Viaje | "+origin+" → "+destination;}
    String description(){return "Origen: "+origin+"\nDestino: "+destination+"\nPasajeros: "+passengers+"\nTarifa: "+(price.isEmpty()?"Pendiente":"$"+price)+(driver.isEmpty()?"":"\nConductor: "+driver);}
}
