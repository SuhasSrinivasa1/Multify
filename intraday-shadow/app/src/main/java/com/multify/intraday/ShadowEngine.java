package com.multify.intraday;
import java.util.*;
/** Deterministic research engine. Has no broker access and cannot place orders. */
public final class ShadowEngine {
    public static final double ARM = .005, TRAIL = .0011, HARD = .01;
    public enum Side { LONG, SHORT }
    public enum Leg { RELEASE_LONG, RELEASE_SHORT, BOOK_SHORT }
    public enum Exit { HARD_STOP, TRAIL_STOP, BOOK_PROFIT, SESSION_END }
    public record Quote(long at, double bid, double ask) {
        public Quote { if (at <= 0 || !Double.isFinite(bid) || !Double.isFinite(ask) || bid <= 0 || ask < bid) throw new IllegalArgumentException("Invalid executable quote"); }
        double entry(Side s) { return s == Side.LONG ? ask : bid; }
        double exit(Side s) { return s == Side.LONG ? bid : ask; }
    }
    public static final class Position {
        public final String campaign, symbol; public final Leg leg; public final Side side; public final long enteredAt; public final double entry; public final long qty;
        private double extreme, stop, exitPrice; private boolean armed; private long exitedAt; private Exit reason;
        Position(String campaign, String symbol, Leg leg, Side side, Quote q, long qty) {
            this.campaign=campaign; this.symbol=symbol; this.leg=leg; this.side=side; this.qty=qty; enteredAt=q.at(); entry=q.entry(side); extreme=entry; stop=entry*(side==Side.LONG?1-HARD:1+HARD);
        }
        public double stop(){return stop;} public boolean armed(){return armed;} public boolean closed(){return reason!=null;} public Exit reason(){return reason;} public double exitPrice(){return exitPrice;} public long exitedAt(){return exitedAt;}
        public double gross(){return closed()?(side==Side.LONG?exitPrice-entry:entry-exitPrice)*qty:Double.NaN;}
        void close(Quote q, Exit why){if(closed())return; exitPrice=q.exit(side); exitedAt=q.at(); reason=why;}
        void tick(Quote q){if(closed()||q.at()<enteredAt)return; double p=q.exit(side);
            if(side==Side.LONG?p<=stop:p>=stop){close(q,armed?Exit.TRAIL_STOP:Exit.HARD_STOP);return;}
            if(side==Side.LONG){extreme=Math.max(extreme,p);if(extreme>=entry*(1+ARM))armed=true;if(armed)stop=Math.max(stop,extreme*(1-TRAIL));}
            else {extreme=Math.min(extreme,p);if(extreme<=entry*(1-ARM))armed=true;if(armed)stop=Math.min(stop,extreme*(1+TRAIL));}
        }
    }
    private final Map<String,Long> lastQuote=new HashMap<>();
    private final Map<String,String> activeCampaign=new HashMap<>();
    private final Set<String> eventIds=new HashSet<>();
    private final Set<String> booked=new HashSet<>();
    private final List<Position> positions=new ArrayList<>();
    public List<Position> positions(){return Collections.unmodifiableList(new ArrayList<>(positions));}
    private static void validate(String event,String symbol,double budget,double leverage){if(event==null||event.trim().isEmpty()||symbol==null||!symbol.matches("[A-Z0-9&._-]+")||!Double.isFinite(budget)||budget<=0||!Double.isFinite(leverage)||leverage<1||leverage>5)throw new IllegalArgumentException("Invalid replay input");}
    private void checkQuote(String s,Quote q){if(q.at()<lastQuote.getOrDefault(s,0L))throw new IllegalArgumentException("Out-of-order quote");lastQuote.put(s,q.at());}
    private void open(String c,String s,Leg leg,Side side,Quote q,double budget,double leverage){long qty=(long)Math.floor(budget*leverage/q.entry(side));if(qty>0)positions.add(new Position(c,s,leg,side,q,qty));}
    public boolean release(String event,String s,Quote q,double budget,double leverage){validate(event,s,budget,leverage);if(eventIds.contains(event))return false;if(activeCampaign.containsKey(s))return false;checkQuote(s,q);eventIds.add(event);activeCampaign.put(s,event);open(event,s,Leg.RELEASE_LONG,Side.LONG,q,budget,leverage);open(event,s,Leg.RELEASE_SHORT,Side.SHORT,q,budget,leverage);return true;}
    public boolean book(String event,String s,Quote q,double budget,double leverage){validate(event,s,budget,leverage);if(eventIds.contains(event))return false;String c=activeCampaign.get(s);if(c==null||booked.contains(c))return false;checkQuote(s,q);eventIds.add(event);booked.add(c);for(Position p:positions)if(p.campaign.equals(c)&&!p.closed())p.close(q,Exit.BOOK_PROFIT);open(c,s,Leg.BOOK_SHORT,Side.SHORT,q,budget,leverage);return true;}
    public void tick(String s,Quote q){checkQuote(s,q);for(Position p:positions)if(p.symbol.equals(s))p.tick(q);}
    public void end(String s,Quote q){checkQuote(s,q);for(Position p:positions)if(p.symbol.equals(s)&&!p.closed())p.close(q,Exit.SESSION_END);activeCampaign.remove(s);}
}
