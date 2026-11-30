package com.taxisurfcity.agenda;
import java.time.*;
public class TripParserTest {
  static void eq(Object a,Object b){if(!java.util.Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
  public static void main(String[] args){
    LocalDate day=LocalDate.of(2026,11,30);
    TripParser.Draft a=TripParser.parse("Agenda mañana a las ocho de la mañana desde El Tunco al aeropuerto, dos pasajeros, $35",day);
    eq(a.date,day.plusDays(1));eq(a.time,LocalTime.of(8,0));eq(a.origin,"El Tunco");eq(a.destination,"aeropuerto");eq(a.passengers,"2");eq(a.price,"35");
    TripParser.Draft b=TripParser.parse("Hoy a las 18:30 desde El Sunzal hacia San Salvador para 4 personas por 40 dólares",day);
    eq(b.date,day);eq(b.time,LocalTime.of(18,30));eq(b.destination,"San Salvador");eq(b.passengers,"4");eq(b.price,"40");
    TripParser.Draft c=TripParser.parse("mañana a las 8 de El Tunco al aeropuerto",day);
    eq(c.time,null);eq(c.passengers,"");eq(c.price,"");
    TripParser.Draft d=TripParser.parse("viaje 15/12/2026 a las 2 pm desde A hasta B, un pasajero",day);
    eq(d.date,LocalDate.of(2026,12,15));eq(d.time,LocalTime.of(14,0));eq(d.passengers,"1");
    eq(TripParser.parse("a las 9 de la mañana",day).date,null);
    System.out.println("TripParser tests passed");
  }
}
