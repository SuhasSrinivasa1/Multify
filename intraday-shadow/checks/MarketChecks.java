package com.multify.intraday;

import java.util.*;
import static com.multify.intraday.MarketStudy.*;

public final class MarketChecks {
    static int count;
    static final String DATE="2026-12-30";
    static void check(boolean value){count++;if(!value)throw new AssertionError("check "+count);}
    static void eq(double x,double y){check(Math.abs(x-y)<1e-8);}
    static Series trend(int n){
        Series s=new Series();
        for(int k=0;k<n;k++)s.add(k,new Bar(100+k,102+k,99+k,101+k,100+k));
        return s;
    }
    public static void main(String[] args){
        check(NAMES.length==50&&new HashSet<>(Arrays.asList(NAMES)).size()==50);
        Map<String,Series> m=new HashMap<>();Series s=trend(LENGTH);
        for(String name:PEERS)m.put(name,s);
        m.put(INDEX[0],s);m.put(PROXY[1],s);
        Frame f=new Frame(DATE,31,m);
        check(f.bank.equals("BANKBEES")&&f.index.equals("NIFTY")&&f.peers==12);
        double[] x=features(s,f);
        for(double value:x)check(Double.isFinite(value));
        eq(x[0],31);eq(x[1],3);eq(x[2],131);eq(x[3],31);
        eq(x[12],500.0/126);eq(x[19],130);eq(x[20],640);eq(x[25],100);eq(x[26],300.0/131);
        eq(x[38],100);eq(x[44],0);eq(x[47],100);eq(x[49],0);
        // Replace both signal and future bars with extreme values. No feature may change.
        Bar big=new Bar(1000,2000,5,1500,999999);
        for(int k=31;k<LENGTH;k++)s.bars[k]=big;
        check(Arrays.equals(x,features(s,new Frame(DATE,31,m))));
        double[] early=features(s,new Frame(DATE,0,m));for(int k=2;k<50;k++)check(Double.isNaN(early[k]));
        for(int k=0;k<LENGTH;k++)check(minute(stamp(DATE,k))==k);
        Series gaps=trend(12);gaps.bars[8]=null;
        double[] partial=features(gaps,new Frame(DATE,12,new HashMap<>()));
        check(Double.isNaN(partial[3])&&Double.isNaN(partial[12])&&Double.isFinite(partial[11]));
        check(forward(gaps,5,6)==null);check(forward(gaps,10,3)==null);check(forward(gaps,-1,1)==null);
        var result=forward(trend(30),10,5);eq(result.open(),110);eq(result.last(),115);eq(result.gain(),500.0/110);
        eq(result.low(),-100.0/110);eq(result.high(),600.0/110);
        Series flat=new Series();flat.add(0,new Bar(100,100,100,100,0));
        check(forward(flat,0,1)==null);
        double[] flatRow=features(flat,new Frame(DATE,1,m));
        check(Double.isNaN(flatRow[7])&&Double.isNaN(flatRow[9])&&Double.isNaN(flatRow[30]));
        try{flat.add(0,big);check(false);}catch(IllegalArgumentException good){count++;}
        System.out.println("PASS: "+count+" market feature, cutoff, missing minute and outcome checks.");
    }
}
