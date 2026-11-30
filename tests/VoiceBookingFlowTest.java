package com.taxisurfcity.agenda;
import java.time.*;
public class VoiceBookingFlowTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        LocalDateTime now=LocalDateTime.of(2026,11,30,10,0);
        VoiceBookingFlow f=new VoiceBookingFlow();
        check(!f.accept("Mañana a las ocho de la mañana desde El Tunco al aeropuerto",now));
        check(f.step==VoiceBookingFlow.Step.PASSENGERS);
        check(!f.accept("dos",now));check(f.step==VoiceBookingFlow.Step.CONFIRM);
        check(!f.accept("quizás sí",now));check(f.step==VoiceBookingFlow.Step.CONFIRM);
        check(f.accept("sí confirma",now));check(f.step==VoiceBookingFlow.Step.SAVING);
        f.conflict();check(f.step==VoiceBookingFlow.Step.DATE);
        check(!f.accept("15 de diciembre",now));check(f.step==VoiceBookingFlow.Step.TIME);
        check(!f.accept("ocho",now));check(f.step==VoiceBookingFlow.Step.TIME);
        check(!f.accept("ocho de la noche",now));check(f.step==VoiceBookingFlow.Step.CONFIRM);
        check(f.start().equals(LocalDateTime.of(2026,12,15,20,0)));
        check(!f.accept("cancelar",now));check(f.step==VoiceBookingFlow.Step.FINISHED);
        VoiceBookingFlow g=new VoiceBookingFlow();
        g.accept("viaje",now);check(g.step==VoiceBookingFlow.Step.ORIGIN);
        g.accept("El Tunco",now);g.accept("Aeropuerto",now);g.accept("mañana",now);g.accept("14:30",now);g.accept("3",now);
        check(g.step==VoiceBookingFlow.Step.CONFIRM);check(g.accept("confirmo",now));
        VoiceBookingFlow partial=new VoiceBookingFlow();
        partial.accept("hoy a la una de la tarde",now);
        check(partial.step==VoiceBookingFlow.Step.ORIGIN);
        partial.accept("de El Tunco hacia el aeropuerto son dos personas",now);
        check(partial.step==VoiceBookingFlow.Step.CONFIRM);
        check(partial.origin.equals("El Tunco"));check(partial.destination.equals("el aeropuerto"));check(partial.passengers.equals("2"));
        partial.accept("no",now);check(partial.step==VoiceBookingFlow.Step.REQUEST);
        VoiceBookingFlow single=new VoiceBookingFlow();
        single.accept("Agenda un viaje mañana a las ocho de la mañana desde El Tunco al aeropuerto para dos personas por 35 dólares",now);
        check(single.step==VoiceBookingFlow.Step.CONFIRM);check(single.origin.equals("El Tunco"));check(single.price.equals("35"));
        VoiceBookingFlow multi=new VoiceBookingFlow();multi.accept("El Tunco",now);check(multi.step==VoiceBookingFlow.Step.DESTINATION);
        multi.accept("al aeropuerto mañana a las 8 am para dos personas",now);check(multi.step==VoiceBookingFlow.Step.CONFIRM);check(multi.origin.equals("El Tunco"));
        VoiceBookingFlow outOfOrder=new VoiceBookingFlow();outOfOrder.accept("a las 8 am",now);outOfOrder.accept("El Tunco al aeropuerto para dos personas",now);
        check(outOfOrder.step==VoiceBookingFlow.Step.DATE);outOfOrder.accept("mañana",now);check(outOfOrder.step==VoiceBookingFlow.Step.CONFIRM);check(outOfOrder.start().equals(LocalDateTime.of(2026,12,1,8,0)));
        VoiceBookingFlow noDate=new VoiceBookingFlow();noDate.accept("viaje",now);noDate.accept("mañana a las 9 am",now);check(noDate.step==VoiceBookingFlow.Step.ORIGIN);
        noDate.accept("El Tunco al aeropuerto dos personas",now);check(noDate.step==VoiceBookingFlow.Step.CONFIRM);
        VoiceBookingFlow incomplete=new VoiceBookingFlow();
        incomplete.accept("mañana a las 9 am saliendo a el aeropuerto con un precio de 35 dólares para dos personas",now);
        check(incomplete.step==VoiceBookingFlow.Step.ORIGIN);
        incomplete.accept("El Tunco",now);
        check(incomplete.step==VoiceBookingFlow.Step.CONFIRM);check(incomplete.destination.equals("el aeropuerto"));
        System.out.println("VoiceBookingFlow tests passed");
    }
}
