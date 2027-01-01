package com.multify.intraday;
import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import android.content.Context;
import android.view.*;
import android.widget.*;
import java.io.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class AndroidChecks {
    Context ctx;
    @Before public void init()throws Exception{
        ctx=RuntimeEnvironment.getApplication();
        java.lang.reflect.Field field=Journal.class.getDeclaredField("instance");field.setAccessible(true);field.set(null,null);
        field=Collector.class.getDeclaredField("instance");field.setAccessible(true);field.set(null,null);
        ctx.deleteDatabase("study.db");ctx.getSharedPreferences("intraday_shadow",0).edit().clear().commit();
    }
    boolean label(View v,String s){
        if(v instanceof TextView t&&s.contentEquals(t.getText()))return true;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)if(label(g.getChildAt(i),s))return true;
        return false;
    }
    @Test public void screens(){
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            var a=controller.get();a.draw();View top=a.getWindow().getDecorView();
            var nav=a.nav;
            assertEquals(3,nav.getMenu().size());String[] labels={"Open positions","Multify alerts","Closed trades"};
            for(int i=0;i<3;i++){nav.setSelectedItemId(i+1);assertTrue(labels[i],label(top,labels[i]));}
            a.budget();a.login();a.actions();
        }
    }
    @Test @Config(sdk=35,qualifiers="w360dp-h800dp-night") public void nightMode(){
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            var a=controller.get();a.draw();
            for(int i=1;i<=3;i++)a.nav.setSelectedItemId(i);
            assertTrue(label(a.getWindow().getDecorView(),"Closed trades"));
        }
    }
    @Test public void rollover()throws Exception{
        var c=Collector.get(ctx);var db=c.db;db.init();
        assertTrue(db.step(true,"BUY","ABC","id",1000,100,100,.05,true));
        c.expireOld(86401000);
        assertFalse(db.engine(true).active("ABC"));
        assertTrue(Double.isNaN(db.engine(true).positions().get(0).net()));
    }
    @Test public void packageAndDedup()throws Exception{
        var j=Journal.get(ctx);String msg="✅ Book Profit : SHADOWFAX\nExit Price: 251.05\nReturns 🚀 : 0.11% on capital";
        assertNull(j.capture("other","id",msg,1000,1200));
        assertEquals("Observed",j.capture(SignalParser.SOURCE,"id",msg,1000,1200).getString("state"));
        assertNull(j.capture(SignalParser.SOURCE,"id",msg,1000,1300));
        assertEquals("Duplicate update",j.capture(SignalParser.SOURCE,"id2",msg,1200,1300).getString("state"));
        assertEquals("Stale signal",j.capture(SignalParser.SOURCE,"id3",msg,1300,50000).getString("state"));
    }
    @Test public void databaseRestartAndPortableBackup()throws Exception{
        var j=new Journal(ctx);assertTrue(j.init());
        assertTrue(j.step(false,"BUY","ABC","id",1,100,100,.05,true));
        assertTrue(j.step(false,"TICK","ABC","second",2,101,101,.05,true));j.close();
        var k=new Journal(ctx);assertTrue(k.init());assertTrue(k.engine(false).positions().get(0).armed());
        var out=new ByteArrayOutputStream();String pass="testing only 123";
        k.backup(out,pass.toCharArray());byte[] good=out.toByteArray();k.close();ctx.deleteDatabase("study.db");
        var other=new Journal(ctx);assertTrue(other.init());byte[] bad=good.clone();bad[bad.length-1]^=1;
        try{other.restore(new ByteArrayInputStream(bad),pass.toCharArray());fail();}catch(Exception expected){assertEquals(0,other.count());}
        other.restore(new ByteArrayInputStream(good),pass.toCharArray());
        assertEquals(2,other.count());assertTrue(other.engine(false).positions().get(0).armed());
        try{other.restore(new ByteArrayInputStream(good),pass.toCharArray());fail();}catch(Exception expected){assertEquals(2,other.count());}
    }
    @Test public void historyValidation()throws Exception{
        String bar="[\"2026-12-29T09:32:00\",101,102,100,101.5,50]";
        var one=new org.json.JSONArray("["+bar+"]");
        var data=History.normalize("ABC","2026-12-29","09:31","09:37",one);
        assertEquals(1,data.getInt("inside"));assertEquals(102,data.getDouble("hi"),.0001);
        assertEquals(.49505,data.getDouble("first"),.0001);
        try{History.normalize("ABC","2026-12-29","09:31","09:37",new org.json.JSONArray("["+bar+","+bar+"]"));fail();}
        catch(IllegalArgumentException expected){}
    }
    @Test public void afterMarket()throws Exception{
        var j=Journal.get(ctx);j.init();assertEquals(1,j.compare().size());
        j.step(true,"BUY","ABC","b",1,100,100,.05,true);
        j.step(true,"TICK","ABC","t",2,101,101,.05,true);
        j.step(true,"END","ABC","e",3,100.5,100.5,.05,false);
        assertTrue(j.compare().size()>=6);
        assertTrue(j.compare().toString().contains("1 closed on 1 dates"));
    }
    static long when(){return java.time.LocalDateTime.parse("2026-12-30T10:30:00").atZone(Rules.IST).toInstant().toEpochMilli();}
    static final String BULL="✅ Released: Equity Intraday Trade\n🔶 Stock Name: ABC\n🔶 Target: 105\n🔶 Entry Range: 99.9-100.1\n🔶 Stop Loss: 97";
    static final String SELL="✅ Book Profit : ABC\nExit Price: 100.1\nReturns 🚀 : 0.1% on capital";
    static final ReadOnly.Instrument CASH=new ReadOnly.Instrument(.05,1,true,0);
    static org.json.JSONObject quote(long clock,double bid,double ask)throws Exception{
        return new org.json.JSONObject().put("day_change_perc",0).put("bid_price",bid).put("offer_price",ask)
            .put("bid_quantity",1000).put("offer_quantity",1000).put("last_trade_time",clock);
    }
    org.json.JSONObject capture(Journal db,String text,long at)throws Exception{
        return db.capture(SignalParser.SOURCE,"tag"+at,text,at-5,at);
    }
    @Test public void phoneToQuoteAndTrailing()throws Exception{
        var c=Collector.get(ctx);var db=c.db;long t=when();var signal=capture(db,BULL,t);
        assertTrue(c.process("ABC",signal,CASH,quote(t,100,100.05),t+1,t+125));
        assertEquals(125,c.lastActionMs);var p=db.engine(true).positions().get(0);
        assertEquals(1,db.engine(true).positions().size());
        c.process("ABC",signal,CASH,quote(t,100.6,100.65),t+300,t+400);
        assertTrue(p.armed());assertEquals(100.60,p.stop(),.0001);
        c.process("ABC",signal,CASH,quote(t-1,98,98.05),t+500,t+600);
        assertFalse(p.closed());
        c.process("ABC",signal,CASH,quote(t,100.4,100.45),t+700,t+820);
        assertEquals(ShadowEngine.Exit.TRAIL_STOP,p.reason());
        assertNotNull(db.action(signal.getString("id")));
    }
    @Test public void closeOnWideQuoteWhilePaused()throws Exception{
        var c=Collector.get(ctx);long t=when();var j=c.db;j.configure(Actions.DEFAULT|Actions.COUNTER|Actions.POST,true);
        j.limits(20000,"ABC",5000);var signal=capture(j,BULL,t);
        c.process("ABC",signal,CASH,quote(t,100,100),t+1,t+2);
        assertEquals(1,j.engine(true).positions().size());
        for(var p:j.engine(true).positions()){assertTrue(p.isLong());assertEquals(50,p.qty);}
        j.prefs.edit().putBoolean("pause",true).commit();
        var sell=capture(j,SELL,t+200);
        c.process("ABC",sell,CASH,quote(t+220,99.6,100.5),t+211,t+330);
        assertEquals(1,j.engine(true).positions().size());
        for(var p:j.engine(true).positions())assertEquals(ShadowEngine.Exit.BOOK_PROFIT,p.reason());
        assertEquals(130,c.lastActionMs);
    }
    @Test public void sellCannotCreateAnUnownedShort()throws Exception{
        long t=when();
        var c=new Collector(ctx,new ReadOnly(ctx),()->t+130);
        try{
            var j=c.db;j.configure(Actions.DEFAULT|Actions.POST,true);
            var signal=capture(j,BULL,t);var sell=capture(j,SELL,t+110);
            // Put both deliveries ahead of the simulated responses on the same writer.
            c.lane.submit(()->{
                c.onSignal(signal);c.onSignal(sell);
                assertEquals(sell.getString("id"),c.newest.get("ABC"));
                c.process("ABC",signal,CASH,quote(t,100,100),t+50,t+200);
                c.process("ABC",sell,CASH,quote(t+300,100,100),t+300,t+350);
                assertTrue(j.engine(true).positions().isEmpty());
                assertTrue(j.has("skip-"+signal.getString("id")));
                assertTrue(j.has("skip-"+sell.getString("id")));
                assertEquals("Superseded alert",j.action(signal.getString("id")).getString("reason"));
                assertEquals("No matching open call",j.action(sell.getString("id")).getString("reason"));
                return null;
            }).get(5,java.util.concurrent.TimeUnit.SECONDS);
        }finally{
            c.lane.shutdownNow();c.logs.close();c.feed.io.shutdownNow();
            c.account.shutdownNow();c.reads.shutdownNow();c.real.lane.shutdownNow();
        }
    }
    @Test public void directShortAndCover()throws Exception{
        var c=Collector.get(ctx);long t=when();var j=c.db;j.configure(Actions.DEFAULT|Actions.DIRECT|Actions.POST,true);
        var signal=capture(j,BULL.replace("105","96").replace("97","104"),t);
        c.process("ABC",signal,CASH,quote(t,100,100.05),t+10,t+85);
        assertEquals(ShadowEngine.Leg.DIRECT_SHORT,j.engine(true).positions().get(0).leg);
        var sell=capture(j,SELL,t+200);
        c.process("ABC",sell,CASH,quote(t+201,99,99.1),t+210,t+300);
        assertEquals(1,j.engine(true).positions().size());assertFalse(j.engine(true).open("ABC"));
    }
    View control(View root,String name){
        if(name.contentEquals(root.getContentDescription()==null?"":root.getContentDescription())||
            root instanceof Button b&&name.contentEquals(b.getText()))return root;
        if(root instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            View child=control(g.getChildAt(i),name);if(child!=null)return child;
        }
        return null;
    }
    @Test @Config(sdk=35,qualifiers="w360dp-h800dp-night") public void editableTrailPersistsAndRejectsBadValues()throws Exception{
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            var a=controller.get();var dialog=a.actions();var panel=dialog.getWindow().getDecorView();
            EditText field=(EditText)control(panel,"Start trailing at (%)");
            assertEquals("0.30",field.getText().toString());
            control(panel,"+0.10").performClick();assertEquals("0.40",field.getText().toString());
            control(panel,"−0.10").performClick();assertEquals("0.30",field.getText().toString());
            var save=dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
            field.setText("0");save.performClick();assertTrue(dialog.isShowing());assertNotNull(field.getError());
            field.setText("10.01");save.performClick();assertTrue(dialog.isShowing());
            assertEquals(30,Journal.get(ctx).trailStartBps());
            field.setText("0.55");assertTrue(label(panel,"+0.55%  →  +0.65%  →  +0.75%"));
            save.performClick();assertEquals(55,Journal.get(ctx).trailStartBps());
            var again=a.actions();var ui=again.getWindow().getDecorView();
            assertEquals("0.55",((EditText)control(ui,"Start trailing at (%)")).getText().toString());
            control(ui,"0.30%").performClick();again.dismiss();
            try(var copy=new Journal(ctx)){assertEquals(55,copy.trailStartBps());}
        }
    }
    @Test public void existingPaperPositionKeepsOriginalStartAfterSettingsChangeAndReplay()throws Exception{
        var j=Journal.get(ctx);j.init();j.simpleSettings(true,55);
        assertTrue(j.step(true,"BUY","ABC","buy1",1,100,100,.05,true));
        j.simpleSettings(true,15);
        assertTrue(j.step(true,"TICK","ABC","tick1",2,100.4,100.4,.05,false));
        assertFalse(j.engine(true).positions().get(0).armed());
        assertTrue(j.step(true,"SHORT","XYZ","sell1",3,100,100,.05,true));
        assertTrue(j.step(true,"TICK","XYZ","tick2",4,99.85,99.85,.05,false));
        try(var copy=new Journal(ctx)){
            assertTrue(copy.init());var trades=copy.engine(true).positions();
            assertEquals(55,trades.get(0).ladder.startBps);assertFalse(trades.get(0).armed());
            assertEquals(15,trades.get(1).ladder.startBps);assertTrue(trades.get(1).armed());
            assertEquals(99.85,trades.get(1).stop(),.0001);
        }
    }
    @Test public void settingsRoundTripAndOldJournal()throws Exception{
        var j=new Journal(ctx);j.init();j.limits(15000,"ABC",3000);j.configure(Actions.DEFAULT|Actions.COUNTER,false);
        assertTrue(j.step(false,"BUY","ABC","single",1,100,100,.05,true));
        assertEquals(Actions.DEFAULT,j.actions().bits());
        // Construct a pre-upgrade row, bypassing the new-entry policy for history only.
        j.save(j.latest("MANUAL",1).get(0).put("kind","SAMPLE").put("id","legacy").put("actions",-1));
        j.prefs.edit().putString("actions",""+(Actions.DEFAULT|Actions.COUNTER)).commit();
        var out=new ByteArrayOutputStream();String pass="test password 12";
        j.backup(out,pass.toCharArray());j.close();ctx.deleteDatabase("study.db");
        ctx.getSharedPreferences("intraday_shadow",0).edit().clear().commit();
        var k=new Journal(ctx);k.init();k.restore(new ByteArrayInputStream(out.toByteArray()),pass.toCharArray());
        assertFalse(k.fast());assertEquals(3000,k.budget("ABC"),.001);assertEquals(15000,k.budget("XYZ"),.001);
        assertEquals(Actions.DEFAULT,k.actions().bits());
        assertEquals(30,k.engine(false).positions().get(0).qty);
        assertEquals(1,k.engine(false).positions().size());
        assertEquals(2,k.engine(true).positions().size());
        assertTrue(k.prefs.getBoolean("pause",false));assertFalse(k.prefs.getBoolean("sample",true));
        k.limits(20000,"ABC",0);assertEquals(20000,k.budget("ABC"),.001);
    }
    CompoundButton switchFor(View view,String title){
        if(view instanceof CompoundButton b&&title.contentEquals(b.getText()))return b;
        if(view instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            CompoundButton b=switchFor(g.getChildAt(i),title);if(b!=null)return b;
        }
        return null;
    }
    @Test @Config(sdk=35,qualifiers="w360dp-h800dp-night") public void editSwitches()throws Exception{
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            var a=controller.get();var d=a.actions();View panel=d.getWindow().getDecorView();
            assertNull(switchFor(panel,"Also open a short on BUY"));
            var post=switchFor(panel,"Open a short on SELL");assertTrue(post.isChecked());post.performClick();
            assertTrue(label(panel,"2% stop from average entry"));
            assertNull(switchFor(panel,"Fast quote checks"));
            d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            var j=Journal.get(ctx);assertFalse(j.actions().both());assertFalse(j.actions().on(Actions.DIRECT));assertTrue(j.actions().on(Actions.CLOSE));assertTrue(j.fast());
            assertFalse(j.actions().on(Actions.POST));assertEquals(2,j.pref("hard",1),0);
        }
    }

    @Test @Config(sdk=35,qualifiers="w360dp-h800dp-night") public void brokerPanelAndLogin(){
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            var a=controller.get();a.draw();
            View panel=a.getWindow().getDecorView();
            assertTrue(label(panel,"REAL MONEY OFF"));
            assertFalse(label(panel,"REAL MONEY · LIVE"));
            var live=switchFor(panel,"Real money");
            assertNotNull(live);assertFalse(live.isChecked());
            assertFalse(switchFor(panel,"Paper trading (optional)").isChecked());
            assertTrue(label(panel,"Tests Multify alerts with virtual money. Sends no Groww orders."));
            live.performClick();
            assertFalse(Collector.get(ctx).real.armed);
            assertFalse(switchFor(panel,"Real money").isChecked());
            assertTrue(label(panel,"REAL MONEY OFF"));
            assertFalse(label(panel,"Start sampling"));assertFalse(label(panel,"Replay desk"));
            var login=a.login();View l=login.getWindow().getDecorView();
            assertTrue(label(l,"TOTP token"));assertTrue(label(l,"TOTP secret"));assertTrue(label(l,"Registered static IP"));
            assertTrue((login.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
        }
    }
    @Test public void savedLoginIsMaskedAndDistinctFromConnection(){
        ctx.getSharedPreferences("local_groww_login",0).edit().putString("iv","fixture").putString("saved","sealed").commit();
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            var a=controller.get();var d=a.login();View panel=d.getWindow().getDecorView();
            assertTrue(label(panel,"••••••  Saved"));assertTrue(label(panel,"Static IP"));assertTrue(label(panel,"TOTP secret"));
            assertTrue(label(panel,"TOTP token"));assertTrue(label(panel,"Sign-in required"));
            assertFalse(label(panel,"sealed"));assertTrue(label(panel,"Connect with saved login"));
        }
    }
    @Test public void defaultLongThenSellShortWithTwoPercentStops()throws Exception{
        var c=Collector.get(ctx);long t=when();var db=c.db;
        assertFalse(db.actions().both());assertTrue(db.actions().on(Actions.POST));
        c.process("ABC",capture(db,BULL,t),CASH,quote(t,100,100),t+1,t+65);
        var ps=db.engine(true).positions();assertEquals(1,ps.size());
        assertEquals(ShadowEngine.Side.LONG,ps.get(0).side);assertEquals(98,ps.get(0).stop(),1e-6);
        var close=capture(db,SELL,t+110);
        c.process("ABC",close,CASH,quote(t+170,100,100),t+120,t+260);
        assertEquals(2,ps.size());assertEquals(ShadowEngine.Exit.BOOK_PROFIT,ps.get(0).reason());
        assertEquals(ShadowEngine.Side.SHORT,ps.get(1).side);assertEquals(102,ps.get(1).stop(),1e-6);
        assertEquals(ps.get(0).exitedAt(),ps.get(1).enteredAt);
        c.process("ABC",close,CASH,quote(t+290,101.9,101.95),t+270,t+310);
        assertFalse(ps.get(1).closed());
        c.process("ABC",close,CASH,quote(t+380,101.95,102),t+330,t+410);
        assertEquals(ShadowEngine.Exit.HARD_STOP,ps.get(1).reason());
    }
    @Test public void stepSellAndRestore()throws Exception{
        var c=Collector.get(ctx);long t=when();var db=c.db;
        var entry=capture(db,BULL,t);
        c.process("ABC",entry,CASH,quote(t,100,100),t+10,t+85);
        var sell=capture(db,SELL,t+200);
        c.process("ABC",sell,CASH,quote(t+220,100.8,100.85),t+210,t+300);
        var positions=db.engine(true).positions();
        assertEquals(2,positions.size());assertTrue(positions.get(0).armed());assertFalse(positions.get(0).closed());
        assertEquals(100.8,positions.get(0).stop(),1e-6);assertEquals(100.8,positions.get(1).entry,1e-6);
        assertTrue(db.action(sell.getString("id")).getString("result").contains("Long trailing"));
        assertTrue(db.action(sell.getString("id")).getString("result").contains("Short opened"));
        Journal after=new Journal(ctx);assertTrue(after.init());
        assertEquals(2,after.engine(true).positions().size());
        assertEquals(100.8,after.engine(true).positions().get(0).stop(),1e-6);
        assertTrue(after.step(true,"TICK","ABC","tick",t+450,100.75,100.8,.05,true));
        assertEquals(ShadowEngine.Exit.TRAIL_STOP,after.engine(true).positions().get(0).reason());
        assertFalse(after.engine(true).positions().get(1).closed());after.close();
    }
    @Test public void recoveredNotificationsDoNotEnter()throws Exception{
        var c=Collector.get(ctx);long t=when();
        var recovered=c.db.capture(SignalParser.SOURCE,"existing",BULL,t-20,t,false);
        assertFalse(Collector.eligible(recovered,t));
        var fresh=capture(c.db,BULL,t+100);
        c.db.prefs.edit().putLong("followFrom",t+120).commit();
        c.process("ABC",fresh,CASH,quote(t+130,100,100.05),t+125,t+160);
        assertEquals(0,c.db.engine(true).positions().size());
    }
    @Test public void readEndpoints(){
        assertTrue(ReadOnly.status(401).contains("Sign in"));assertTrue(ReadOnly.status(403).contains("grants"));
        assertTrue(ReadOnly.status(429).contains("backoff"));
        var i=ReadOnly.parse("NSE,1,AAA,NSE-AAA,Alpha Test,EQ,CASH,EQ,TEST,,,,,1,0.05,,,1,1,AAA-EQ,1");
        assertTrue(i.intraday());assertEquals(.05,i.tick(),.00001);
        for(var r:ReadOnly.Route.values())if(r.path.startsWith("order"))
            assertTrue(r==ReadOnly.Route.ORDERS||r==ReadOnly.Route.ACTIVE_GTT||r==ReadOnly.Route.GTT_HISTORY||r==ReadOnly.Route.OCO||r==ReadOnly.Route.GTT||r==ReadOnly.Route.ACTIVE_OCO||r==ReadOnly.Route.REFERENCE||r==ReadOnly.Route.DETAIL);
        assertTrue(ReadOnly.Route.ORDERS.path.startsWith("order/list?"));
        assertTrue(ReadOnly.Route.ACTIVE_GTT.path.startsWith("order-advance/list?"));
        assertTrue(ReadOnly.Route.GTT.path.startsWith("order-advance/status/CASH/GTT/"));
        assertTrue(ReadOnly.Route.ACTIVE_OCO.path.startsWith("order-advance/list?"));
    }
}
