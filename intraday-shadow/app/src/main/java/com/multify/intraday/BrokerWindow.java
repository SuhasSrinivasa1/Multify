package com.multify.intraday;

import java.util.ArrayDeque;

/** Sliding windows on a monotonic clock. Routine traffic leaves headroom for orders and risk checks. */
final class BrokerWindow {
    private volatile long resumeAt;
    private int failures;
    synchronized long defer(long now,String header){
        resumeAt=Math.max(resumeAt,now+Rules.retry(header,Math.min(5,failures++)));
        return resumeAt;
    }
    synchronized void success(long now){if(now>=resumeAt)failures=0;}
    long retryUntil(){return resumeAt;}
    static long monitorPeriod(int legs){
        // Shared position snapshots leave room for preflight, other reads and protection.
        return Math.min(4200,Math.max(1800,(legs+2L)*210));
    }
    private final int perSecond,perMinute,regularSecond,regularMinute;
    private final ArrayDeque<Long> second=new ArrayDeque<>(),minute=new ArrayDeque<>();
    BrokerWindow(int perSecond,int perMinute,int regularSecond,int regularMinute){
        if(regularSecond<1||regularMinute<1||regularSecond>perSecond||regularMinute>perMinute)throw new IllegalArgumentException();
        this.perSecond=perSecond;this.perMinute=perMinute;this.regularSecond=regularSecond;this.regularMinute=regularMinute;
    }
    static BrokerWindow orders(){return new BrokerWindow(9,230,6,190);}
    static BrokerWindow prices(){return new BrokerWindow(8,270,6,230);}
    static BrokerWindow reads(){return new BrokerWindow(18,470,12,390);}
    private static long remaining(ArrayDeque<Long> times,int max,long now,long window){
        while(!times.isEmpty()&&now-times.peekFirst()>=window)times.removeFirst();
        if(times.size()<max)return 0;
        int skip=times.size()-max;
        for(long t:times)if(skip--==0)return window-(now-t);
        throw new IllegalStateException();
    }
    /** A zero return reserves exactly one start. No queue locks are held during transport. */
    synchronized long take(long now,boolean priority){
        long wait=Math.max(remaining(second,priority?perSecond:regularSecond,now,1000),
            remaining(minute,priority?perMinute:regularMinute,now,60000));
        if(wait<=0){second.addLast(now);minute.addLast(now);return 0;}
        return wait;
    }
}
