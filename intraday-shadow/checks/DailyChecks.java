package com.multify.intraday;

import java.time.*;

final class DailyChecks {
    static int count;
    static void test(boolean v){count++;if(!v)throw new AssertionError("day risk check "+count);}
    static void near(double a,double b){test(Math.abs(a-b)<.00001);}
    public static void main(String[] args){
        DayRisk book=new DayRisk();
        test(book.room()==200000);test(book.permits(200000));test(!book.permits(200001));
        test(!book.permits(0));test(!book.hit());
        near(DayRisk.initial(100,.05,false),97.70);
        near(DayRisk.initial(100,.05,true),102.35);
        long first=DayRisk.required(300,100,.05,false);
        test(first==Math.ceil(100*(690+Rules.charges(30000,29310))));
        test(!book.permits(DayRisk.required(1000,100,.05,false)));
        book.add(false,300,100,0,0,0,0,100,97.70,true);
        test(book.room()==DayRisk.LIMIT-first);
        test(book.permits(first));
        book.add(true,300,100,0,0,0,0,100,102.35,true);
        test(book.positions==2&&!book.hit()&&!book.permits(first));
        test(book.permits(DayRisk.required(10,100,.05,true)));
        DayRisk partial=new DayRisk();
        partial.add(false,100,100,40,98,20,99,97,97.7,true);
        partial.add(true,100,120,0,0,60,119,124,122.75,true);
        near(partial.realized,-40);near(partial.floating,-280);
        near(partial.charges,Rules.charges(10000,9780)+Rules.charges(12100,12000)+
            (Rules.fee(3920)+Rules.fee(5860)-Rules.fee(9780))*1.18);
        DayRisk locked=new DayRisk();
        locked.add(false,300,100,0,0,0,0,96,97.7,true);
        test(!locked.hit());
        locked.add(true,300,100,0,0,0,0,103,102.35,true);
        test(locked.hit()&&locked.room()==0);
        DayRisk threshold=new DayRisk();threshold.realized=-1999.99;
        test(!threshold.hit());threshold.realized=-2000;test(threshold.hit());
        DayRisk unverified=new DayRisk();
        unverified.add(false,10,100,0,0,0,0,104,103,false);
        test(unverified.stale&&unverified.room()==0);
        unverified.add(true,10,100,12,100,0,0,100,102,true);test(unverified.incomplete);
        DayRisk profit=new DayRisk();profit.add(true,100,100,0,0,0,0,97,98,true);
        test(profit.net()>200&&profit.room()<200000);
        DayRisk done=new DayRisk();done.add(false,200,100,60,99,140,98,0,0,false);
        test(!done.stale&&!done.incomplete&&done.positions==0);near(done.realized,-340);
        for(int i=1;i<=200;i++)for(boolean sell:new boolean[]{false,true}){
            double entry=i*5+.05;long qty=17L*i;
            DayRisk check=new DayRisk();check.add(sell,qty,entry,0,0,0,0,entry,DayRisk.initial(entry,.05,sell),true);
            test(check.room()==Math.max(0,200000-DayRisk.required(qty,entry,.05,sell)));
        }
        long at=LocalDateTime.parse("2026-12-30T10:30:00").atZone(Rules.IST).toInstant().toEpochMilli();
        var sim=new ShadowEngine();var q=new ShadowEngine.Quote(at,100,100);
        var plan=new ShadowEngine.Plan(.05,.005,.001,.02);
        for(String sym:new String[]{"ABC","DEF","GHI","JKL","MNO","PQR","STU","VWX"}){
            test(sim.release("t"+sym,sym,q,10000,plan,new Actions(Actions.SIMPLE),false));
        }
        var risk=DayRisk.paper(sim,at+1,"ABC",100,100);
        test(risk.positions==8&&risk.permits(DayRisk.required(50,100,.05,false)));
        test(DayRisk.paper(sim,at+2,"ABC",55,55).hit());
        sim.dailyExit("ABC",new ShadowEngine.Quote(at+3,55,55));
        test(!sim.open("ABC")&&sim.open("DEF"));
        test(sim.positions().get(0).reason()==ShadowEngine.Exit.DAILY_LIMIT);
        test(DayRisk.paper(sim,at+4,"DEF",100,100).hit());
        test(DayRisk.paper(sim,at+86400000L,"",0,0).room()==DayRisk.LIMIT);
        System.out.println("Daily portfolio checks passed "+count);
    }
}
