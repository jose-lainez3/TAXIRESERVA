package com.taxisurfcity.agenda;
import java.text.Normalizer;
import java.util.Locale;
final class ClipboardCommand {
    static boolean matches(String raw){
        if(raw==null)return false;
        String n=Normalizer.normalize(raw,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[.,!?¡¿;:]"," ").trim().replaceAll("\\s+"," ");
        return n.matches("(?:por favor )?(?:agenda|agendar|agendame|reserva|reservar|reservame|registra|registrar|programa|programar|importa|importar) (?:el |este |un )?(?:mensaje|viaje|texto)(?: que (?:acabo de copiar|copie|he copiado)| copiado| del portapapeles| de whatsapp)(?: por favor)?");
    }
}
