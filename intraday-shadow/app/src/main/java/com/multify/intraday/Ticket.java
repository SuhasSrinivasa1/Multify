package com.multify.intraday;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** One side only. The independent dual shadow experiments never authorize a broker trade. */
record Ticket(String symbol,boolean shortSide,long qty,double limit,double stop,double ceiling) {
    static final long ALERT_AGE=10_000;
    static String skip(String type,boolean newPost,long post,long received,long armed,long now,
                       boolean paused,boolean current,Actions actions){
        if(!newPost||armed<=0||post<=armed||received<=armed)return "Before switch or recovered";
        if(post>received||received>now||now-post>ALERT_AGE||!Rules.day(post).equals(Rules.day(armed)))return "Expired notification";
        if(!current)return "Newer signal received";
        if("BOOK_PROFIT".equals(type))return "Exit only • no app-owned broker position";
        if(paused)return "New entries paused";
        if(!Rules.start(post)||!Rules.start(now))return "Outside entry hours";
        if("RELEASE".equals(type)){
            if(actions.on(Actions.COUNTER))return "Counter and dual entries are shadow only";
            if(!actions.on(Actions.BUY))return "BUY off";
        }else if("SHORT_OBSERVATION".equals(type)){
            if(!actions.on(Actions.DIRECT))return "Bearish releases off";
        }else return "Unsupported notification";
        if(!actions.on(Actions.CLOSE))return "Enable matching exits";
        return "";
    }
    static Ticket prepare(String symbol,boolean shortSide,double low,double high,double signalStop,
            double budget,double available,double cash,double hard,double bid,double ask,long bidSize,long askSize,
            long trade,long now,double lower,double upper,double tick,int lot,long freeze){
        String why=Rules.reject(trade,now,0,bid,ask,bidSize,askSize);
        if(!why.isEmpty())throw new IllegalArgumentException(why);
        if(!SignalParser.valid(symbol)||!Double.isFinite(low+high+signalStop+budget+available+cash+hard+lower+upper+tick)
                ||low<=0||low>high||signalStop<=0||tick<=0||lot<=0||freeze<0||hard<=0||hard>.1)
            throw new IllegalArgumentException("Invalid risk or account data");
        double price=shortSide?bid:ask;
        if(price<low||price>high||Math.abs(Math.rint(price/tick)*tick-price)>1e-7)
            throw new IllegalArgumentException("Outside entry range or invalid tick");
        double trigger=shortSide?Math.min(signalStop,price*(1+hard)):Math.max(signalStop,price*(1-hard));
        // Tighten towards the entry. Never round away from the configured risk limit.
        double stop=Rules.quantize(trigger,tick,shortSide);
        if(lower<=0||upper<=lower||bid<=lower||ask>=upper||stop<=lower||stop>=upper||
                (shortSide?stop<=ask:stop>=bid))throw new IllegalArgumentException("Circuit or stop conflict");
        double cap=Math.min(budget,Math.min(available,cash));
        if(cap<=0||cap>1e12)throw new IllegalArgumentException("Check cash and MIS funds");
        long qty=BigDecimal.valueOf(cap).divide(BigDecimal.valueOf(price),0,RoundingMode.DOWN)
            .min(BigDecimal.valueOf(Integer.MAX_VALUE)).longValueExact();
        qty=Math.min(qty,shortSide?bidSize:askSize);
        if(freeze>0)qty=Math.min(qty,freeze);
        qty=qty/lot*lot;
        if(qty<=0)throw new IllegalArgumentException("No affordable lot");
        return new Ticket(symbol,shortSide,qty,price,stop,cap);
    }
    boolean sufficient(double required){return Double.isFinite(required)&&required>0&&required<=ceiling;}
    double hardRisk(){return Math.abs(limit-stop)*qty;}
}
