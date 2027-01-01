package com.multify.intraday;

import java.util.*;
import static com.multify.intraday.MarketStudy.*;

/** Read-only, independent alert scenarios. No broker port, permissions or persistence. */
final class ReviewReplay {
    record Book(long at,double bid,double ask,long bids,long offers,boolean permittedShort,
                double l1,double depth,double total,double dayPct,long age,String source){
        double entry(boolean shortSide){return shortSide?bid:ask;}
        double exit(boolean shortSide){return shortSide?ask:bid;}
        long size(boolean shortSide){return shortSide?bids:offers;}
        double spread(){return 20000*(ask-bid)/(ask+bid);}
        boolean usable(){return age>=0&&age<=3000&&bid>0&&ask>=bid&&bids>0&&offers>0&&Double.isFinite(bid+ask);}
    }
    static Book first(List<Book> books,long after,long until){
        for(int i=lower(books,after);i<books.size();i++){
            var q=books.get(i);if(q.at>until)break;
            if(q.usable())return q;
        }
        return null;
    }
    static int lower(List<Book> books,long after){
        int lo=0,hi=books.size();
        while(lo<hi){int m=(lo+hi)>>>1;if(books.get(m).at<after)lo=m+1;else hi=m;}
        return lo;
    }
    static final String[] CASES={"CURRENT","WAIT_5S","WAIT_15S","WAIT_30S","TRAIL_50","TRAIL_40",
        "TRAIL_60","TRAIL_75","MOMENTUM","BOOK_PRESSURE","ATR_STOP"};
    record Setup(long start,long until,boolean bookExit,boolean shortSide,double cap,double tick,
                 double low,double high,double atr,double trend,double excess,boolean shortAtAlert,
                 List<Book> tape,Series bars,int trailStartBps){}
    record Result(String test,String status,String basis,long entryAt,double price,long quantity,
                  double armPct,double hardPct,long exitAt,double exit,double fees,double net,boolean ambiguous){
        boolean usable(){return "CLOSED".equals(status)&&!ambiguous;}
        static Result skip(String test,String why){
            return new Result(test,why,"",0,NA,0,NA,NA,0,NA,NA,NA,false);
        }
    }
    static final class Path {
        final Setup s;
        final double entry,arm;
        final int sign;
        double stop,prior;
        boolean armed,ambiguous;
        long exitAt;
        double out;
        Path(Setup s,double price,double arm,double hard){
            this.s=s;entry=price;this.arm=arm;sign=s.shortSide?-1:1;
            prior=price;stop=rounded(price*(1-sign*hard/100));
        }
        double rounded(double p){return s.tick>0?Rules.quantize(p,s.tick,s.shortSide):p;}
        boolean reached(double p){
            double gain=sign*(p/entry-1)*100;
            if(gain+1e-8<arm)return false;
            double level=arm+Math.floor((gain-arm+1e-8)/.10)*.10;
            double next=rounded(entry*(1+sign*level/100));
            if(sign*(next-stop)>1e-8&&sign*(p-next)>=-1e-8){armed=true;stop=next;return true;}
            return false;
        }
        boolean point(long at,double p){
            double gap=sign*(p-stop);
            if(gap< -1e-8||Math.abs(gap)<=1e-8&&(!armed||sign*(prior-stop)>1e-8)){
                exitAt=at;out=p;return true;
            }
            reached(p);prior=p;return false;
        }
        boolean candle(long at,Bar bar){
            if(point(at,bar.o()))return true;
            double worst=sign>0?bar.l():bar.h(),best=sign>0?bar.h():bar.l();
            double before=stop;boolean oldHit=sign*(worst-before)<-1e-8||
                Math.abs(worst-before)<1e-8&&(!armed||sign*(prior-before)>1e-8);
            boolean moved=reached(best);
            if(moved&&sign*(worst-stop)<=0)ambiguous=true;
            if(oldHit){exitAt=at;out=before;return true;}
            if(moved&&sign*(bar.c()-stop)<-1e-8){exitAt=at;out=bar.c();return true;}
            prior=bar.c();return false;
        }
    }
    static Result simulate(Setup s,String test){
        int wait=switch(test){case "WAIT_5S"->5;case "WAIT_15S"->15;case "WAIT_30S"->30;default->0;};
        double arm=switch(test){case "TRAIL_50"->.50;case "TRAIL_40"->.40;case "TRAIL_60"->.60;case "TRAIL_75"->.75;default->s.trailStartBps/100.;};
        double hard=2;
        if(test.equals("ATR_STOP")){
            if(!(s.atr>0))return Result.skip(test,"NO_PRIOR_ATR");
            hard=Math.min(2,Math.max(.5,s.atr*1.5));
        }
        long target=s.start+wait*1000L;
        if(!Rules.start(target)||target>=s.until)return Result.skip(test,"OUTSIDE_WINDOW");
        long latest=Math.min(target+2000,s.until-1);
        Book q=first(s.tape,target,latest);
        if(s.shortSide){
            // A depth-only stream print has no day change. Wait for contemporaneous evidence
            // inside this sample's window. Never back-date a later permitted price.
            if(!s.shortAtAlert)return Result.skip(test,"SHORT_GUARD_OR_UNKNOWN");
            q=null;
            for(int i=lower(s.tape,s.start);i<s.tape.size();i++){
                Book b=s.tape.get(i);if(b.at>latest)break;
                if(!b.usable()||!Double.isFinite(b.dayPct))continue;
                if(!b.permittedShort)return Result.skip(test,"SHORT_GUARD_OR_UNKNOWN");
                if(b.at>=target){q=b;break;}
            }
            if(q==null)return Result.skip(test,"SHORT_GUARD_OR_UNKNOWN");
        }
        if(q==null)return Result.skip(test,"NO_FRESH_QUOTE");
        if(q.spread()>30)return Result.skip(test,"WIDE_SPREAD");
        double price=q.entry(s.shortSide);
        if(s.low>0&&s.high>=s.low&&(price<s.low*.995||price>s.high*1.005))return Result.skip(test,"OUTSIDE_RANGE");
        long quantity=(long)Math.floor(s.cap/price+1e-9);
        if(quantity<1||quantity>q.size(s.shortSide))return Result.skip(test,"BUDGET_OR_DEPTH");
        int sign=s.shortSide?-1:1;
        if(test.equals("MOMENTUM")){
            if(!Double.isFinite(s.trend+s.excess))return Result.skip(test,"NO_PRIOR_MOMENTUM");
            if(sign*s.trend<=0||sign*s.excess<=0)return Result.skip(test,"FILTERED");
        }
        if(test.equals("BOOK_PRESSURE")){
            if(!Double.isFinite(q.l1))return Result.skip(test,"NO_PRESSURE");
            if(sign*q.l1<.15)return Result.skip(test,"FILTERED");
        }
        Path path=new Path(s,price,arm,hard);
        String basis="SAMPLED_QUOTES";
        int pos=lower(s.tape,q.at);
        long from=q.at;
        // A sparse full minute can use OHLCV. Never use a whole candle for a partial boundary minute.
        while(from<s.until&&path.exitAt==0){
            long next=Math.min(s.until,(from/60000+1)*60000);
            int k=minute(from),begin=pos;
            long last=from,gap=0;boolean any=false;
            while(pos<s.tape.size()&&s.tape.get(pos).at<next){
                var b=s.tape.get(pos++);
                if(!b.usable())continue;
                any=true;gap=Math.max(gap,b.at-last);last=b.at;
            }
            gap=Math.max(gap,next-last);
            if((!any||gap>3000)&&from%60000==0&&next-from==60000){
                if(k<0||k>=LENGTH||s.bars.bars[k]==null||!(s.bars.bars[k].v()>0))return Result.skip(test,"MISSING_PATH");
                basis="QUOTE_AND_MINUTE";
                if(path.candle(from,s.bars.bars[k]))break;
            }else{
                long prior=from;
                for(int i=begin;i<pos;i++){
                    var b=s.tape.get(i);if(!b.usable())continue;
                    if(b.at-prior>3000)path.ambiguous=true;
                    prior=b.at;if(path.point(b.at,b.exit(s.shortSide)))break;
                }
                if(path.exitAt==0&&(!any||next-prior>3000))path.ambiguous=true;
            }
            from=next;
        }
        if(path.exitAt==0){
            Book exit=first(s.tape,s.until,s.until+2000);
            if(exit!=null){path.out=exit.exit(s.shortSide);path.exitAt=exit.at;}
            else if(!s.bookExit&&s.bars.bars[EXIT]!=null&&s.bars.bars[EXIT].v()>0){
                basis="QUOTE_AND_MINUTE";path.out=s.bars.bars[EXIT].o();path.exitAt=s.until;
            }else return Result.skip(test,"NO_EXIT_QUOTE");
        }
        double charges=Rules.charges((s.shortSide?path.out:price)*quantity,(s.shortSide?price:path.out)*quantity);
        return new Result(test,"CLOSED",basis,q.at,price,quantity,arm,hard,path.exitAt,path.out,charges,
            sign*(path.out-price)*quantity-charges,path.ambiguous);
    }
}
