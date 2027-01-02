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
        check(NAMES.length==200&&new HashSet<>(Arrays.asList(NAMES)).size()==200);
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
        eq(x[50],100*(131./128-1));eq(x[55],100);eq(x[68],3);eq(x[69],0);
        eq(x[170],s.ret(31,3));eq(x[172],0);eq(x[179],50);eq(x[199],50);
        check(PatternLab.predict(x).sign()==1);
        check(PatternLab.predict(x).label().equals("CONTINUATION"));
        check(PatternLab.net(s,32,1)>0&&PatternLab.net(s,32,-1)<0);
        check(Double.isNaN(PatternLab.net(s,32,0)));
        check(PatternLab.lower(40,50)<.8&&PatternLab.lower(50,50)>.8);
        check(PatternLab.evidence(48,50,50,9,10).equals("COLLECTING"));
        check(PatternLab.evidence(48,50,55,10,10).equals("INCOMPLETE"));
        check(PatternLab.evidence(40,50,50,10,10).equals("BELOW_SCREEN"));
        check(PatternLab.evidence(48,50,50,10,10).equals("MEETS_RESEARCH_SCREEN"));
        check(PatternLab.evidence(48,50,50,10,-1).equals("BELOW_SCREEN"));
        for(int side:new int[]{1,-1}){
            double[] y=new double[200];
            y[7]=side==1?80:20;y[9]=side;y[12]=side*.22;y[10]=side;
            check(PatternLab.predict(y).sign()==side);
            y[side==1?33:34]=side;check(PatternLab.pattern(y,side).equals("BREAKOUT"));
            y[33]=0;y[34]=0;y[12]=-side*.21;check(PatternLab.pattern(y,side).equals("REVERSAL"));
            y[12]=-side*.15;check(PatternLab.pattern(y,side).equals("PULLBACK"));
            y[12]=0;y[40]=-side*.2;y[44]=side*.2;check(PatternLab.pattern(y,side).equals("DIVERGENCE"));
            y[side==1?34:33]=-side;check(PatternLab.predict(y).label().equals("CONFLICT"));
        }
        // Replace both signal and future bars with extreme values. No feature may change.
        Bar big=new Bar(1000,2000,5,1500,999999);
        for(int k=31;k<LENGTH;k++)s.bars[k]=big;
        check(Arrays.equals(x,features(s,new Frame(DATE,31,m))));
        double[] early=features(s,new Frame(DATE,0,m));for(int k=2;k<NAMES.length;k++)check(Double.isNaN(early[k]));
        for(int k=0;k<LENGTH;k++)check(minute(stamp(DATE,k))==k);
        Series gaps=trend(12);gaps.bars[8]=null;
        double[] partial=features(gaps,new Frame(DATE,12,new HashMap<>()));
        check(Double.isNaN(partial[3])&&Double.isNaN(partial[12])&&Double.isFinite(partial[11]));
        check(Double.isNaN(partial[70])&&Double.isNaN(partial[170]));
        check(PatternLab.predict(partial).sign()==0);
        check(Double.isNaN(PatternLab.net(gaps,5,1)));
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
