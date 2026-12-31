package com.multify.intraday;

/** Snapshot on one execution lane. No order I/O or authorization lives here. */
final class DayRisk {
    static final long LIMIT = 200_000; // paise
    static final String SKIP = "Skipped · full size exceeds ₹2,000 daily risk";
    static final String LOCK = "Daily loss limit · entries locked for today";
    static final String WAIT = "Check today's fills and fresh prices before new risk";
    double realized, floating, charges;
    private double atStops;
    boolean incomplete,stale;
    int positions;
    void reserve(double rupees){charges+=rupees;atStops-=rupees;}
    double net(){return realized+floating-charges;}
    double projected(){return Math.min(net(),atStops);}
    private static long down(double rupees){return (long)Math.floor(rupees*100+1e-7);}
    boolean hit(){return down(net())<=-LIMIT;}
    long room(){return incomplete||stale?0:Math.max(0,LIMIT+down(projected()));}
    boolean permits(long cost){return !hit()&&cost>0&&cost<=room();}

    // Match the broker stop-limit cushion, rounded outwards by exchange tick.
    static double limit(double trigger,double tick,boolean sell){
        double pad=Math.max(tick,trigger*.003);
        return Rules.quantize(trigger+(sell?pad:-pad),tick,!sell);
    }
    static double initial(double entry,double tick,boolean sell){
        return limit(new StepStop(entry,!sell,tick,StepStop.HARD).stop(),tick,sell);
    }
    static long required(long units,double entry,double tick,boolean sell){
        if(units<=0||!Double.isFinite(entry+tick)||tick<=0||entry<=tick)return Long.MAX_VALUE;
        double out=initial(entry,tick,sell);
        if(out<=0||!Double.isFinite(out))return Long.MAX_VALUE;
        double fees=cost(sell,units*entry,0,units*out);
        return -down((sell?entry-out:out-entry)*units-fees);
    }
    private static double cost(boolean sell,double entry,double stop,double other){
        double exit=stop+other;
        // A broker stop and a separate residual exit are billed as separate orders.
        double split=Rules.fee(stop)+Rules.fee(other)-Rules.fee(exit);
        return (sell?Rules.charges(exit,entry):Rules.charges(entry,exit))+Math.max(0,split)*1.18;
    }
    void add(boolean sell,long qty,double avg,long stopped,double avgS,long exited,double avgX,
             double mark,double protective,boolean fresh){
        if(qty<=0||stopped<0||exited<0||stopped>qty||exited>qty-stopped||avg<=0||
            stopped>0&&avgS<=0||exited>0&&avgX<=0||!Double.isFinite(avg+avgS+avgX)){
            incomplete=true;return;
        }
        long left=qty-stopped-exited;
        if(left==0)mark=protective=avg;
        if(!Double.isFinite(mark)||mark<=0){mark=avg;fresh=false;}
        if(!Double.isFinite(protective)||protective<=0){incomplete=true;protective=avg;}
        if(left>0){positions++;if(!fresh)stale=true;}
        int sign=sell?-1:1;
        double closed=sign*((avgS-avg)*stopped+(avgX-avg)*exited);
        realized+=closed;
        floating+=sign*(mark-avg)*left;
        charges+=cost(sell,qty*avg,stopped*avgS,exited*avgX+left*mark);
        // Never fund another entry from an unrealised gain. Reserve the worse of mark and stop limit.
        double adverse=sell?Math.max(avg,Math.max(mark,protective)):Math.min(avg,Math.min(mark,protective));
        atStops+=closed+sign*(adverse-avg)*left-cost(sell,qty*avg,stopped*avgS,exited*avgX+left*adverse);
    }

    static DayRisk paper(ShadowEngine engine,long now,String symbol,double bid,double ask){
        DayRisk r=new DayRisk();
        String day=Rules.day(now);
        for(var p:engine.positions()){
            if(!day.equals(Rules.day(p.enteredAt)))continue;
            boolean sell=!p.isLong(),current=p.symbol.equals(symbol)&&!p.closed();
            if(p.reason()==ShadowEngine.Exit.UNRESOLVED){r.incomplete=true;continue;}
            double price=current?(sell?ask:bid):p.mark();
            boolean fresh=current||now>=p.lastQuoteAt()&&now-p.lastQuoteAt()<=3000;
            r.add(sell,p.qty,p.entry,0,0,p.closed()?p.qty:0,p.closed()?p.mark():0,
                  price,limit(p.stop(),p.plan.tick(),sell),fresh);
        }
        return r;
    }
}
