package com.multify.intraday;

import java.util.*;
import static com.multify.intraday.MarketStudy.*;

/** Preserves the original 50 columns. Each new window is made only from closed bars. */
final class ResearchFeatures {
    private static final int[] STOCK={3,5,10,15,20,30}, MARKET={3,10,30};
    private static final String[] PRICE_FIELDS=(
        "close_change_pct location_pct mean_true_range_pct upside_rms_pct downside_rms_pct "+
        "signed_volume_pct volume_hhi late_volume_pct vs_window_vwap_pct best_from_open_pct worst_from_open_pct "+
        "mean_upper_wick_pct mean_lower_wick_pct mean_abs_body_pct mean_abs_gap_pct mean_value_inr "+
        "close_drawdown_pct close_rebound_pct max_rising_run max_falling_run").split(" ");
    private static final String[] CONTEXT_FIELDS=(
        "nifty_return_pct bank_return_pct stock_excess_nifty_pp stock_excess_bank_pp nifty_range_pct bank_range_pct "+
        "basket_up_pct basket_median_pct basket_dispersion_pp stock_basket_rank_pct").split(" ");
    static String[] names(String[] base){
        List<String> names=new ArrayList<>(Arrays.asList(base));
        for(int n:STOCK)for(String key:PRICE_FIELDS)names.add(key+"_"+n+"m");
        for(int n:MARKET)for(String key:CONTEXT_FIELDS)names.add(key+"_"+n+"m");
        return names.toArray(new String[0]);
    }
    static void add(double[] x,Series s,Frame m){
        int t=m.t,i=50;
        for(int n:STOCK){
            if(s.has(t,n))stock(x,i,s,t,n);
            i+=PRICE_FIELDS.length;
        }
        for(int n:MARKET){
            Series a=m.data.getOrDefault(m.index,EMPTY),b=m.data.getOrDefault(m.bank,EMPTY);
            double r=s.ret(t,n),nr=a.ret(t,n),br=b.ret(t,n);
            x[i]=nr;x[i+1]=br;x[i+2]=r-nr;x[i+3]=r-br;
            x[i+4]=a.range(t,n);x[i+5]=b.range(t,n);
            double[] values=new double[PEERS.length];
            int count=0,up=0;double rank=0;
            for(String sym:PEERS){
                double v=m.data.getOrDefault(sym,EMPTY).ret(t,n);
                if(!Double.isFinite(v))continue;
                values[count++]=v;
                if(v>0)up++;
                if(v<r)rank++;else if(v==r)rank+=.5;
            }
            if(count>=6){
                Arrays.sort(values,0,count);
                x[i+6]=100.*up/count;x[i+7]=(values[(count-1)/2]+values[count/2])/2;
                x[i+8]=deviation(values,count);if(Double.isFinite(r))x[i+9]=100.*rank/count;
            }
            i+=CONTEXT_FIELDS.length;
        }
    }
    private static void stock(double[] x,int i,Series s,int t,int n){
        Bar[] a=s.bars;int start=t-n;
        double first=a[start].o(),last=a[t-1].c(),hi=s.high(t,n),lo=s.low(t,n);
        double prev=start>0&&a[start-1]!=null?a[start-1].c():NA,before=prev;
        double tr=0,up=0,down=0,signed=0,vol=0,v2=0,late=0,val=0,upper=0,lower=0,body=0,gap=0;
        double peak=first,trough=first,draw=0,rise=0;
        int pos=0,neg=0,maxPos=0,maxNeg=0;
        for(int j=start;j<t;j++){
            Bar b=a[j];double close=b.c(),o=b.o(),p=pct(close,prev),v=b.v();
            tr+=100*(Math.max(prev,b.h())-Math.min(prev,b.l()))/prev;
            up+=Math.pow(Math.max(p,0),2);down+=Math.pow(Math.min(p,0),2);
            signed+=Math.signum(close-o)*v;vol+=v;v2+=v*v;
            if(j>=t-n/2)late+=v;
            val+=v*(b.h()+b.l()+close)/3;
            upper+=100*(b.h()-Math.max(close,o))/o;lower+=100*(Math.min(close,o)-b.l())/o;
            body+=Math.abs(pct(close,o));gap+=Math.abs(pct(o,prev));
            peak=Math.max(peak,close);trough=Math.min(trough,close);
            draw=Math.min(draw,pct(close,peak));rise=Math.max(rise,pct(close,trough));
            pos=close>o?pos+1:0;neg=close<o?neg+1:0;
            maxPos=Math.max(maxPos,pos);maxNeg=Math.max(maxNeg,neg);prev=close;
        }
        x[i]=pct(last,before);x[i+1]=100*frac(last-lo,hi-lo);x[i+2]=tr/n;
        x[i+3]=Math.sqrt(up/n);x[i+4]=Math.sqrt(down/n);
        x[i+5]=100*frac(signed,vol);x[i+6]=frac(v2,vol*vol);x[i+7]=100*frac(late,vol);
        x[i+8]=pct(last,frac(val,vol));x[i+9]=pct(hi,first);x[i+10]=pct(lo,first);
        x[i+11]=upper/n;x[i+12]=lower/n;x[i+13]=body/n;x[i+14]=gap/n;x[i+15]=val/n;
        x[i+16]=draw;x[i+17]=rise;x[i+18]=maxPos;x[i+19]=maxNeg;
    }
}
