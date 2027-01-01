package com.multify.intraday;
import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import javax.crypto.*;
import org.json.*;
import android.content.Context;
import android.net.Network;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class LoginChecks {
    private static final String VECTOR="GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
    private static final String TOKEN="local-fixture-returned-access";
    private static final String KEY="local-fixture-totp-pair";
    private static final String IP="192.0.2.8";
    Context ctx;
    class Fixture extends ReadOnly {
        final SecretKey isolated;
        final Network net=org.robolectric.shadows.ShadowNetwork.newInstance(18);
        int posts;
        String address=IP,code;
        boolean midCheck,approval;
        String identity="Fixture identity";
        Fixture(Context c,SecretKey isolated){super(c);this.isolated=isolated;}
        @Override SecretKey key(){return isolated;}
        @Override Network network(){return net;}
        @Override String currentAddress(){
            if(midCheck)assertTrue(sameNetwork());
            return address;
        }
        @Override JSONObject request(Route r,String key,String symbol,String body)throws Exception{
            assertEquals(Route.TOKEN,r);assertEquals(KEY,key);posts++;
            if(approval)throw new Fault("403 • Approval required");
            JSONObject j=new JSONObject(body);assertEquals(2,j.length());
            assertEquals("totp",j.getString("key_type"));assertFalse(body.contains(VECTOR));
            code=j.getString("totp");assertTrue(code.matches("[0-9]{6}"));
            return new JSONObject().put("isActive",true).put("token",TOKEN);
        }
        @Override void verify()throws Exception{
            assertEquals(TOKEN,token());accountKey=identity;profile="NSE cash enabled";
        }
    }
    Fixture api;
    @Before public void create()throws Exception{
        ctx=RuntimeEnvironment.getApplication();api=new Fixture(ctx,KeyGenerator.getInstance("AES").generateKey());api.forget();
    }
    @Test public void originalPairAndEncryptedReuse()throws Exception{
        api.signIn(KEY,VECTOR,IP,true,true,false);
        assertTrue(api.saved());assertTrue(api.currentIp());assertEquals(1,api.posts);
        String prefs=api.store.getAll().toString()+api.credentials.getAll().toString();
        for(String value:new String[]{KEY,VECTOR,TOKEN,IP})assertFalse(prefs.contains(value));
        api.clear();assertFalse(api.valid());assertTrue(api.saved());
        var next=new Fixture(ctx,api.isolated);next.signIn("","","",false,false,true);
        assertTrue(next.currentIp());assertEquals(1,next.posts);assertEquals(TOKEN,next.token());
        next.forget();assertFalse(next.valid());assertFalse(next.saved());
    }
    @Test public void dailyAndCodeAreSeparate()throws Exception{
        api.signIn(KEY,"012345",IP,false,false,false);
        assertEquals("012345",api.code);assertEquals(1,api.posts);assertFalse(api.saved());
        api.signIn(TOKEN,"","",false,false,false);
        assertEquals(1,api.posts);assertTrue(api.valid());assertFalse(api.currentIp());
    }
    @Test public void wrongIpBeforeTokenExchange()throws Exception{
        api.address="192.0.2.9";
        try{api.signIn(KEY,VECTOR,IP,true,true,false);fail();}catch(ReadOnly.Fault expected){}
        assertFalse(api.saved());assertFalse(api.valid());assertEquals(0,api.posts);
    }
    @Test public void refreshIsStableAndMismatchClears()throws Exception{
        api.signIn(KEY,VECTOR,IP,true,false,false);
        api.midCheck=true;api.recheckAddress();assertTrue(api.sameNetwork());
        api.address="192.0.2.90";try{api.recheckAddress();fail();}catch(ReadOnly.Fault expected){}
        assertFalse(api.sameNetwork());
    }
    @Test public void saveBeforeNetworkAndEditOnlyTheAddress()throws Exception{
        api.updatePair(KEY,VECTOR,IP);
        assertEquals(0,api.posts);assertTrue(api.savedIp());assertTrue(api.saved());assertFalse(api.valid());
        api.address="192.0.2.9";
        try{api.signIn("","","",true,false,true);fail();}catch(ReadOnly.Fault expected){}
        assertTrue(api.saved());assertFalse(api.valid());assertEquals(0,api.posts);
        api.updatePair("","",api.address);
        var restart=new Fixture(ctx,api.isolated);restart.address=api.address;
        restart.signIn("","","",true,false,true);
        assertTrue(restart.currentIp());assertTrue(restart.valid());
        assertFalse(restart.credentials.getAll().toString().contains(api.address));
        try{restart.updatePair("","bad!!","");fail();}catch(ReadOnly.Fault expected){}
        assertTrue(restart.valid());assertTrue(restart.saved());
    }
    @Test public void dailyIpPersistsWithoutPlaintextOrPair()throws Exception{
        api.useDaily(TOKEN,IP);assertTrue(api.savedIp());assertFalse(api.saved());
        assertFalse(api.credentials.getAll().toString().contains(IP));
        api.clear();assertTrue(api.savedIp());
        api.useDaily(TOKEN,"");assertTrue(api.currentIp());api.forget();assertFalse(api.savedIp());
    }
    @Test public void tamperCannotExtendDailySession()throws Exception{
        api.signIn(TOKEN,"",IP,false,false,false);
        api.store.edit().putLong("expiry",api.store.getLong("expiry",0)+86400000L).commit();
        try{api.token();fail();}catch(java.security.GeneralSecurityException expected){}
    }

    private Collector session(Fixture client)throws Exception{
        var helper=new AndroidChecks();helper.init();
        ctx.getSharedPreferences("live_mis_3",0).edit().clear().commit();
        Collector c=new Collector(ctx,client);assertTrue(c.db.init());return c;
    }
    private void close(Collector c){
        c.logs.close();c.real.lane.shutdownNow();c.lane.shutdownNow();c.reads.shutdownNow();
        c.account.shutdownNow();c.feed.io.shutdownNow();
    }
    @Test public void standbyBindsBudgetAndAccountAndForgetsOnPause()throws Exception{
        var helper=new AndroidChecks();helper.init();
        ctx.getSharedPreferences("live_mis_3",0).edit().clear().commit();
        api.updatePair(KEY,VECTOR,IP);
        long early=Rules.time(AndroidChecks.when()).withHour(7).toInstant().toEpochMilli();
        var clock=new java.util.concurrent.atomic.AtomicLong(early);
        var c=new Collector(ctx,api,clock::get);
        try{
            SignalListener.connected=true;TradeService.active=true;c.db.init();c.db.simpleSettings(true);
            assertEquals(DailySession.Outcome.CONNECTED,c.daily.refresh(true));
            assertThrows(ReadOnly.Fault.class,()->c.real.standby.activate());
            api.ddpi=true;c.real.standby.activate();
            assertTrue(c.real.standby.matches());assertFalse(c.real.armed);assertFalse(c.real.starting);
            assertTrue(new Standby(c.real).matches());
            c.real.starting=true;
            clock.set(Rules.time(early).withHour(9).withMinute(14).withSecond(55).toInstant().toEpochMilli());
            assertTrue(c.real.standby.editable());
            c.real.standby.saveRules(true,55,true);
            clock.addAndGet(5000);
            assertFalse(c.real.standby.editable());
            assertThrows(ReadOnly.Fault.class,()->c.real.standby.saveRules(true,45,true));
            clock.set(early);c.real.starting=false;
            assertTrue(new Standby(c.real).matches());assertEquals(55,c.db.trailStartBps());
            assertThrows(ReadOnly.Fault.class,()->c.real.standby.saveRules(false,45,true));
            assertEquals(55,c.db.trailStartBps());
            String original=api.accountKey;api.accountKey="";
            c.real.standby.saveRules(true,25,true);
            assertFalse(c.real.standby.matches());
            api.accountKey=original;assertTrue(new Standby(c.real).matches());
            api.accountKey="other";
            assertThrows(ReadOnly.Fault.class,()->c.real.standby.saveRules(true,75,true));
            assertFalse(c.real.standby.matches());api.accountKey=original;
            c.db.limits(25000,"",0);assertFalse(c.real.standby.matches());
            assertThrows(ReadOnly.Fault.class,()->c.real.standby.saveRules(true,40,true));
            assertEquals(25,c.db.trailStartBps());
            c.real.pause("User off");assertFalse(new Standby(c.real).enabled());
            assertTrue(c.real.legs.isEmpty());
        }finally{SignalListener.connected=false;TradeService.active=false;close(c);}
    }
    @Test public void nextRenewalUsesIndiaTimeAcrossYearBoundary(){
        var early=java.time.ZonedDateTime.of(2026,12,31,6,4,50,0,Rules.IST).toInstant().toEpochMilli();
        assertEquals(early+10000,DailySession.next(early));
        long rollover=DailySession.next(early+10000);
        assertEquals("2027-01-01",Rules.day(rollover));
        assertEquals(6,Rules.time(rollover).getHour());assertEquals(5,Rules.time(rollover).getMinute());
    }
    @Test public void dailyRefreshReusesEncryptedPairWithoutArming()throws Exception{
        api.updatePair(KEY,VECTOR,IP);
        Collector c=session(api);
        try{
            assertEquals(DailySession.Outcome.CONNECTED,c.daily.refresh(true));
            assertEquals(1,api.posts);assertTrue(api.currentIp());assertTrue(api.valid());
            assertEquals(DailySession.Outcome.IDLE,c.daily.refresh(true));assertEquals(1,api.posts);
            api.store.edit().putLong("expiry",0).commit();
            assertEquals(DailySession.Outcome.CONNECTED,c.daily.refresh(true));assertEquals(2,api.posts);
            assertFalse(c.following());assertFalse(c.real.armed);assertFalse(c.real.starting);
            assertTrue(c.real.legs.isEmpty());assertTrue(c.real.ledger.getAll().isEmpty());
            assertFalse(api.credentials.getAll().toString().contains(VECTOR));
            api.forget();assertEquals(DailySession.Outcome.IDLE,c.daily.refresh(true));assertEquals(2,api.posts);
        }finally{close(c);}
    }
    @Test public void processRestartRechecksWithoutAnotherTokenRequest()throws Exception{
        api.updatePair(KEY,VECTOR,IP);api.signIn("","","",true,false,true);
        Fixture restarted=new Fixture(ctx,api.isolated);
        var c=session(restarted);
        try{
            assertEquals(DailySession.Outcome.CONNECTED,c.daily.refresh(false));assertEquals(0,restarted.posts);
            assertTrue(restarted.currentIp());assertFalse(c.real.armed);
        }finally{close(c);}
    }
    @Test public void wrongNetworkNeverExchangesSavedCode()throws Exception{
        api.updatePair(KEY,VECTOR,IP);api.address="192.0.2.100";
        var c=session(api);
        try{
            assertEquals(DailySession.Outcome.RETRY,c.daily.refresh(true));assertEquals(0,api.posts);
            assertFalse(api.valid());assertTrue(api.saved());assertFalse(c.real.armed);
            assertEquals(DailySession.CONNECTION,c.daily.message);assertFalse(c.busy);
        }finally{close(c);}
    }
    @Test public void brokerApprovalFailureDoesNotLoopOrLosePair()throws Exception{
        api.updatePair(KEY,VECTOR,IP);api.approval=true;
        var c=session(api);
        try{
            assertEquals(DailySession.Outcome.ATTENTION,c.daily.refresh(true));
            assertEquals(DailySession.Outcome.ATTENTION,c.daily.refresh(false));
            assertEquals(1,api.posts);assertTrue(api.saved());assertFalse(api.valid());
            assertEquals(DailySession.NEEDS_APPROVAL,c.daily.message);assertFalse(c.real.armed);
            api.approval=false;api.signIn("","","",true,false,true);c.daily.connectedManually();
            assertTrue(api.valid());assertEquals("",c.daily.message);assertFalse(c.real.armed);
        }finally{close(c);}
    }
    @Test public void changedAccountStopsRefresh()throws Exception{
        api.updatePair(KEY,VECTOR,IP);api.signIn("","","",true,false,true);api.clear();
        api.identity="other fixture";
        var c=session(api);
        try{
            assertEquals(DailySession.Outcome.ATTENTION,c.daily.refresh(true));
            assertFalse(api.valid());assertTrue(api.saved());assertFalse(c.real.armed);
        }finally{close(c);}
    }
    @Test public void refreshNeverDisturbsAnActiveDeskOrManualLogin()throws Exception{
        api.updatePair(KEY,VECTOR,IP);
        var c=session(api);
        try{
            c.real.armed=true;assertEquals(DailySession.Outcome.IDLE,c.daily.refresh(true));
            c.real.armed=false;c.busy=true;assertEquals(DailySession.Outcome.RETRY,c.daily.refresh(true));
            c.busy=false;assertEquals(0,api.posts);assertFalse(api.valid());
            api.forget();api.useDaily(TOKEN,IP);api.clear();
            assertEquals(DailySession.Outcome.IDLE,c.daily.refresh(true));assertEquals(0,api.posts);
        }finally{close(c);}
    }
    @Test public void singleScheduledJobRequiresNetworkAndCanBeCancelled()throws Exception{
        api.updatePair(KEY,VECTOR,IP);
        var c=session(api);
        try{
            try{androidx.work.WorkManager.getInstance(ctx);}
            catch(IllegalStateException absent){
                androidx.work.WorkManager.initialize(ctx,new androidx.work.Configuration.Builder().build());
            }
            var wm=androidx.work.WorkManager.getInstance(ctx);
            long now=c.now();long target=DailySession.next(now);
            String name=DailySession.TAG+"-"+Rules.day(target);
            assertTrue(c.daily.schedule());assertTrue(c.daily.schedule());
            var jobs=wm.getWorkInfosForUniqueWork(name).get(6,java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(1,jobs.size());
            var info=jobs.get(0);
            assertEquals(androidx.work.NetworkType.CONNECTED,info.getConstraints().getRequiredNetworkType());
            assertTrue(Math.abs(info.getInitialDelayMillis()-(target-now))<5000);
            assertEquals(0,api.posts);assertFalse(c.real.armed);
            api.forget();c.daily.remove();
            var state=wm.getWorkInfoById(info.getId()).get(6,java.util.concurrent.TimeUnit.SECONDS);
            assertTrue(state==null||state.getState()==androidx.work.WorkInfo.State.CANCELLED);
        }finally{close(c);}
    }
}
