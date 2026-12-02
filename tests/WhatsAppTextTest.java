package com.taxisurfcity.agenda;
import java.time.*;
public class WhatsAppTextTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        check(WhatsAppText.phone("+503 7123-4567").equals("50371234567"));
        check(WhatsAppText.phone("71234567").isEmpty());check(WhatsAppText.phone("+503a").isEmpty());
        TripParser.Draft d=WhatsAppText.parse("Hola, necesito un transporte mañana a las 7 de la mañana desde El Sunzal al aeropuerto, somos 2 personas",LocalDate.of(2026,12,2));
        check(d.date.equals(LocalDate.of(2026,12,3)));check(d.time.equals(LocalTime.of(7,0)));check(d.passengers.equals("2"));check(d.origin.equals("El Sunzal"));check(d.destination.equals("aeropuerto"));
        check(WhatsAppText.message(0,"Ana","El Sunzal → Aeropuerto","3 dic 7:00","2","").contains("confirma tu reserva"));
        check(!WhatsAppText.message(0,"Ana","El Sunzal → Aeropuerto","3 dic 7:00","2","").contains("$"));
        System.out.println("WhatsAppText tests passed");
    }
}
