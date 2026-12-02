package com.taxisurfcity.agenda;
public class ClipboardCommandTest {
    public static void main(String[] args){
        for(String s:new String[]{"agenda el mensaje que acabo de copiar","Agenda el mensaje copiado","reserva el viaje del portapapeles","agendar texto copiado por favor"})if(!ClipboardCommand.matches(s))throw new AssertionError(s);
        for(String s:new String[]{"no agendes el mensaje copiado","qué significa mensaje copiado","agenda mañana un viaje","mensaje copiado"})if(ClipboardCommand.matches(s))throw new AssertionError(s);
        System.out.println("Clipboard command tests passed");
    }
}
