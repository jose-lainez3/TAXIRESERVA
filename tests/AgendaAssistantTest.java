package com.taxisurfcity.agenda;
import java.time.*;
import java.util.*;
public class AgendaAssistantTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        LocalDateTime now=LocalDateTime.of(2026,11,30,12,0);
        AgendaAssistant.Query q=AgendaAssistant.parse("Qué taxis tengo agendados mañana",now,null,false);
        check(q.kind==AgendaAssistant.Kind.LIST);
        AgendaAssistant.Query total=AgendaAssistant.parse("cuánto dinero sería en total",now,q,false);check(total.kind==AgendaAssistant.Kind.INCOME&&total.from.equals(q.from)&&total.to.equals(q.to));check(q.from.toLocalDate().equals(now.toLocalDate().plusDays(1)));
        AgendaAssistant.Query next=AgendaAssistant.parse("y pasado mañana",now,q,false);check(next.kind==q.kind);check(next.from.toLocalDate().equals(now.toLocalDate().plusDays(2)));
        check(AgendaAssistant.parse("cuántos viajes tengo esta semana",now,null,false).kind==AgendaAssistant.Kind.COUNT);
        check(AgendaAssistant.parse("cuál es mi próximo viaje",now,null,false).kind==AgendaAssistant.Kind.NEXT);
        check(AgendaAssistant.parse("agenda un viaje mañana a las 8 am desde El Tunco al aeropuerto para dos personas",now,null,false)==null);
        check(AgendaAssistant.parse("estoy libre mañana a las 3 de la tarde",now,null,false).kind==AgendaAssistant.Kind.FREE);
        check(AgendaAssistant.parse("qué hora es",now,null,false).kind==AgendaAssistant.Kind.CLOCK);
        check(AgendaAssistant.parse("qué es la gravedad",now,null,false).kind==AgendaAssistant.Kind.GENERAL);
        AgendaAssistant.Query income=AgendaAssistant.parse("cuánto dinero tengo previsto generar mañana",now,null,false);
        check(income.kind==AgendaAssistant.Kind.INCOME);
        List<AgendaAssistant.Entry> entries=Arrays.asList(new AgendaAssistant.Entry(income.start()+3600000,income.start()+7200000,"Viaje | Tunco → Aeropuerto","","","35","2",true,false),new AgendaAssistant.Entry(income.start()+7200000,income.start()+10800000,"Evento personal","","","99","1",false,false),new AgendaAssistant.Entry(income.start()+10800000,income.start()+14400000,"Taxi","","","","",true,false));
        String answer=AgendaAssistant.summarize(income,entries,now);check(answer.contains("35 dólares")&&answer.contains("1 viaje sin tarifa")&&!answer.contains("99 dólares"));
        check(AgendaAssistant.parse("cancela",now,null,true)==null);
        for(String phrase:Arrays.asList("Cuántos son más las tarifas","Cuántos son las tarifas este día","cuánto suman las tarifas hoy","cuánto es el total de tarifas")){
            AgendaAssistant.Query rate=AgendaAssistant.parse(phrase,now,null,false);
            check(rate.kind==AgendaAssistant.Kind.INCOME&&rate.from.toLocalDate().equals(now.toLocalDate()));
        }
        check(AgendaAssistant.calculate("Cuánto es uno más uno").equals("El resultado es 2."));
        check(AgendaAssistant.calculate("cuánto es 2,5 por 4").equals("El resultado es 10."));
        check(AgendaAssistant.calculate("cuánto es 5 entre 0").contains("cero"));
        check(AgendaAssistant.calculate("cuánto dinero tengo mañana")==null);
        check(AgendaAssistant.greeting(now,"Taxi").contains("Taxi a tu disposición"));
        System.out.println("AgendaAssistant tests passed");
    }
}
