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
    TripParser.Draft e=TripParser.parse("OK Google agenda un viaje para mañana a las 5 de la mañana saliendo del aeropuerto hacia el Tunco son dos personas el precio de 35 dólares",day);
    eq(e.date,day.plusDays(1));eq(e.time,LocalTime.of(5,0));eq(e.origin,"aeropuerto");eq(e.destination,"el Tunco");eq(e.passengers,"2");eq(e.price,"35");
    TripParser.Draft f=TripParser.parse("Hoy a las 4 pm saliendo de El Sunzal con destino a San Salvador somos tres personas la tarifa es de $45",day);
    eq(f.origin,"El Sunzal");eq(f.destination,"San Salvador");eq(f.passengers,"3");eq(f.price,"45");
    TripParser.Draft g=TripParser.parse("Mañana a las 6 am del aeropuerto hasta El Zonte el precio es 40 dólares",day);
    eq(g.origin,"aeropuerto");eq(g.destination,"El Zonte");eq(g.price,"40");
    TripParser.Draft h=TripParser.parse("El Tunco al aeropuerto mañana a las ocho de la mañana para dos personas por 35 dólares",day);
    eq(h.origin,"El Tunco");eq(h.destination,"aeropuerto");eq(h.date,day.plusDays(1));eq(h.time,LocalTime.of(8,0));eq(h.passengers,"2");eq(h.price,"35");
    TripParser.Draft i=TripParser.parse("Agenda un viaje el 15 de diciembre a las 9 am de El Tunco hacia Los Acantilados son dos personas",day);
    eq(i.origin,"El Tunco");eq(i.destination,"Los Acantilados");eq(i.date,LocalDate.of(2026,12,15));eq(i.time,LocalTime.of(9,0));
    TripParser.Draft bad=TripParser.parse("mañana a las 9 am saliendo a el aeropuerto con un precio de 35 dólares para dos personas",day);
    eq(bad.origin,"");eq(bad.destination,"el aeropuerto");eq(bad.price,"35");eq(bad.passengers,"2");
    TripParser.Draft verbose=TripParser.parse("mañana a las 9 am saliendo de El Tunco a el aeropuerto con un precio de 35 dólares para dos personas",day);
    eq(verbose.origin,"El Tunco");eq(verbose.destination,"el aeropuerto");
    eq(TripParser.validPlace("saliendo"),false);eq(TripParser.validPlace("el aeropuerto con un"),false);
    System.out.println("TripParser tests passed");
  }
}
