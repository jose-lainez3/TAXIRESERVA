package com.taxisurfcity.agenda;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Matches only a wake greeting at the beginning of an utterance. */
final class WakePhrase {
    static final String DEFAULT_NAME="TaxiReserva";
    private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{N}]+");
    static String normalized(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);}
    static boolean validName(String s){
        return s!=null&&s.trim().length()>=2&&s.trim().length()<=32&&s.trim().matches("[\\p{L}][\\p{L}\\p{M}\\p{N} ]*")&&tokens(s).size()<=4;
    }
    private static List<String> tokens(String s){
        List<String> a=new ArrayList<>();Matcher m=WORD.matcher(normalized(s));while(m.find())a.add(m.group());return a;
    }
    static String name(String s){return validName(s)?s.trim().replaceAll("\\s+"," "):DEFAULT_NAME;}
    static String firstCommand(List<String> hypotheses,String name){
        if(hypotheses==null)return null;
        for(int i=0;i<Math.min(3,hypotheses.size());i++){String result=command(hypotheses.get(i),name);if(result!=null)return result;}
        return null;
    }
    /** null = no wake phrase, empty = greeting alone, otherwise original command. */
    static String command(String spoken,String name){
        if(spoken==null)return null;
        Matcher m=WORD.matcher(spoken);if(!m.find())return null;
        String greeting=normalized(m.group());
        if(!Arrays.asList("hey","ey","oye","hola","ok","okay","ei","hei","ehi").contains(greeting))return null;
        List<String> expected=tokens(name(name));
        int end=m.end();
        for(String token:expected){
            if(!m.find())return null;
            String actual=normalized(m.group());
            // Spanish dictation commonly separates TaxiReserva.
            if(token.equals("taxireserva")&&actual.equals("taxi")){
                if(!m.find()||!Arrays.asList("reserva","reservas").contains(normalized(m.group())))return null;
            }else if(!actual.equals(token)&&!(token.equals("taxireserva")&&actual.equals("taxireservas"))&&!(token.equals("jarvis")&&Arrays.asList("yarvis","yárvis","jarbis","yarbis","harvis","javis").contains(actual)))return null;
            end=m.end();
        }
        return spoken.substring(end).replaceFirst("^[\\s,;:.¡!¿?\\-]+","").trim();
    }
}
