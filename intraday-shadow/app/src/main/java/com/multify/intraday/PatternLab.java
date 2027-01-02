package com.multify.intraday;

import java.util.*;
import static com.multify.intraday.MarketStudy.*;

/** Frozen research hypotheses. No broker, signal dispatch, account or strategy settings. */
final class PatternLab {
    static final int HORIZON=5, SPACING=10, VERSION=1;
    static final double CAPITAL=20000, FRICTION=.0005;
    static final String[] FAMILIES={"BREAKOUT","CONTINUATION","REVERSAL","PULLBACK","DIVERGENCE"};
    static boolean family(String s){
        for(String k:FAMILIES)if(k.equals(s))return true;
        return false;
    }
    static String pattern(double[] x,int sign){
        if(sign!=1&&sign!=-1)throw new IllegalArgumentException();
        for(int i:new int[]{7,9,10,12,40,44})if(!Double.isFinite(x[i]))return "INSUFFICIENT";
        if((sign>0?x[33]:-x[34])>0)return "BREAKOUT";
        double trend=sign*x[12],last=sign*x[10],vw=sign*x[9];
        if(trend>=.20&&vw>0&&(sign>0?x[7]:100-x[7])>=65)return "CONTINUATION";
        if(trend<=-.20&&last>0)return "REVERSAL";
        if(vw>0&&trend<0&&last>0)return "PULLBACK";
        if(sign*x[44]>=.15&&sign*x[40]<0)return "DIVERGENCE";
        return "UNCLASSIFIED";
    }
    record Pick(int sign,String label){
        String side(){return sign==1?"LONG":sign==-1?"SHORT":"ABSTAIN";}
    }
    static Pick predict(double[] x){
        String a=pattern(x,1),b=pattern(x,-1);
        if(family(a)&&family(b))return new Pick(0,"CONFLICT");
        if(family(a))return new Pick(1,a);
        if(family(b))return new Pick(-1,b);
        return new Pick(0,a);
    }
    static String market(double[] x){
        if(!Double.isFinite(x[40]))return "INSUFFICIENT";
        String direction=x[40]>=.1?"UP":x[40]<=-.1?"DOWN":"SIDEWAYS";
        if(!Double.isFinite(x[47]))return direction+"_NO_BREADTH";
        return direction+(x[47]>=60?"_BROAD":x[47]<=40?"_WEAK":"_MIXED");
    }
    // A standardized 5-minute measurement. The rule has no price target and never picks a side from the outcome.
    static double net(Series s,int start,int sign){
        if(sign!=1&&sign!=-1)return NA;
        Outcome y=forward(s,start,HORIZON);
        if(y==null)return NA;
        double units=Math.floor(CAPITAL/(y.open()*(1+FRICTION)));
        if(!(units>0))return NA;
        double buy=units*(sign==1?y.open():y.last())*(1+FRICTION);
        double sell=units*(sign==1?y.last():y.open())*(1-FRICTION);
        return Math.round(100*(sell-buy-Rules.charges(buy,sell)))/100.;
    }
    static double lower(int wins,int n){
        if(n<=0)return NA;
        double p=(double)wins/n,z=1.95996398454,q=z*z/n;
        return Math.max(0,(p+q/2-z*Math.sqrt((p*(1-p)+q/4)/n))/(1+q));
    }
    static String evidence(int wins,int n,int total,int days,double net){
        if(n<50||days<10)return "COLLECTING";
        if(n!=total)return "INCOMPLETE";
        return lower(wins,n)>=.8&&net>0?"MEETS_RESEARCH_SCREEN":"BELOW_SCREEN";
    }
}
