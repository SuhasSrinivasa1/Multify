package com.multify.intraday;
import static com.multify.intraday.CoreChecks.*;
import static com.multify.intraday.SignalParser.Type.*;
import java.util.concurrent.*;
import java.time.*;

public class RiskChecks {
    static String fixture(String s){return "✅ Released: Equity Intraday Trade\n🔶 Stock Name: "+s+"\n🔶 Target: 1,355\n🔶 Entry Range: 1,296.20-1,298.20\n🔶 Stop Loss: 1,280";}
    static long at(String time){return LocalDateTime.parse(time).atZone(Rules.IST).toInstant().toEpochMilli();}
    public static void main(String[] args)throws Exception{
        var evt=SignalParser.parse(fixture("PGIL"));
        check(evt.type()==RELEASE&&evt.low()==1296.2&&evt.high()==1298.2,"paid fixture");
        check(SignalParser.parse(fixture("ABC").replace("1,355","1,240").replace("1,280","1,310")).type()==SHORT_OBSERVATION,"bearish");
        check(SignalParser.parse("✅ Book Profit : PGIL\nExit Price: 1,321\nReturns 🚀 : 1.83% on capital").exit()==1321,"book");
        for(String header:new String[]{"Cancelled:","Update:","Do not buy","Corrected:","","Revised:"})
            check(SignalParser.parse(fixture("PGIL").replace("Released:",header)).type()==UNKNOWN,"blocked "+header);
        for(String bad:new String[]{"Do not Book Profit: PGIL","Book Profit: PGIL - cancelled", "Book Profit: PGIL\nBook Profit: ABC",
            fixture("PGIL")+"\nTarget: 12",fixture("PGIL")+"\nStop Loss: 99",fixture("PGIL")+"\nEntry Range: 9-10",
            fixture("PGIL").replace("1,355","1,,355"),fixture("PGIL")+"\nCancelled"})
            check(SignalParser.parse(bad).type()==UNKNOWN,bad);
        check(SignalParser.parse("✅ Book Profit : GALAPREC\nExit Price: 1504\nReturns 🚀 : 1.14% on capital\nDuration ⏳: Intraday").type()==BOOK_PROFIT,"screenshot profit");
        check(SignalParser.parse("BUY SUBMITTED • INTRADAY • TARSONS • qty 292").type()==BUY_SUBMITTED,"ack");
        check(SignalParser.parse("Unprotected Filled Quantity").type()==SAFETY_PAUSE,"safety");
        for(String bad:new String[]{"FREE","Re-entry","MCX","F&O","Option","SELL","Pre Free","Stock Name: XYZ"})check(SignalParser.parse(bad+"\n"+fixture("ABC")).type()==UNKNOWN,bad);
        check(!Rules.reject(10,11,0,0,0,0,0).isEmpty(),"empty");
        check(!Rules.reject(10,11,0,100,101,20,20).isEmpty(),"spread");
        check(!Rules.reject(10,4011,0,100,100,20,20).isEmpty(),"stale");
        check(!Rules.reject(10,11,12,100,100,20,20).isEmpty(),"out of order");
        check(Rules.reject(10,11,0,100,100.1,20,20).isEmpty(),"fresh");
        check(Rules.retry("23",0)==23000,"retry");
        check(Rules.start(at("2026-12-30T09:15")),"open");
        check(!Rules.start(at("2026-12-30T15:00")),"entries closed");
        check(Rules.session(at("2026-12-30T15:10")).equals("Close studies"),"exit");
        check(!Rules.start(at("2026-12-25T10:00"))&&!Rules.start(at("2027-01-26T10:00")),"holiday");
        check(!Rules.start(at("2026-11-08T14:30")),"special blocked");
        check(Rules.expiry(at("2026-12-30T09:00"))==at("2026-12-31T06:00"),"daily");
        eq(Rules.quantize(99.979,.05,true),99.95,"floor");eq(Rules.quantize(99.979,.05,false),100,"ceil");
        eq(Rules.fee(100),2.5,"min cap");eq(Rules.fee(3000),5,"floor");eq(Rules.fee(50000),20,"cap");
        eq(Rules.charges(20000,20000),54.34344,"round trip");
        ShadowEngine e=new ShadowEngine();var p=new ShadowEngine.Plan(.05,.005,.0011,.01);
        check(!e.release("small","A",q(1,100),99,p),"budget too low");
        e.release("a","A",q(2,100),20000,p);
        e.tick("A",q(3,100.5));var l=e.positions().get(0);
        check(l.armed()&&l.activation==3,"exact arm");eq(l.stop(),100.35,"tick");
        check(e.positions().size()==3,"confirmed");
        e.tick("A",q(4,99.2));check(l.net()<0&&l.closed(),"gap net");check(e.positions().get(1).armed(),"short arm");
        e.expire("A");check(Double.isNaN(e.positions().get(1).net()),"no invented fill");
        Safety b=new Safety();
        check(b.reserve("A","x",1,2,1,100,90,120)==null,"insufficient");
        check(b.reserve("A","x",1,3,2,100,90,60)==null,"lot");
        var x=b.reserve("A","x",1,3,1,100,90,60);check(x!=null,"reserve");
        x.fill(1,false,99);check(!x.safe(),"unprotected");
        check(b.reserve("B","u",1,1,1,100,20,10)==null,"block new");
        check(x.requestProtection(),"create");check(!x.requestProtection(),"only one in flight");
        x.fill(3,true,99);x.verified("stop",1,99);check(!x.safe()&&x.requestProtection(),"resize");
        x.verified("stop",3,99);check(x.safe(),"all covered");
        check(b.reserve("B","u",1,1,1,100,50,45)==null,"reserved capital");
        x.tighten(100);check(x.requestProtection(),"modify");x.tighten(101);x.tighten(100.5);check(x.desired==101&&!x.requestProtection(),"coalesce");
        x.verified("stop",3,100);check(x.confirmed==100&&x.requestProtection(),"follow up");x.verified("stop",3,101);
        b.disarmed=true;check(x.exitIntent()&&!x.exitIntent(),"one exit while disarmed");
        x.reconcileExit(1,2,true,false);check(!x.safe(),"partial sale");
        x.reconcileExit(3,0,false,true);check(!x.safe(),"stop not cleared");
        x.reconcileExit(3,0,true,true);check(x.phase==Safety.Phase.FLAT,"confirmed flat");
        b.disarmed=false;check(b.reserve("A","x",-1,3,1,100,90,60)==null,"idempotent");
        var y=b.reserve("A","y",-1,3,1,100,90,60);y.fill(3,true,101);y.requestProtection();y.verified(null,3,101);
        check(!y.safe()&&!y.requestProtection(),"unknown ID no retry");check(y.alert().contains("UNPROTECTED POSITION"),"alert");
        check(b.reserve("A","z",1,1,1,100,20,10)==null,"no reversal");
        var z=new Safety.Exposure("z",-1,2,200);z.fill(2,true,101);z.requestProtection();z.verified("a",2,101);
        z.tighten(99);z.tighten(102);check(z.desired==99,"short tighten");z.requestProtection();z.fail();check(!z.safe()&&!z.requestProtection(),"failed modification");
        var w=new Safety.Exposure("w",1,2,200);w.fill(0,true,99);check(w.phase==Safety.Phase.FLAT,"reject");
        var shared=new Safety();var pool=Executors.newFixedThreadPool(2);
        var one=pool.submit(()->shared.reserve("A","a",1,1,1,80,80,60));var two=pool.submit(()->shared.reserve("B","b",1,1,1,80,80,60));
        check((one.get()!=null)^(two.get()!=null),"concurrency");pool.shutdown();
        System.out.println("PASS: "+n+" risk, parser and quote checks.");
    }
}
