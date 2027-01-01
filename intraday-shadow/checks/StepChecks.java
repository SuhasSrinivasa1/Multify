package com.multify.intraday;
import static com.multify.intraday.CoreChecks.*;
import static com.multify.intraday.Actions.*;
import static com.multify.intraday.ShadowEngine.*;

public final class StepChecks {
    static final Plan plan=new Plan(.05,StepStop.ARM/10000.,.001,StepStop.HARD);
    static final Actions cfg=new Actions(SIMPLE);
    static ShadowEngine open(Actions flags){
        var e=new ShadowEngine();
        check(e.release("buy","ABC",q(1,100),20000,plan,flags,false),"release");
        return e;
    }
    static void sell(ShadowEngine e,long at,double price,boolean allow,Actions flags){
        check(e.book("book","ABC",q(at,price),allow,flags,20000,plan),"matched sell");
    }
    public static void main(String[] args){
        check(StepStop.parseStart(".35")==35&&StepStop.parseStart("0,15")==15,"decimal entry");
        check(StepStop.percent(30).equals("0.30"),"two decimal places");
        for(String bad:new String[]{"","0","-1","0.305","10.01","3e1","NaN","1%"}) {
            boolean rejected=false;
            try{StepStop.parseStart(bad);}catch(IllegalArgumentException e){rejected=true;}
            check(rejected,"invalid percentage "+bad);
        }
        for(int start:new int[]{1,15,20,30,35,50,75,100,1000})for(int direction:new int[]{1,-1}){
            StepStop custom=new StepStop(100,direction>0,.01,.02,start);
            check(!custom.update(100+direction*(start-1)/100.)&&!custom.armed(),"before custom start");
            eq(custom.stop(),100-direction*2,"initial 2% stop");
            for(int offset:new int[]{0,1,9,10,11,29,39,65}){
                check(!custom.update(100+direction*(start+offset)/100.),"custom forward");
                check(custom.lockedBps()==start+offset/10*10,"steps relative to start");
                eq(custom.stop(),100+direction*(start+offset/10*10)/100.,"custom trigger");
            }
            check(custom.update(100+direction*(start+59)/100.),"retracement");
        }
        var avg=new StepStop.Fills();
        avg.add(2,98);avg.add(1,104);eq(avg.average(),100,"volume weighted average");check(avg.units()==3,"fill units");
        for(boolean buy:new boolean[]{true,false}){
            int dir=buy?1:-1;
            var t=new StepStop(avg.average(),buy,.05,.01);
            eq(t.stop(),100-dir,"one percent stop");
            check(!t.update(100+dir*.29)&&!t.armed(),"below threshold");
            check(!t.update(100+dir*.30)&&t.armed(),"first threshold");
            eq(t.stop(),100+dir*.3,"no gap at activation");
            check(!t.update(100+dir*.3),"repeated quote is not an exit");
            check(t.update(100+dir*.25),"0.25 after 0.30");
            var h=new StepStop(100,buy,.01,.02);
            eq(h.stop(),100-dir*2,"two percent stop");
            check(!h.update(100-dir*1.99),"under hard");check(h.update(100-dir*2),"at hard");
            var complete=new StepStop(100,buy,.01,.01);
            for(int bps=30;bps<=160;bps++){
                check(!complete.update(100+dir*bps/100.0),"favorable mark "+bps);
                check(complete.lockedBps()==bps/10*10,"stair step "+bps);
                eq(complete.stop(),100+dir*(bps/10)*.1,"locked level");
            }
            check(complete.update(100+dir*1.59),"crossed highest step");
        }
        for(double price:new double[]{98,98.5,99,99.5,100.02,100.25,100.49,100.5,100.8,101,101.09}){
            var e=open(cfg);var l=e.positions().get(0);check(l.qty==100,"reserve half");
            sell(e,2,price,true,cfg);check(l.closed()==(price<100.3),"sell outcome "+price);
            if(price>=100.3){check(l.armed(),"armed on sell");eq(l.stop(),Math.floor(price*10+.0001)/10.0,"peak floor");}
            check(e.positions().size()==2,"one short created");
            var s=e.positions().get(1);check(s.side==Side.SHORT&&s.enteredAt==2,"short now");
            eq(s.entry,price,"new basis");
            check(s.qty==(long)Math.floor(10000/price),"same allocation for early, late and gap reversal");
            check(s.entry*s.qty<=10000.0001,"never double the short");
            check(e.reversalUnits("ABC",price,20000)==s.qty,"depth matches order size");
            check((l.closed()?0:l.qty*l.entry)+s.qty*s.entry<=20000.00001,"shared ceiling");
            check(!e.book("duplicate","ABC",q(3,price),true,cfg,20000,plan),"ignore repeat");
        }
        var consistent=open(cfg);consistent.tick("ABC",q(2,100.8));sell(consistent,3,100.8,true,cfg);
        check(!consistent.positions().get(0).closed(),"0.80 preserved");
        consistent.tick("ABC",q(4,100.15));
        var l=consistent.positions().get(0);var s=consistent.positions().get(1);
        check(l.reason()==Exit.TRAIL_STOP,"long hits trail");eq(l.exitPrice(),100.15,"gap uses executable bid");
        check(s.armed()&&!s.closed(),"short trails on its own basis");
        consistent.tick("ABC",q(5,100.25));check(s.reason()==Exit.TRAIL_STOP,"short covered");
        var dual=new Actions(SIMPLE|COUNTER);
        var two=open(dual);sell(two,2,100.8,true,dual);
        check(two.open("ABC")&&two.positions().size()==2,"no stacked short");
        check(!two.positions().get(0).closed()&&!two.positions().get(1).closed(),"both active");
        eq(two.positions().get(1).entry,100,"existing basis");
        var gap=open(dual);sell(gap,2,102,true,dual);
        check(gap.positions().get(1).reason()==Exit.HARD_STOP,"initial short stopped");
        check(gap.positions().size()==3&&gap.positions().get(2).entry==102,"one fresh SELL after hard stop");
        var early=open(dual);sell(early,2,99.25,true,dual);
        check(early.positions().get(0).closed()&&early.positions().get(1).armed(),"long exit keeps short stop");
        check(early.positions().size()==2,"no extra entry");
        var off=new Actions(SIMPLE&~POST);
        var only=open(off);sell(only,2,99.9,true,off);
        check(only.positions().get(0).qty==200&&!only.open("ABC"),"short switch off");
        var paused=open(cfg);sell(paused,2,100.25,false,cfg);
        check(!paused.open("ABC")&&paused.positions().size()==1,"pause allows exit");
        var irregular=new StepStop(100.05,true,.05,.01);
        check(!irregular.update(100.35)&&!irregular.armed(),"below unrounded 0.3%");
        check(!irregular.update(100.40)&&irregular.armed(),"first executable tick");
        eq(irregular.stop(),100.40,"round toward protected gain");
        System.out.println("PASS: "+n+" fixed-step, weighted fill, combined exit and entry checks.");
    }
}
