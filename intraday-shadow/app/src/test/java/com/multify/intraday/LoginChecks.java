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
        boolean midCheck;
        Fixture(Context c,SecretKey isolated){super(c);this.isolated=isolated;}
        @Override SecretKey key(){return isolated;}
        @Override Network network(){return net;}
        @Override String currentAddress(){
            if(midCheck)assertTrue(sameNetwork());
            return address;
        }
        @Override JSONObject request(Route r,String key,String symbol,String body)throws Exception{
            assertEquals(Route.TOKEN,r);assertEquals(KEY,key);posts++;
            JSONObject j=new JSONObject(body);assertEquals(2,j.length());
            assertEquals("totp",j.getString("key_type"));assertFalse(body.contains(VECTOR));
            code=j.getString("totp");assertTrue(code.matches("[0-9]{6}"));
            return new JSONObject().put("isActive",true).put("token",TOKEN);
        }
        @Override void verify()throws Exception{assertEquals(TOKEN,token());}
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
}
