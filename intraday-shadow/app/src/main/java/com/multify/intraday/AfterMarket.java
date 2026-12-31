package com.multify.intraday;
import java.util.*;

/** Frozen comparison of independently recorded, qualified L1 samples. Never reads manual input. */
final class AfterMarket {
    record Observation(String symbol,String operation,String id,long at,double bid,double ask,double budget,double tick,boolean allow,int flags){}
    static List<String> evaluate(List<Observation> rows){
        List<String> lines=new ArrayList<>();
        for(double[] preset:new double[][]{{.50,.11,1.0},{.30,.15,.60},{.75,.20,1.0}}){
            ShadowEngine sim=new ShadowEngine();
            for(var e:rows){
                if("GAP".equals(e.operation)){sim.expire(e.symbol);continue;}
                var q=new ShadowEngine.Quote(e.at,e.bid,e.ask);
                switch(e.operation){
                    case "BUY","SHORT" -> {
                        // Historical release boundaries are fixed even if a variant is still open.
                        if(sim.booked(e.symbol)&&sim.open(e.symbol))sim.expire(e.symbol);
                        sim.release(e.id,e.symbol,q,e.budget,new ShadowEngine.Plan(e.tick,preset[0]/100,preset[1]/100,preset[2]/100),new Actions(e.flags),"SHORT".equals(e.operation));
                    }
                    case "BOOK" -> sim.book(e.id,e.symbol,q,e.allow,new Actions(e.flags),e.budget,new ShadowEngine.Plan(e.tick,preset[0]/100,preset[1]/100,preset[2]/100));
                    case "POST" -> sim.retryShort(e.id,e.symbol,sim.campaign(e.symbol),q,e.budget,new ShadowEngine.Plan(e.tick,preset[0]/100,preset[1]/100,preset[2]/100));
                    case "TICK" -> sim.tick(e.symbol,q,e.allow);
                    case "END" -> sim.end(e.symbol,q);
                    case "LOSS" -> sim.dailyExit(e.symbol,q);
                }
            }
            lines.add(String.format(Locale.ROOT,"%.2f / %.2f / %.2f %%",preset[0],preset[1],preset[2]));
            for(var kind:ShadowEngine.Leg.values()){
                Set<String> days=new HashSet<>();int n=0,open=0;double net=0;
                for(var p:sim.positions())if(p.leg==kind){
                    if(!p.closed()||!Double.isFinite(p.net())){open++;continue;}
                    n++;net+=p.net();days.add(Rules.day(p.enteredAt));
                }
                if(n+open>0)lines.add(String.format(Locale.ROOT,"%s • %d closed on %d dates • ₹%.2f • %d open or unknown",kind,n,days.size(),net,open));
            }
        }
        return lines;
    }
}
