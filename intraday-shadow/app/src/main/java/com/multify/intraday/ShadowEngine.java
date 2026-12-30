package com.multify.intraday;
import java.util.*;

/** One engine per quote origin. Experiments never net or share a cash balance. */
public final class ShadowEngine {
    public static final double ARM=.005, TRAIL=.0011, HARD=.01;
    public enum Side { LONG, SHORT }
    public enum Leg { RELEASE_LONG, RELEASE_SHORT, BOOK_SHORT, CONFIRMED, RECOVERY_LONG }
    public enum Exit { HARD_STOP, TRAIL_STOP, BOOK_PROFIT, SESSION_END, UNRESOLVED }
    public record Quote(long at,double bid,double ask) {
        public Quote {if(at<=0||!Double.isFinite(bid+ask)||bid<=0||ask<bid)throw new IllegalArgumentException("Invalid quote");}
        double entry(Side s){return s==Side.LONG?ask:bid;}
        double exit(Side s){return s==Side.LONG?bid:ask;}
    }
    public record Plan(double tick,double arm,double trail,double hard) {
        public Plan {
            if(!Double.isFinite(tick+arm+trail+hard)||tick<0||arm<=0||arm>.1||trail<=0||trail>.1||hard<=0||hard>.1)throw new IllegalArgumentException();
        }
    }
    public static final class Position {
        public final String campaign,symbol; public final Leg leg; public final Side side;
        public final long enteredAt,qty; public final double entry; final Plan plan;
        private double extreme,stop,exitPrice,mark; private boolean armed; private long exitedAt;
        double mfe=Double.NEGATIVE_INFINITY,mae=Double.POSITIVE_INFINITY; long activation; private Exit reason;
        Position(String id,String sym,Leg kind,Side dir,Quote q,long n,Plan cfg){
            campaign=id;symbol=sym;leg=kind;side=dir;enteredAt=q.at();entry=q.entry(side);qty=n;plan=cfg;
            extreme=entry;stop=round(entry*(isLong()?1-plan.hard:1+plan.hard));observe(q);
        }
        boolean isLong(){return side==Side.LONG;}
        double round(double v){return Rules.quantize(v,plan.tick,isLong());}
        public double stop(){return stop;} public boolean armed(){return armed;}
        public boolean closed(){return reason!=null;} public Exit reason(){return reason;}
        public double exitPrice(){return exitPrice;} public long exitedAt(){return exitedAt;}
        public double gross(){return closed()?(isLong()?exitPrice-entry:entry-exitPrice)*qty:Double.NaN;}
        double charges(){return Rules.charges(qty*(isLong()?entry:mark),qty*(isLong()?mark:entry));}
        double net(){return (isLong()?mark-entry:entry-mark)*qty-charges();}
        void observe(Quote q){
            mark=q.exit(side);double change=(mark/entry-1)*(isLong()?1:-1);
            mfe=Math.max(mfe,change);mae=Math.min(mae,change);
        }
        void close(Quote q,Exit why){if(closed())return;observe(q);exitPrice=mark;exitedAt=q.at();reason=why;}
        void tick(Quote q){
            if(closed()||q.at()<enteredAt)return;
            observe(q);
            if(isLong()?mark<=stop:mark>=stop){close(q,armed?Exit.TRAIL_STOP:Exit.HARD_STOP);return;}
            extreme=isLong()?Math.max(extreme,mark):Math.min(extreme,mark);
            if(!armed&&mfe+1e-10>=plan.arm){armed=true;activation=q.at();}
            if(armed)stop=isLong()?Math.max(stop,round(extreme*(1-plan.trail))):Math.min(stop,round(extreme*(1+plan.trail)));
        }
    }
    private static class Campaign {
        String id;double ref,budget;Plan cfg;boolean booked,direction,recovery;Position initial;
        Campaign(String i,double b,Quote q,Plan p){id=i;ref=(q.bid+q.ask)/2;budget=b;cfg=p;}
    }
    private final Map<String,Long> last=new HashMap<>();
    private final Map<String,Campaign> active=new HashMap<>();
    private final Set<String> ids=new HashSet<>();
    private final List<Position> legs=new ArrayList<>();
    public List<Position> positions(){return Collections.unmodifiableList(legs);}
    boolean active(String s){return active.containsKey(s);}
    String campaign(String s){return active(s)?active.get(s).id:"";}
    Set<String> symbols(){return new TreeSet<>(active.keySet());}
    private void check(String s,Quote q){
        if(!SignalParser.valid(s)||q.at<=last.getOrDefault(s,0L))throw new IllegalArgumentException("Quote order");
        last.put(s,q.at);
    }
    private Position open(Campaign c,String s,Leg leg,Side side,Quote q){
        long n=(long)Math.floor(c.budget/q.entry(side));
        if(n<=0||q.bid<=c.cfg.tick)return null;
        Position p=new Position(c.id,s,leg,side,q,n,c.cfg);legs.add(p);return p;
    }
    public boolean release(String id,String s,Quote q,double budget,double legacy){
        return release(id,s,q,budget*legacy,new Plan(0,ARM,TRAIL,HARD));
    }
    boolean release(String id,String s,Quote q,double budget,Plan plan){
        if(id==null||id.trim().isEmpty()||!Double.isFinite(budget)||budget<=0||budget>1e12)throw new IllegalArgumentException();
        if(ids.contains(id)||active(s)||budget<q.ask||q.bid<=plan.tick)return false;
        check(s,q);ids.add(id);Campaign c=new Campaign(id,budget,q,plan);active.put(s,c);
        open(c,s,Leg.RELEASE_LONG,Side.LONG,q);c.initial=open(c,s,Leg.RELEASE_SHORT,Side.SHORT,q);return true;
    }
    public boolean book(String id,String s,Quote q,double budget,double legacy){return book(id,s,q,true);}
    boolean book(String id,String s,Quote q,boolean allowNew){
        Campaign c=active.get(s);if(c==null||ids.contains(id)||c.booked)return false;
        check(s,q);ids.add(id);c.booked=true;
        for(Position p:legs)if(p.campaign.equals(c.id))p.close(q,Exit.BOOK_PROFIT);
        if(allowNew)open(c,s,Leg.BOOK_SHORT,Side.SHORT,q);return true;
    }
    public void tick(String s,Quote q){tick(s,q,true);}
    void tick(String s,Quote q,boolean allowNew){
        check(s,q);Campaign c=active.get(s);if(c==null)return;
        for(Position p:legs)if(p.campaign.equals(c.id))p.tick(q);
        if(c.booked||!allowNew||c.cfg.tick==0)return;
        double move=(q.ask+q.bid)/2/c.ref-1;
        if(!c.direction&&Math.abs(move)>=.002){
            c.direction=true;open(c,s,Leg.CONFIRMED,move>0?Side.LONG:Side.SHORT,q);
        }
        if(!c.recovery&&c.initial.closed()&&q.at>c.initial.exitedAt&&c.initial.mfe>=.002&&q.bid>c.ref){
            c.recovery=true;open(c,s,Leg.RECOVERY_LONG,Side.LONG,q);
        }
    }
    public void end(String s,Quote q){
        check(s,q);for(Position p:legs)if(p.symbol.equals(s))p.close(q,Exit.SESSION_END);active.remove(s);
    }
    void expire(String s){
        for(Position p:legs)if(p.symbol.equals(s)&&!p.closed()){p.reason=Exit.UNRESOLVED;p.mark=p.exitPrice=Double.NaN;}
        active.remove(s);
    }
}
