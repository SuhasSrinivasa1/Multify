package com.multify.intraday;

import java.util.concurrent.Callable;
import java.util.function.*;
import static com.multify.intraday.LiveFlow.need;

/** Read-only freshness policy. An expired preflight may be rebuilt, an order intent never is. */
final class EntryPrices {
    static final long ACCOUNT_MS=2500;
    static final int MAX_RESTARTS=2;
    static final class Refresh extends ReadOnly.Fault {
        Refresh(String why){super(why+" · no order sent");}
    }
    static boolean mayRestart(int prior,long now,long deadline){
        return prior<MAX_RESTARTS&&now+400<deadline&&Rules.start(now);
    }
    static void validate(long at,long now,long deadline)throws ReadOnly.Fault{
        need(now>=at&&now<deadline&&Rules.start(now),"Entry expired or clock changed");
        if(now-at>=ACCOUNT_MS)throw new Refresh("Account checks expired");
    }
    static boolean usable(LiveFlow.Price q,long now,boolean sell)throws ShortRule.Held{
        if(!q.usable(now))return false;
        if(!sell)return true;
        if(!q.move().known()||q.move().observedAt()<=0||q.move().observedAt()>now||
            now>q.move().validUntil(q.stamp()))return false;
        q.move().require();
        return true;
    }
    interface Wait {void pause()throws InterruptedException;}
    static LiveFlow.Price select(LiveFlow.Price rest,boolean sell,long at,long deadline,
            LongSupplier clock,Supplier<LiveFlow.Price> stream,Callable<LiveFlow.Price> poll,
            Wait wait,Consumer<String> log)throws Exception{
        for(int i=0;;i++){
            long now=clock.getAsLong();
            validate(at,now,deadline);
            var active=stream.get();
            var q=DepthBook.combine(rest,active,now);
            if(usable(q,now,sell)){
                log.accept((q==rest?"REST":"STREAM")+" · price age ms "+(now-q.stamp())+" · account ms "+(now-at));
                return q;
            }
            String problem=q.usable(now)?"No fresh day change":"No fresh trade or timestamped bid and ask";
            log.accept(problem+" · price age ms "+(q.stamp()>0?now-q.stamp():-1)+" · account ms "+(now-at));
            // Slow parallel reads leave too little time for a quote plus a margin check.
            // Ask the controller to repeat the whole read set instead of reusing stale account evidence.
            if(i==2||now+450>=deadline||now-at>=1600)throw new Refresh(problem);
            wait.pause();
            now=clock.getAsLong();
            validate(at,now,deadline);
            // A depth update can arrive while waiting. Give it priority over another network round trip.
            if(usable(DepthBook.combine(rest,stream.get(),now),now,sell))continue;
            rest=poll.call();
        }
    }
}
