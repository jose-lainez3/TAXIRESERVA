package com.taxisurfcity.agenda;
public final class BookingRulesTest {
    private static void check(boolean expected,boolean actual){if(expected!=actual)throw new AssertionError("Expected "+expected+" but got "+actual);}
    public static void main(String[] args){
        check(true,BookingRules.overlaps(480,540,480,540));
        check(true,BookingRules.overlaps(480,540,510,570));
        check(true,BookingRules.overlaps(480,540,450,510));
        check(true,BookingRules.overlaps(480,540,490,500));
        check(true,BookingRules.overlaps(480,540,450,600));
        check(false,BookingRules.overlaps(480,540,540,600));
        check(false,BookingRules.overlaps(480,540,420,480));
        check(false,BookingRules.overlaps(480,540,1920,1980));
        check(true,BookingRules.overlaps(1380,1500,1440,1560));
        check(false,BookingRules.overlaps(480,540,500,500));
        System.out.println("BookingRules tests passed");
    }
}
