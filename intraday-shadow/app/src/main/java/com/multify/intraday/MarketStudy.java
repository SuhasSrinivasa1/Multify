package com.multify.intraday;

import java.time.*;
import java.util.*;

/** Pure, read-only analytics. Minute zero is 09:15 IST. The cutoff minute is excluded. */
final class MarketStudy {
    static final int OPEN=555, LENGTH=375, EXIT=355;
    static final String[] PEERS={"RELIANCE","HDFCBANK","INFY","TCS","ICICIBANK","SBIN","LT","ITC","SUNPHARMA","TATASTEEL","M&M","BHARTIARTL"};
    static final String[] INDEX={"NIFTY","BANKNIFTY"};
    static final String[] PROXY={"NIFTYBEES","BANKBEES"};
    static final double NA=Double.NaN;
    static final String[] NAMES=ResearchFeatures.names((
        "minutes_from_open weekday_iso last_close from_open_pct vs_day_high_pct vs_day_low_pct day_range_pct day_location_pct day_volume vs_vwap_pct "+
        "ret_1m_pct ret_3m_pct ret_5m_pct ret_10m_pct ret_15m_pct ret_30m_pct volume_1m_vs_prev5 volume_5m_vs_prev15 green_volume_5m_pct volume_1m "+
        "volume_5m vs_sma5_pct vs_sma10_pct vs_sma20_pct ema9_vs_21_pct rsi14 atr14_pct volatility_10m_pct range_5m_pct range_15m_pct "+
        "last_body_pct upper_wick_pct lower_wick_pct vs_prior15_high_pct vs_prior15_low_pct green_bars_10m_pct vs_open15_high_pct vs_open15_low_pct efficiency5_pct nifty_from_open_pct "+
        "nifty_5m_pct nifty_15m_pct bank_from_open_pct bank_5m_pct excess_nifty_5m_pp excess_nifty_15m_pp excess_bank_5m_pp basket_up_5m_pct basket_median_5m_pct basket_dispersion_5m_pp").split(" "));
    record Bar(double o,double h,double l,double c,double v){
        Bar {
            if(!Double.isFinite(o+h+l+c)||l<=0||Math.min(o,c)<l||Math.max(o,c)>h||
                    !Double.isNaN(v)&&(!Double.isFinite(v)||v<0))throw new IllegalArgumentException("bar");
        }
    }
    static int minute(long timestamp){
        var t=Rules.time(timestamp);return t.getHour()*60+t.getMinute()-OPEN;
    }
    static long stamp(String day,int k){
        return LocalDate.parse(day).atStartOfDay(Rules.IST).plusMinutes(OPEN+k).toInstant().toEpochMilli();
    }
    static double pct(double a,double b){return b>0&&Double.isFinite(a)?100*(a/b-1):NA;}
    static double frac(double a,double b){return b>0?a/b:NA;}
    static double deviation(double[] values,int n){
        if(n==0)return NA;
        double mean=0,sum=0;for(int i=0;i<n;i++)mean+=values[i]/n;
        for(int i=0;i<n;i++)sum+=Math.pow(values[i]-mean,2);
        return Math.sqrt(sum/n);
    }
    static final class Series {
        final Bar[] bars=new Bar[LENGTH];
        int count;
        void add(int k,Bar b){
            if(k<0||k>=LENGTH||bars[k]!=null)throw new IllegalArgumentException("duplicate or outside session");
            bars[k]=b;count++;
        }
        boolean has(int t,int n){
            if(n<=0||t<n||t>LENGTH)return false;
            for(int i=t-n;i<t;i++)if(bars[i]==null)return false;
            return true;
        }
        double ret(int t,int n){return has(t,n)?pct(bars[t-1].c,bars[t-n].o):NA;}
        double high(int t,int n){
            if(!has(t,n))return NA;
            double r=0;for(int i=t-n;i<t;i++)r=Math.max(r,bars[i].h);return r;
        }
        double low(int t,int n){
            if(!has(t,n))return NA;
            double r=Double.POSITIVE_INFINITY;for(int i=t-n;i<t;i++)r=Math.min(r,bars[i].l);return r;
        }
        double range(int t,int n){return pct(high(t,n),low(t,n));}
        double vol(int t,int n,boolean green){
            if(!has(t,n))return NA;double v=0;
            for(int i=t-n;i<t;i++){
                Bar b=bars[i];if(!Double.isFinite(b.v))return NA;
                if(!green||b.c>b.o)v+=b.v;
            }
            return v;
        }
        double sma(int t,int n){
            if(!has(t,n))return NA;
            double sum=0;for(int i=t-n;i<t;i++)sum+=bars[i].c;return sum/n;
        }
        double ema(int t,int n){
            if(t<n||!has(t,t))return NA;
            double v=bars[0].c;for(int i=1;i<t;i++)v+=(bars[i].c-v)*2/(n+1);return v;
        }
        double vwap(int t){
            if(!has(t,t))return NA;double s=0,v=0;
            for(int i=0;i<t;i++){
                Bar b=bars[i];s+=(b.c+b.h+b.l)*b.v/3;v+=b.v;
            }
            return frac(s,v);
        }
    }
    static final Series EMPTY=new Series();
    static final class Frame {
        final Map<String,Series> data;
        final int t,weekday,peers;
        final String index,bank;
        final double day,ret5,ret15,bankDay,bank5,breadth,median,dispersion;
        Frame(String date,int t,Map<String,Series> data){
            this.data=data;this.t=t;weekday=LocalDate.parse(date).getDayOfWeek().getValue();
            index=best(data,t,0);bank=best(data,t,1);
            Series n=data.getOrDefault(index,EMPTY),b=data.getOrDefault(bank,EMPTY);
            day=n.ret(t,t);ret5=n.ret(t,5);ret15=n.ret(t,15);bankDay=b.ret(t,t);bank5=b.ret(t,5);
            double[] changes=new double[PEERS.length];int count=0,up=0;
            for(String symbol:PEERS){
                double change=data.getOrDefault(symbol,EMPTY).ret(t,5);
                if(Double.isFinite(change)){changes[count++]=change;if(change>0)up++;}
            }
            peers=count;Arrays.sort(changes,0,count);
            breadth=count>=6?100.0*up/count:NA;
            median=count>=6?(changes[(count-1)/2]+changes[count/2])/2:NA;
            dispersion=count>=6?deviation(changes,count):NA;
        }
        static String best(Map<String,Series> data,int t,int i){
            if(data.getOrDefault(INDEX[i],EMPTY).has(t,1))return INDEX[i];
            return data.getOrDefault(PROXY[i],EMPTY).has(t,1)?PROXY[i]:"";
        }
    }
    static double[] features(Series s,Frame market){
        int t=market.t;
        double[] x=new double[NAMES.length];Arrays.fill(x,NA);x[0]=t;x[1]=market.weekday;
        x[39]=market.day;x[40]=market.ret5;x[41]=market.ret15;x[42]=market.bankDay;x[43]=market.bank5;
        x[47]=market.breadth;x[48]=market.median;x[49]=market.dispersion;
        ResearchFeatures.add(x,s,market);
        if(!s.has(t,1))return x;
        Bar b=s.bars[t-1];double last=b.c,hi=s.high(t,t),lo=s.low(t,t);
        x[2]=last;x[3]=s.ret(t,t);x[4]=pct(last,hi);x[5]=pct(last,lo);x[6]=pct(hi,lo);
        x[7]=100*frac(last-lo,hi-lo);x[8]=s.vol(t,t,false);x[9]=pct(last,s.vwap(t));
        int i=10;for(int n:new int[]{1,3,5,10,15,30})x[i++]=s.ret(t,n);
        double v5=s.vol(t,5,false);
        x[16]=frac(b.v,s.vol(t-1,5,false)/5);x[17]=frac(v5/5,s.vol(t-5,15,false)/15);
        x[18]=100*frac(s.vol(t,5,true),v5);x[19]=b.v;x[20]=v5;
        x[21]=pct(last,s.sma(t,5));x[22]=pct(last,s.sma(t,10));x[23]=pct(last,s.sma(t,20));
        x[24]=pct(s.ema(t,9),s.ema(t,21));
        if(s.has(t,15)){
            double pos=0,neg=0,tr=0;
            for(i=t-14;i<t;i++){
                Bar r=s.bars[i];double prev=s.bars[i-1].c;
                pos+=Math.max(0,r.c-prev);neg+=Math.max(0,prev-r.c);
                tr+=Math.max(r.h,prev)-Math.min(r.l,prev);
            }
            x[25]=100*frac(pos,pos+neg);x[26]=100*tr/14/last;
        }
        if(s.has(t,10)){
            int greens=0;double[] ret=new double[10];
            for(i=0;i<10;i++){
                Bar v=s.bars[t-10+i];ret[i]=pct(v.c,v.o);if(v.c>v.o)greens++;
            }
            x[27]=deviation(ret,10);x[35]=10.0*greens;
        }
        x[28]=s.range(t,5);x[29]=s.range(t,15);
        x[30]=100*frac(b.c-b.o,b.h-b.l);x[31]=100*frac(b.h-Math.max(b.o,b.c),b.h-b.l);
        x[32]=100*frac(Math.min(b.o,b.c)-b.l,b.h-b.l);
        x[33]=pct(last,s.high(t-1,15));x[34]=pct(last,s.low(t-1,15));
        if(t>=15){x[36]=pct(last,s.high(15,15));x[37]=pct(last,s.low(15,15));}
        if(s.has(t,5)){
            double first=s.bars[t-5].o,p=first,path=0;
            for(i=t-5;i<t;i++){path+=Math.abs(s.bars[i].c-p);p=s.bars[i].c;}
            x[38]=100*frac(last-first,path);
        }
        x[44]=x[12]-x[40];x[45]=x[14]-x[41];x[46]=x[12]-x[43];
        return x;
    }
    record Outcome(double open,double last,double gain,double high,double low){}
    static Outcome forward(Series s,int start,int minutes){
        if(start<0||minutes<=0||start>LENGTH-minutes||!s.has(start+minutes,minutes))return null;
        for(int i=start;i<start+minutes;i++)if(!(s.bars[i].v>0))return null;
        double base=s.bars[start].o,last=s.bars[start+minutes-1].c;
        return new Outcome(base,last,pct(last,base),pct(s.high(start+minutes,minutes),base),pct(s.low(start+minutes,minutes),base));
    }
}
