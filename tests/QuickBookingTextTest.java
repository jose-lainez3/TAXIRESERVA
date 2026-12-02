package com.taxisurfcity.agenda;
import java.time.*;
public class QuickBookingTextTest {
    static void eq(Object a,Object b){if(!java.util.Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        LocalDate today=LocalDate.of(2026,12,2);
        TripParser.Draft d=QuickBookingText.parse("Hola, necesito un transporte mañana a las 7 de la mañana desde El Sunzal al aeropuerto, somos 2 personas\nPerfecto, serían $40",today);
        eq(d.origin,"El Sunzal");eq(d.destination,"aeropuerto");eq(d.date,today.plusDays(1));eq(d.time,LocalTime.of(7,0));eq(d.passengers,"2");eq(d.price,"40");
        eq(QuickBookingText.parse("mañana a las 7\nsomos 2 personas",today).time,null);
        eq(QuickBookingText.parse("mañana a las 7 am\nmañana a las 8 am",today).time,null);
        eq(QuickBookingText.parse("son 2 personas\nson 3 personas",today).passengers,"");
        eq(QuickBookingText.parse("[02/12/2026, 15:00] Cliente: mañana a las 8 am",today).date,today.plusDays(1));
        System.out.println("Quick booking text tests passed");
    }
}
