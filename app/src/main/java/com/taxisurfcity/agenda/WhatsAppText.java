package com.taxisurfcity.agenda;
import java.time.LocalDate;

final class WhatsAppText {
    // International format must be explicit; no guessing the customer's country.
    static String phone(String raw){
        if(raw==null)return "";
        String s=raw.trim().replaceAll("[\\s().-]","");
        if(s.startsWith("+"))s=s.substring(1);else if(s.startsWith("00"))s=s.substring(2);else return "";
        return s.matches("[1-9][0-9]{7,14}")?s:"";
    }
    static TripParser.Draft parse(String text,LocalDate today){
        String cleaned=text.trim().replaceAll("(?iu)^(?:hola|buenos días|buenas tardes|buenas noches|buenas)[!,. ]+","")
            .replaceAll("(?iu)\\b(?:necesito|quisiera|quiero|me gustaría)\\s+(?:un\\s+)?(?:transporte|traslado|taxi|viaje)\\b","")
            .replaceAll("[\\r\\n]+",", ");
        return TripParser.parse(cleaned,today);
    }
    static String message(int type,String name,String route,String time,String passengers,String price){
        String hello=name==null||name.trim().isEmpty()?"Hola.":"Hola, "+name+".";
        String trip="\nViaje: "+route+"\nSalida: "+time+(passengers.isEmpty()?"":"\nPasajeros: "+passengers)+(price.isEmpty()?"":"\nTarifa: $"+price);
        switch(type){
            case 0:return hello+" 🚖 Taxi Surf City confirma tu reserva."+trip+"\nGracias por confiar en nosotros.";
            case 1:return hello+" Soy de Taxi Surf City. Voy en camino para tu traslado."+trip;
            case 2:return hello+" Soy de Taxi Surf City. Estimo llegar en 10 minutos."+trip;
            default:return hello+" Taxi Surf City te recuerda tu próximo viaje."+trip+"\nQuedamos atentos a cualquier cambio.";
        }
    }
}
