package com.multify.intraday;

import static com.multify.intraday.ReviewReplay.*;
import static com.multify.intraday.MarketStudy.*;
import java.util.*;

final class ReviewChecks {
    static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("Study check "+checks);checks++;}
    static final long t=stamp("2026-12-30",75);
    static Book at(int sec,double price,boolean allowed){
        return new Book(t+1000*sec,price,price,1000,1000,allowed,.3,.2,.1,1,100,"SAMPLE");
    }
    static Setup set(List<Book> books,boolean sell,int end,Series bars){
        return new Setup(t,t+end*1000,true,sell,10000,.05,99,101,.5,.5,.4,true,books,bars,StepStop.ARM);
    }
    public static void main(String[] args){
        var history=new ArrayList<Book>();
        for(int i=0;i<60;i++)history.add(at(i,100+i*.01,true));
        var setup=set(history,false,58,EMPTY);
        for(String name:CASES){
            var row=simulate(setup,name);check(row.usable());check(row.quantity()>0);check(row.fees()>0);
        }
        check(simulate(setup,"WAIT_5S").entryAt()==t+5000);
        check(simulate(setup,"WAIT_15S").entryAt()==t+15000);
        check(simulate(setup,"WAIT_30S").entryAt()==t+30000);
        check(simulate(setup,"ATR_STOP").hardPct()==.75);
        check(simulate(setup,"CURRENT").hardPct()==2);
        check(simulate(setup,"CURRENT").armPct()==.3);
        check(simulate(setup,"TRAIL_75").armPct()==.75);
        var changed=new Setup(t,t+58000,true,false,10000,.05,99,101,.5,.5,.4,true,history,EMPTY,35);
        check(simulate(changed,"CURRENT").armPct()==.35);
        check(simulate(changed,"WAIT_5S").armPct()==.35);
        check(simulate(changed,"TRAIL_50").armPct()==.50);
        var streamOnly=new Book(t,100,100,1000,1000,false,0,0,0,Double.NaN,10,"STREAM");
        var recovered=set(Arrays.asList(streamOnly,at(1,99.9,true),at(2,99.7,true)),true,2,EMPTY);
        check(simulate(recovered,"CURRENT").entryAt()==t+1000);
        check(!simulate(set(Arrays.asList(streamOnly,at(1,99.9,false),at(2,99.7,true)),true,3,EMPTY),"CURRENT").usable());
        var absent=set(Collections.emptyList(),false,30,EMPTY);
        check(first(history,t+70000,t+71000)==null);
        check(simulate(absent,"CURRENT").status().equals("NO_FRESH_QUOTE"));
        var shortSetup=set(Arrays.asList(at(0,100,false),at(1,99,true)),true,1,EMPTY);
        check(simulate(shortSetup,"CURRENT").status().equals("SHORT_GUARD_OR_UNKNOWN"));
        for(boolean shortSide:new boolean[]{false,true}){
            int d=shortSide?-1:1;
            var books=Arrays.asList(at(0,100,true),at(1,100+d*.5,true),at(2,100+d*.6,true),
                    at(3,100+d*.55,true),at(4,100+d*.7,true));
            var hit=simulate(set(books,shortSide,4,EMPTY),"CURRENT");
            check(hit.usable());check(hit.exitAt()==t+3000);check(Math.abs(hit.net()+hit.fees()-55)<.00001);
            check(simulate(set(books,shortSide,4,EMPTY),"TRAIL_75").exitAt()==t+4000);
            var crash=simulate(set(Arrays.asList(at(0,100,true),at(1,100-d*3,true)),shortSide,4,EMPTY),"CURRENT");
            check(crash.usable()&&crash.net()<-300);
        }
        var sparse=set(Arrays.asList(at(0,100,true),at(20,101,true)),false,20,EMPTY);
        check(simulate(sparse,"CURRENT").ambiguous());check(!simulate(sparse,"CURRENT").usable());
        var bars=new Series();bars.add(75,new Bar(100,103,97,102,10000));
        var tie=set(Arrays.asList(at(0,100,true),at(60,102,true)),false,60,bars);
        check(simulate(tie,"CURRENT").ambiguous());
        check(simulate(set(history,true,50,bars),"BOOK_PRESSURE").status().equals("FILTERED"));
        check(simulate(set(history,true,50,bars),"MOMENTUM").status().equals("FILTERED"));
        System.out.println("Read-only replay checks passed "+checks);
    }
}
