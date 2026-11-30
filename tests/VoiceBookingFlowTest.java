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
        check(f.accept("sí confirmar",now));check(f.step==VoiceBookingFlow.Step.SAVING);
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
        System.out.println("VoiceBookingFlow tests passed");
    }
}
