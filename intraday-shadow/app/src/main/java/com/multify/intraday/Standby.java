package com.multify.intraday;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import android.app.NotificationManager;
import static com.multify.intraday.LiveFlow.need;

/** Persistent opt-in is bound to the exact account and budget. Never stores or replays signals. */
final class Standby {
    final LiveDesk desk;
    final Collector c;
    private static final String KEY="continuous36";
    private final AtomicBoolean scheduled=new AtomicBoolean();
    private volatile long retry;
    private volatile String consent;
    Standby(LiveDesk owner){
        desk=owner;c=desk.c;consent=desk.ledger.getString(KEY,"");
        // Retire old dual-entry settings before any service can resume trading.
        String raw=c.db.prefs.getString("actions",null);
        if(raw!=null){
            String safe=Integer.toString(c.db.actions().bits());
            if(!raw.equals(safe)){
                clear();
                c.db.prefs.edit().putString("actions",safe).commit();
            }
        }
    }
    boolean enabled(){return !consent.isEmpty();}
    private String configuration(String account,int startBps)throws Exception{
        return Journal.hash(account+"|"+c.db.actions().bits()+"|"+c.db.budget()+"|"+
            c.db.prefs.getString("overrides","{}")+"|CNC-MIS-"+startBps+"-"+StepStop.STEP);
    }
    String configuration()throws Exception{return configuration(c.api.accountKey,c.db.trailStartBps());}
    // The same monitor guards the start of live preflight. Saving cannot launch or resume a session.
    boolean editable(){
        return !desk.armed&&(!desk.starting||enabled()&&preOpen(c.now()));
    }
    synchronized void saveRules(boolean shortOnSell,int startBps,boolean keepStandby)throws Exception{
        StepStop.validateStart(startBps);
        need(editable()&&enabled()==keepStandby,"Trading status changed. Reopen Trade rules.");
        synchronized(c.db){
            boolean sameSwitch=shortOnSell==c.db.actions().on(Actions.POST);
            need(sameSwitch||!enabled()&&!desk.exposed(),"Pause live trading to change the SELL switch.");
            if(!enabled()){c.db.simpleSettings(shortOnSell,startBps);return;}
            // Before daily login we may have only the previously verified account. Live arming
            // still needs fresh authentication. Never grant permission for a changed account or budget.
            String account=c.api.credentials.getString("verifiedAccount","");
            need(!account.isEmpty()&&(c.api.accountKey.isEmpty()||account.equals(c.api.accountKey))&&
                consent.equals(configuration(account,c.db.trailStartBps()))&&c.db.actions().products(),
                "Account or rules changed. Pause standby and confirm again.");
            String next=configuration(account,startBps);
            try{
                c.db.simpleSettings(shortOnSell,startBps);
                need(configuration(account,startBps).equals(next)&&desk.ledger.edit().putString(KEY,next).commit(),
                     "Check saved rules and confirm standby again.");
                consent=next;
            }catch(Exception failed){clear();throw failed;}
        }
    }
    synchronized boolean matches(){try{return enabled()&&!c.api.accountKey.isEmpty()&&configuration().equals(consent);}catch(Exception e){return false;}}
    synchronized void clear(){
        if(!enabled())return;
        consent="";desk.ledger.edit().remove(KEY).commit();
    }
    synchronized void activate()throws Exception{
        need(InstallGuard.single(desk.context),InstallGuard.MESSAGE);
        need(!desk.armed&&!desk.starting&&!desk.locked()&&desk.safeToConnect()&&c.api.saved()&&
             c.api.valid()&&c.api.sameNetwork()&&!c.api.accountKey.isEmpty()&&SignalListener.connected&&
             c.api.accountKey.equals(c.api.credentials.getString("verifiedAccount","")),"Check saved Groww account and alerts");
        need(c.api.ddpi,"Groww DDPI required for overnight GTT sales");
        need(c.follow(false),"Pause simulation before enabling");
        String hash=configuration();
        need(desk.ledger.edit().putString(KEY,hash).commit(),"Unable to save 24/7 permission");
        consent=hash;retry=0;
        desk.banner="24/7 standby · waiting for verified entry hours";
        c.logs.status("STANDBY","Account and rules bound");c.db.revision++;
        try{desk.context.startForegroundService(new android.content.Intent(desk.context,TradeService.class));}
        catch(RuntimeException e){clear();throw new ReadOnly.Fault("Allow the foreground monitor");}
        resume();
    }
    void waiting(String message){
        retry=c.now()+15000;
        desk.banner="Standby · "+message;
        c.logs.status("STANDBY",message);c.db.revision++;
    }
    void resume(){
        if(enabled()&&scheduled.compareAndSet(false,true))desk.lane.execute(this::run);
    }
    static boolean transientFailure(Exception ex){
        if(ex instanceof java.io.IOException)return true;
        if(!(ex instanceof ReadOnly.Fault f))return false;
        String reason=f.label.toLowerCase(java.util.Locale.ROOT);
        return reason.startsWith("429")||reason.startsWith("http 5")||reason.contains("transport")||
            reason.contains("cooling down")||reason.contains("timed out")||reason.contains("network")||
            reason.startsWith("connect groww and allow")||reason.contains("foreground monitor");
    }
    static boolean preOpen(long now){return !Rules.start(now)&&Rules.start(now+30000);}
    private void run(){
        long now=c.now();
        try{
            if(!enabled()||desk.armed||desk.starting||desk.locked()||now<retry||c.busy||c.signingOut)return;
            if(!TradeService.active){
                try{desk.context.startForegroundService(new android.content.Intent(desk.context,TradeService.class));}
                catch(Exception denied){c.notice.login("Open Multify to restore the 24/7 monitor");retry=now+60000;}
                return;
            }
            if(!Rules.start(now)&&!preOpen(now))return;
            if(!SignalListener.connected||!desk.context.getSystemService(NotificationManager.class).areNotificationsEnabled()){
                desk.banner="Standby · allow Multify alerts and warnings";c.db.revision++;return;
            }
            if(!c.api.valid()||!c.api.sameNetwork()||c.api.accountKey.isEmpty()){
                desk.banner="Standby · waiting for Groww approval and fixed network";
                retry=now+15000;c.daily.opened();c.db.revision++;return;
            }
            if(!InstallGuard.single(desk.context)){desk.pause(InstallGuard.MESSAGE);c.notice.warn(InstallGuard.MESSAGE);return;}
            if(!matches()||!c.api.ddpi){desk.pause("Account, DDPI or budget changed · confirm again");return;}
            if(preOpen(now)&&desk.exposed()){
                if(!Rules.day(now).equals(c.api.tradingDay))c.api.master();
                return;
            }
            if(!desk.safeToConnect()){desk.pause("Review open trades before automatic start");return;}
            if(enabled())desk.arm(true);
        }catch(Exception e){retry=now+15000;c.logs.status("STANDBY","Morning checks pending");}
        finally{
            if(enabled()){
                long wait=desk.armed?10000:Rules.start(now)||preOpen(now)?1000:15000;
                desk.lane.schedule(this::run,wait,TimeUnit.MILLISECONDS);
            }else scheduled.set(false);
        }
    }
}
