package com.taxisurfcity.agenda;
import java.util.Objects;
public class WakePhraseTest {
    static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        eq(WakePhrase.command("Hey, TaxiReserva","TaxiReserva"),"");
        eq(WakePhrase.command("Oye Taxi Reserva, agenda un viaje mañana","TaxiReserva"),"agenda un viaje mañana");
        eq(WakePhrase.command("Hola Ágata, del Tunco al aeropuerto","Ágata"),"del Tunco al aeropuerto");
        eq(WakePhrase.command("OK Mi Asistente reserva para mañana","Mi Asistente"),"reserva para mañana");
        eq(WakePhrase.command("no digas hey TaxiReserva","TaxiReserva"),null);
        eq(WakePhrase.command("hey TaxiReservas","TaxiReserva"),"");
        eq(WakePhrase.command("hey TaxiReservaciones","TaxiReserva"),null);
        eq(WakePhrase.command("hey otra cosa","TaxiReserva"),null);
        eq(WakePhrase.validName(""),false);eq(WakePhrase.validName("Nombre!"),false);
        eq(WakePhrase.name(""),"TaxiReserva");
        eq(WakePhrase.command("Hei taxi reservas", "TaxiReserva"),"");
        eq(WakePhrase.firstCommand(java.util.Arrays.asList("oye taxi","oye taxi reserva agenda mañana"),"TaxiReserva"),"agenda mañana");
        eq(WakePhrase.firstCommand(java.util.Arrays.asList("no digas hey taxi reserva","otra cosa"),"TaxiReserva"),null);
        eq(WakePhrase.command("Oye TaxiReserva, desde el Tunco al aeropuerto","TaxiReserva"),"desde el Tunco al aeropuerto");
        eq(WakePhrase.command("Oye yarvis qué viajes tengo","JARVIS"),"qué viajes tengo");
        eq(WakePhrase.command("Hey jarbis","JARVIS"),"");
        eq(WakePhrase.command("oye yarvis","TaxiReserva"),null);
        System.out.println("WakePhrase tests passed");
    }
}
