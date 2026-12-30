package com.multify.intraday;
import static com.multify.intraday.CoreChecks.*;
import static com.multify.intraday.Actions.*;

public final class RoutingChecks {
    static final ShadowEngine.Plan rule=new ShadowEngine.Plan(.05,.005,.0011,.01);
    static final Actions standard=new Actions(DEFAULT);
    static final Actions both=new Actions(DEFAULT|COUNTER);
    static ShadowEngine start(Actions flags,boolean direct){
        var e=new ShadowEngine();
        check(e.release("id","ABC",q(1,100),20000,rule,flags,direct),"start");
        return e;
    }
    public static void main(String[] args){
        ShadowEngine e=start(standard,false);
        var buy=e.positions().get(0);check(e.positions().size()==1&&buy.qty==200,"default long");
        e.tick("ABC",q(2,100.5));check(buy.armed()&&e.positions().size()==1,"trail without extras");
        check(e.book("s","ABC",q(3,100.40),false,standard,20000,rule),"paused exit");
        check(!e.open("ABC")&&buy.reason()==ShadowEngine.Exit.BOOK_PROFIT,"closed without reversal");
        check(e.release("new","ABC",q(4,100),5000,rule,standard,false),"new campaign after exit");
        check(e.positions().get(1).qty==50,"budget changed");
        var dual=start(both,false);
        check(dual.positions().size()==2&&dual.positions().stream().allMatch(p->p.qty==100),"split");
        check(dual.positions().get(0).side!=dual.positions().get(1).side,"opposite sides");
        check(dual.book("b","ABC",q(2,101),true,both,20000,rule),"two closes");
        check(!dual.open("ABC")&&dual.positions().size()==2,"no extra short");
        check(!dual.book("again","ABC",q(3,100),true,both,20000,rule),"duplicate exit");
        var only=new Actions(COUNTER|CLOSE);var shortOnly=start(only,false);
        check(shortOnly.positions().size()==1&&shortOnly.positions().get(0).side==ShadowEngine.Side.SHORT,"short only");
        var direct=start(new Actions(DIRECT|CLOSE),true);
        check(direct.positions().get(0).leg==ShadowEngine.Leg.DIRECT_SHORT,"bear release");
        direct.book("cover","ABC",q(2,99),true,new Actions(DEFAULT|POST),3000,rule);
        check(!direct.open("ABC")&&direct.positions().size()==1,"bear exit no reversal");
        var hold=start(new Actions(BUY),false);
        hold.book("book","ABC",q(2,101),true,new Actions(BUY),20000,rule);
        check(hold.open("ABC")&&!hold.positions().get(0).armed(),"hold fixed");
        hold.tick("ABC",q(3,98));check(!hold.open("ABC")&&hold.positions().get(0).reason()==ShadowEngine.Exit.HARD_STOP,"fixed stop");
        var seq=start(standard,false);
        seq.book("sell","ABC",q(2,100),true,new Actions(DEFAULT|POST),3000,rule);
        check(seq.positions().size()==2&&seq.positions().get(0).closed()&&seq.positions().get(1).qty==30,"post short");
        check(!seq.release("late","ABC",q(3,100),5000,rule,standard,false),"no new call with open short");
        check(!new ShadowEngine().release("x","ABC",q(1,100),190,rule,both,false),"dual too small");
        check(!new ShadowEngine().release("x","ABC",q(1,100),20000,rule,new Actions(0),false),"observe only");
        check(!new ShadowEngine().release("x","ABC",q(1,100),20000,rule,standard,true),"bear off");
        check(!Actions.parse("garbage").eligible(false),"corrupt settings");
        try{new Actions(POST);throw new AssertionError("post without close");}catch(IllegalArgumentException ok){n++;}
        check(both.entryBlock(false,20000,100,101,100,100,100,100).isEmpty(),"depth split");
        check(!both.entryBlock(false,20000,100,101,100,100,99,100).isEmpty(),"reject thin dual");
        check(standard.entryBlock(false,20000,100,101,100,100,1,200).isEmpty(),"ask depth");
        check(!only.entryBlock(false,20000,100,101,99,99.1,500,500).isEmpty(),"short drift");
        check(Rules.fresh(10,20,10,100,100,200,200).isEmpty(),"same trade new depth");
        check(!Rules.fresh(9,20,10,100,100,200,200).isEmpty(),"old trade");
        check(!Rules.fresh(9,4010,9,100,100,200,200).isEmpty(),"stale depth");
        var queue=new QuoteQueue();
        queue.alert("SLOW",false);check("SLOW".equals(queue.next(0)),"first immediately");
        queue.complete("SLOW",0,false);eq(queue.waitMs(0),5000,"standard");
        queue.alert("ENTRY",false);queue.alert("EXIT",true);check(queue.next(299)==null,"pacing");
        check("EXIT".equals(queue.next(300)),"exit preempts");queue.complete("EXIT",300,true);
        check("ENTRY".equals(queue.next(600)),"entry next");queue.complete("ENTRY",600,true);
        check("EXIT".equals(queue.next(900)),"active rotates");
        queue.clear();queue.alert("ABC",false);queue.next(1500);queue.complete("ABC",1500,true);
        eq(queue.waitMs(1500),350,"fast target");eq(queue.waitMs(1900),0,"no added network wait");
        check("ABC".equals(queue.next(1900)),"fast next");
        queue.forget("ABC");check(queue.size()==0&&queue.next(3000)==null,"sleep empty");
        System.out.println("PASS: "+n+" routing, budget and scheduling checks.");
    }
}
