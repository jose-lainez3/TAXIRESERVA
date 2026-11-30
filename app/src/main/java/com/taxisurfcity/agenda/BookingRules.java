package com.taxisurfcity.agenda;

/** Half-open intervals [start,end): adjacent trips are allowed, overlapping trips are not. */
final class BookingRules {
    private BookingRules(){}
    static boolean overlaps(long a,long b,long c,long d){
        return b>a&&d>c&&a<d&&c<b;
    }
}
