package com.multify.intraday;
import java.util.*;

/** One engine per quote origin. Experiments never net or share a cash balance. */
public final class ShadowEngine {
    public static final double ARM=.005, TRAIL=.0011, HARD=.01;
    public enum Side { LONG, SHORT }
    public enum Leg { RELEASE_LONG, RELEASE_SHORT, DIRECT_SHORT, BOOK_SHORT, CONFIRMED, RECOVERY_LONG }
    public enum Exit { HARD_STOP, TRAIL_STOP, BOOK_PROFIT, SESSION_END, DAILY_LIMIT, UNRESOLVED }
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
        final boolean trailing;
        StepStop ladder;
        private double extreme,stop,exitPrice,mark; private boolean armed; private long exitedAt;
        double mfe=Double.NEGATIVE_INFINITY,mae=Double.POSITIVE_INFINITY; long activation; private Exit reason;
        Position(String id,String sym,Leg kind,Side dir,Quote q,long n,Plan cfg,boolean trailing,boolean simple){
            this.trailing=trailing;
            campaign=id;symbol=sym;leg=kind;side=dir;enteredAt=q.at();plan=cfg;
            StepStop.Fills fills=new StepStop.Fills();fills.add(n,q.entry(side));
            entry=fills.average();qty=fills.units();
            ladder=simple?new StepStop(entry,isLong(),cfg.tick,plan.hard,(int)Math.round(plan.arm*10000)):null;
            extreme=entry;stop=simple?ladder.stop():round(entry*(isLong()?1-plan.hard:1+plan.hard));observe(q);
            if(ladder!=null&&ladder.update(mark))close(q,Exit.HARD_STOP);
        }
        double mark(){return mark;}
        private long lastQuote;
        long lastQuoteAt(){return lastQuote;}
        double gain(){return (mark/entry-1)*(isLong()?100:-100);}
        boolean isLong(){return side==Side.LONG;}
        double round(double v){return Rules.quantize(v,plan.tick,isLong());}
        public double stop(){return stop;} public boolean armed(){return armed;}
        public boolean closed(){return reason!=null;} public Exit reason(){return reason;}
        public double exitPrice(){return exitPrice;} public long exitedAt(){return exitedAt;}
        public double gross(){return closed()?(isLong()?exitPrice-entry:entry-exitPrice)*qty:Double.NaN;}
        double charges(){return Rules.charges(qty*(isLong()?entry:mark),qty*(isLong()?mark:entry));}
        double net(){return (isLong()?mark-entry:entry-mark)*qty-charges();}
        void observe(Quote q){
            lastQuote=q.at();mark=q.exit(side);double change=(mark/entry-1)*(isLong()?1:-1);
            mfe=Math.max(mfe,change);mae=Math.min(mae,change);
        }
        void close(Quote q,Exit why){if(closed())return;observe(q);exitPrice=mark;exitedAt=q.at();reason=why;}
        void tick(Quote q){
            if(closed()||q.at()<enteredAt)return;
            observe(q);
            if(ladder!=null){
                boolean hit=ladder.update(mark);
                if(!armed&&ladder.armed()){armed=true;activation=q.at();}
                stop=ladder.stop();
                if(hit)close(q,armed?Exit.TRAIL_STOP:Exit.HARD_STOP);
                return;
            }
            if(isLong()?mark<=stop:mark>=stop){close(q,armed?Exit.TRAIL_STOP:Exit.HARD_STOP);return;}
            extreme=isLong()?Math.max(extreme,mark):Math.min(extreme,mark);
            if(trailing&&!armed&&mfe+1e-10>=plan.arm){armed=true;activation=q.at();}
            if(armed)stop=isLong()?Math.max(stop,round(extreme*(1-plan.trail))):Math.min(stop,round(extreme*(1+plan.trail)));
        }
    }
    private static class Campaign {
        String id;double ref,budget;Plan cfg;boolean booked,direction,recovery,direct;Position initial;
        Actions actions=Actions.LEGACY;
        final List<Position> legs=new ArrayList<>(5);
        boolean open(){for(Position p:legs)if(!p.closed())return true;return false;}
        Campaign(String i,double b,Quote q,Plan p){id=i;ref=(q.bid+q.ask)/2;budget=b;cfg=p;}
    }
    private final Map<String,Long> last=new HashMap<>();
    private final Map<String,Campaign> active=new HashMap<>();
    private final Set<String> ids=new HashSet<>();
    private final List<Position> legs=new ArrayList<>();
    public List<Position> positions(){return Collections.unmodifiableList(legs);}
    boolean active(String s){return active.containsKey(s);}
    boolean open(String s){Campaign c=active.get(s);return c!=null&&c.open();}
    boolean hasSide(String s,Side side){
        Campaign c=active.get(s);if(c==null)return false;
        for(Position p:c.legs)if(p.side==side&&!p.closed())return true;
        return false;
    }
    String result(String symbol,String op,long at){
        if(op.equals("BUY"))return hasSide(symbol,Side.SHORT)?"Long + short opened":"Long opened";
        if(op.equals("SHORT")||op.equals("POST"))return "Short opened";
        Campaign c=active.get(symbol);
        if(c==null)return "No matching position";
        StringJoiner summary=new StringJoiner(" · ");
        for(Position p:c.legs){
            if(p.closed()&&p.exitedAt()!=at)continue;
            String side=p.isLong()?"Long":"Short";
            if(p.closed())summary.add(side+" closed");
            else if(p.enteredAt==at)summary.add(side+" opened");
            else summary.add(side+(p.armed()?" trailing":" held"));
        }
        return summary.length()==0?"Already closed":summary.toString();
    }
    // The reservation stays fixed even after an exit. A lower current budget can only reduce it.
    private static double shortCash(Campaign c,double budget){
        return Math.min(c.budget,budget)/(c.actions.products()?1:2);
    }
    long reversalUnits(String s,double price,double budget){
        Campaign c=active.get(s);
        if(c==null||c.direct||price<=0)return 0;
        double cap=c.actions.simple()?shortCash(c,budget):budget;
        return (long)Math.floor(cap/price);
    }
    boolean direct(String s){Campaign c=active.get(s);return c!=null&&c.direct;}
    boolean booked(String s){Campaign c=active.get(s);return c!=null&&c.booked;}
    long started(String s){Campaign c=active.get(s);return c==null||c.legs.isEmpty()?0:c.legs.get(0).enteredAt;}
    String campaign(String s){return active(s)?active.get(s).id:"";}
    Set<String> symbols(){return new TreeSet<>(active.keySet());}
    private void check(String s,Quote q){
        if(!SignalParser.valid(s)||q.at<=last.getOrDefault(s,0L))throw new IllegalArgumentException("Quote order");
        last.put(s,q.at);
    }
    private Position open(Campaign c,String s,Leg leg,Side side,Quote q){
        double cap=leg==Leg.RELEASE_LONG||leg==Leg.RELEASE_SHORT?c.actions.allocation(c.budget,false):c.budget;
        long n=(long)Math.floor(cap/q.entry(side));
        if(n<=0||q.bid<=c.cfg.tick)return null;
        Position p=new Position(c.id,s,leg,side,q,n,c.cfg,c.actions.on(Actions.TRAILING),c.actions.simple());legs.add(p);c.legs.add(p);return p;
    }
    public boolean release(String id,String s,Quote q,double budget,double legacy){
        return release(id,s,q,budget*legacy,new Plan(0,ARM,TRAIL,HARD));
    }
    boolean release(String id,String s,Quote q,double budget,Plan plan){
        return release(id,s,q,budget,plan,Actions.LEGACY,false);
    }
    boolean release(String id,String s,Quote q,double budget,Plan plan,Actions act,boolean direct){
        return release(id,s,q,budget,plan,act,direct,false);
    }
    boolean release(String id,String s,Quote q,double budget,Plan plan,Actions act,boolean direct,boolean skipCounter){
        if(skipCounter&&(direct||!act.both()))return false;
        if(id==null||id.trim().isEmpty()||!Double.isFinite(budget)||budget<=0||budget>1e12)throw new IllegalArgumentException();
        if(!act.eligible(direct)||ids.contains(id)||open(s)||q.bid<=plan.tick)return false;
        if(active(s)&&(!booked(s)||act.old()))return false;
        double cap=act.allocation(budget,direct);
        if(cap<(direct||!act.on(Actions.BUY)?q.bid:q.ask))return false;
        check(s,q);ids.add(id);Campaign c=new Campaign(id,budget,q,plan);active.put(s,c);
        c.actions=act;c.direct=direct;
        if(direct)open(c,s,Leg.DIRECT_SHORT,Side.SHORT,q);
        else{
            if(act.on(Actions.BUY))open(c,s,Leg.RELEASE_LONG,Side.LONG,q);
            if(!skipCounter&&act.on(Actions.COUNTER))c.initial=open(c,s,Leg.RELEASE_SHORT,Side.SHORT,q);
        }
        return true;
    }
    public boolean book(String id,String s,Quote q,double budget,double legacy){return book(id,s,q,true);}
    boolean book(String id,String s,Quote q,boolean allowNew){
        return book(id,s,q,allowNew,Actions.LEGACY,0,null);
    }
    boolean book(String id,String s,Quote q,boolean allowNew,Actions act,double budget,Plan plan){
        Campaign c=active.get(s);if(c==null||ids.contains(id)||c.booked||id==null||id.isEmpty())return false;
        check(s,q);ids.add(id);c.booked=true;
        if(c.actions.simple()){
            // The SELL quote itself can reach a new floor. Evaluate it before interpreting the alert.
            boolean hasShort=false;
            for(Position p:c.legs){
                if(p.closed())continue;
                p.tick(q);
                if(!p.isLong()&&!p.closed())hasShort=true;
                if(!p.closed()&&act.on(Actions.CLOSE)&&(act.products()?c.direct:!p.armed()&&(p.isLong()||c.direct)))
                    p.close(q,Exit.BOOK_PROFIT);
            }
            // Legacy replays keep the original single short.
            if(allowNew&&act.on(Actions.POST)&&!c.direct&&(!hasShort||c.actions.products())){
                postShort(c,s,q,budget,plan);
            }
            return true;
        }
        if(!act.on(Actions.CLOSE)){
            for(Position p:c.legs)p.tick(q);
            return true;
        }
        for(Position p:c.legs)p.close(q,Exit.BOOK_PROFIT);
        if(allowNew&&act.on(Actions.POST)&&!c.direct){
            if(!act.old()){c.budget=budget;c.cfg=plan;c.actions=act;}
            open(c,s,Leg.BOOK_SHORT,Side.SHORT,q);
        }
        return true;
    }
    private boolean postShort(Campaign c,String s,Quote q,double budget,Plan plan){
        double used=0;
        for(Position p:c.legs)if(!p.closed())used+=p.entry*p.qty;
        double cap=shortCash(c,budget);
        if(cap<q.bid||used+Math.floor(cap/q.bid)*q.bid>Math.min(c.budget,budget)*(c.actions.products()?3:1)+1e-7)return false;
        if(c.actions.products()&&hasSide(s,Side.SHORT)){
            Position first=c.initial;
            if(first==null||first.closed()||first.stop()<=q.ask)return false;
            var extra=open(c,s,Leg.BOOK_SHORT,Side.SHORT,q);
            if(extra==null)return false;
            var fills=new StepStop.Fills();fills.add(first.qty,first.entry);fills.add(extra.qty,extra.entry);
            for(Position p:new Position[]{first,extra}){
                p.ladder=new StepStop(fills.average(),false,plan.tick,plan.hard,first.ladder.startBps);
                p.ladder.tightenShort(first.stop());p.stop=p.ladder.stop();p.tick(q);
            }
            return true;
        }
        double old=c.budget;c.budget=cap;c.cfg=plan;
        try{return open(c,s,Leg.BOOK_SHORT,Side.SHORT,q)!=null;}
        finally{c.budget=old;}
    }
    boolean retryShort(String id,String s,String parent,Quote q,double budget,Plan plan){
        Campaign c=active.get(s);
        if(c==null||c.direct||!c.booked||!c.id.equals(parent)||ids.contains(id)||!c.actions.simple()||
           !c.actions.on(Actions.POST)||hasSide(s,Side.SHORT))return false;
        for(Position p:c.legs)if(p.leg==Leg.BOOK_SHORT)return false;
        check(s,q);
        for(Position p:c.legs)p.tick(q);
        if(!postShort(c,s,q,budget,plan))return false;
        ids.add(id);return true;
    }
    public void tick(String s,Quote q){tick(s,q,true);}
    void tick(String s,Quote q,boolean allowNew){
        check(s,q);Campaign c=active.get(s);if(c==null)return;
        for(Position p:c.legs)p.tick(q);
        if(c.booked||!allowNew||c.cfg.tick==0||c.direct||!c.actions.on(Actions.EXTRA))return;
        double move=(q.ask+q.bid)/2/c.ref-1;
        if(!c.direction&&Math.abs(move)>=.002){
            c.direction=true;open(c,s,Leg.CONFIRMED,move>0?Side.LONG:Side.SHORT,q);
        }
        if(!c.recovery&&c.initial!=null&&c.initial.closed()&&q.at>c.initial.exitedAt&&c.initial.mfe>=.002&&q.bid>c.ref){
            c.recovery=true;open(c,s,Leg.RECOVERY_LONG,Side.LONG,q);
        }
    }
    public void end(String s,Quote q){
        check(s,q);Campaign c=active.remove(s);if(c!=null)for(Position p:c.legs)p.close(q,Exit.SESSION_END);
    }
    void dailyExit(String s,Quote q){
        check(s,q);Campaign c=active.remove(s);
        if(c!=null)for(Position p:c.legs)p.close(q,Exit.DAILY_LIMIT);
    }
    void expire(String s){
        Campaign c=active.remove(s);if(c!=null)for(Position p:c.legs)if(!p.closed()){p.reason=Exit.UNRESOLVED;p.mark=p.exitPrice=Double.NaN;}
    }
}
