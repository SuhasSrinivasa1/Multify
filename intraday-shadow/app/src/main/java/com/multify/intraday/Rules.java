package com.multify.intraday;
import java.time.*;
import java.util.*;

final class Rules {
    static final ZoneId IST=ZoneId.of("Asia/Kolkata");
    static ZonedDateTime time(long ms){return Instant.ofEpochMilli(ms).atZone(IST);}
    static String day(long ms){return time(ms).toLocalDate().toString();}
    static final Set<String> holidays=new HashSet<>(Arrays.asList(
      "2026-01-15","2026-01-26","2026-03-03","2026-03-26","2026-03-31","2026-04-03","2026-04-14",
      "2026-05-01","2026-05-28","2026-06-26","2026-09-14","2026-10-02","2026-10-20","2026-11-10","2026-11-24","2026-12-25",
      "2027-01-26","2027-03-10","2027-03-22","2027-03-26","2027-04-14","2027-04-15","2027-04-19","2027-05-17","2027-06-16","2027-10-29"));
    static String session(long now){
        ZonedDateTime z=time(now);int m=z.getHour()*60+z.getMinute();
        if(z.getDayOfWeek().getValue()>5||holidays.contains(day(now)))return "Closed / special session";
        if(z.getYear()!=2026&&z.getYear()!=2027)return "Calendar unavailable";
        if(m<555||m>=930)return "Outside hours";
        if(m>=910)return "Close studies";
        if(m>=900)return "Exits only";
        return "Study window";
    }
    static boolean start(long t){return session(t).equals("Study window");}
    static String reject(long sent,long now,long last,double bid,double ask,long buy,long sell){
        if(!Double.isFinite(bid+ask)||bid<=0||ask<bid||buy<=0||sell<=0)return "Missing depth";
        if(sent<=0||sent>now||now-sent>3000||sent<=last)return "Stale or unordered";
        if((ask-bid)/bid>.003)return "Wide spread";
        return "";
    }
    static String fresh(long sent,long now,long last,double bid,double ask,long buy,long sell){
        if(!Double.isFinite(bid+ask)||bid<=0||ask<bid||buy<=0||sell<=0)return "Missing depth";
        if(sent<=0||sent>now||now-sent>3000||sent<last)return "Stale or unordered";
        // A depth change may arrive without a trade. Same-time data is only usable in a fresh HTTP response.
        return "";
    }
    static double fee(double v){return Math.min(20,Math.max(v*.001,Math.min(5,v*.025)));}
    static double charges(double buy,double sell){
        return (fee(buy)+fee(sell)+(buy+sell)*(.0000307+.000001+.000001))*1.18
                +buy*.00003+sell*.00025;
    }
    static double quantize(double price,double tick,boolean isLong){
        if(!Double.isFinite(price+tick)||price<=0||tick<0)throw new IllegalArgumentException();
        if(tick==0)return price; // v1 only
        return (isLong?Math.floor(price/tick+1e-8):Math.ceil(price/tick-1e-8))*tick;
    }
    static long expiry(long now){ZonedDateTime z=time(now);ZonedDateTime x=z.toLocalDate().atTime(6,0).atZone(IST);return (z.isBefore(x)?x:x.plusDays(1)).toInstant().toEpochMilli();}
    static long retry(String header,int attempt){
        try{return Math.max(1000,Math.multiplyExact(1000,Long.parseLong(header)));}
        catch(Exception e){try{return Math.max(1000,ZonedDateTime.parse(header,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()-System.currentTimeMillis());}
            catch(Exception ignored){return 1000L<<Math.min(5,Math.max(0,attempt));}}
    }
}
