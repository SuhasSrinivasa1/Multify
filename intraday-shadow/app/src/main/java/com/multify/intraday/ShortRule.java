package com.multify.intraday;

import org.json.JSONObject;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** One hard veto for all new short legs. A position exit never needs a day-change field. */
record ShortRule(double percent,boolean over,long observedAt) {
    ShortRule(double percent,boolean over){this(percent,over,0);}
    ShortRule at(long stamp){return new ShortRule(percent,over,stamp);}
    long validUntil(long quoteTime){return (observedAt==0?quoteTime:Math.min(observedAt,quoteTime))+3000;}
    static final String LIMIT="No short · above +3% today";
    static final String MISSING="No short · day change unavailable";
    static final String WAIT="Checking today's change";
    static final ShortRule UNKNOWN=new ShortRule(Double.NaN,false);
    static final class Held extends ReadOnly.Fault {Held(String label){super(label);}}
    boolean known(){return Double.isFinite(percent)&&percent> -100;}
    boolean allowed(){return known()&&!over&&percent<=3;}
    String reason(){
        if(!known())return MISSING;
        return allowed()?"":LIMIT+String.format(Locale.ROOT," (%+.4f%%)",percent);
    }
    void require()throws Held{if(!allowed())throw new Held(reason());}
    static ShortRule from(JSONObject q){
        if(q==null)return UNKNOWN;
        double pct=q.optDouble("day_change_perc",Double.NaN);
        boolean available=Double.isFinite(pct)&&pct> -100;
        if(!q.isNull("day_change_perc")&&!available)return UNKNOWN;
        double last=q.optDouble("last_price",Double.NaN),change=q.optDouble("day_change",Double.NaN);
        if(Double.isFinite(last)&&last>0&&Double.isFinite(change)){
            // Percent quotes can be rounded to 3.00 even if the rupee change is just over.
            BigDecimal diff=BigDecimal.valueOf(change),base=BigDecimal.valueOf(last).subtract(diff);
            if(base.signum()<=0)return UNKNOWN;
            BigDecimal times100=diff.movePointRight(2);
            boolean over=times100.compareTo(base.multiply(BigDecimal.valueOf(3)))>0;
            double calculated=times100.divide(base,10,RoundingMode.HALF_UP).doubleValue();
            if(available&&Math.abs(calculated-pct)>.051)return UNKNOWN;
            return new ShortRule(calculated,over||available&&pct>3);
        }
        return available?new ShortRule(pct,pct>3):UNKNOWN;
    }
}
