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
            String[] labels={"Open experiments","Paid equity alerts","Closed experiments","Shadow outcomes"};
            for(int i=0;i<4;i++){nav.setSelectedItemId(i+1);assertTrue(labels[i],label(top,labels[i]));}
            a.budget();a.settings();a.strategy();
        }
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
    @Test public void readEndpoints(){
        assertTrue(ReadOnly.status(401).contains("Sign in"));assertTrue(ReadOnly.status(403).contains("grants"));
        assertTrue(ReadOnly.status(429).contains("backoff"));
        var i=ReadOnly.parse("NSE,1,AAA,NSE-AAA,Alpha Test,EQ,CASH,EQ,TEST,,,,,1,0.05,,,1,1,AAA-EQ,1");
        assertTrue(i.intraday());assertEquals(.05,i.tick(),.00001);
        for(var r:ReadOnly.Route.values())assertFalse(r.path.startsWith("order"));
    }
}
