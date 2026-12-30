package com.multify.intraday;

final class BrokerChecks {
    static int n;
    static void ok(boolean condition){if(!condition)throw new AssertionError("Check "+(n+1));n++;}
    interface Work{void run()throws Exception;}
    static void reject(Work w)throws Exception{try{w.run();throw new AssertionError("Accepted "+(n+1));}catch(IllegalArgumentException expected){n++;}}
    static final long T=java.time.LocalDateTime.parse("2026-12-30T10:00:00").atZone(Rules.IST).toInstant().toEpochMilli();
    static String gate(String type,int bits,long post,boolean current,boolean fresh,boolean paused){
        return Ticket.skip(type,fresh,post,T-20,T-11000,T,paused,current,new Actions(bits));
    }
    static Ticket plan(boolean bear,double budget,double cash,double price,int lot,long freeze,double sl){
        return Ticket.prepare("ABC",bear,99,101,sl,budget,6000,cash,.01,100,price,250,200,T-50,T,95,105,.05,lot,freeze);
    }
    public static void main(String[] args)throws Exception{
        // Public RFC 6238 vectors. Same seed and 59 second result as Trader Pro's Kotlin test.
        final String vector="GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
        ok("287082".equals(GrowwLogin.otp(vector,59)));
        ok("081804".equals(GrowwLogin.otp(vector,1111111109L)));
        ok("050471".equals(GrowwLogin.otp(vector,1111111111L)));
        ok("005924".equals(GrowwLogin.otp(vector,1234567890L)));
        ok("279037".equals(GrowwLogin.otp(vector,2000000000L)));
        ok("353130".equals(GrowwLogin.otp(vector,20000000000L)));
        ok("287082".equals(GrowwLogin.otp("gezd gnbv-gy3tqojq gezdgnbvgy3tqojq=",59)));
        reject(()->GrowwLogin.otp("123456",59));reject(()->GrowwLogin.otp("",59));
        reject(()->GrowwLogin.otp("B",59));reject(()->GrowwLogin.otp(vector,-1));
        reject(()->GrowwLogin.key("x\ninvalidHeader"));
        ok(GrowwLogin.sameIp("192.0.2.8"," 192.0.2.8 "));ok(!GrowwLogin.sameIp("192.0.2.1","192.0.2.2"));
        ok(!GrowwLogin.sameIp("",""));ok(!GrowwLogin.sameIp(null,""));ok(!GrowwLogin.sameIp("host","host"));
        ok(GrowwLogin.expiry("2026-12-30T10:30:00",T)==T+1800000);
        ok(GrowwLogin.expiry("2026-12-30T05:00:00Z",T)==T+1800000);
        ok(GrowwLogin.expiry("2027-01-31T12:00:00+05:30",T)==Rules.expiry(T));
        reject(()->GrowwLogin.expiry("2026-12-30T09:59:00",T));
        int d=Actions.DEFAULT;
        ok(gate("RELEASE",d,T-50,true,true,false).isEmpty());
        ok(gate("SHORT_OBSERVATION",d|Actions.DIRECT,T-50,true,true,false).isEmpty());
        ok(!gate("SHORT_OBSERVATION",d,T-50,true,true,false).isEmpty());
        ok(!gate("RELEASE",d|Actions.COUNTER,T-50,true,true,false).isEmpty());
        ok(!gate("RELEASE",d,T-50,false,true,false).isEmpty());
        ok(!gate("RELEASE",d,T-50,true,false,false).isEmpty());
        ok(!gate("RELEASE",d,T-50,true,true,true).isEmpty());
        ok(!gate("RELEASE",d,T-10001,true,true,false).isEmpty());
        ok(!gate("RELEASE",d,T-11000,true,true,false).isEmpty());
        ok(!gate("RELEASE",d,T+100,true,true,false).isEmpty());
        ok(!gate("RELEASE",Actions.BUY,T-50,true,true,false).isEmpty());
        ok(!gate("BUY_SUBMITTED",d,T-50,true,true,false).isEmpty());
        ok(gate("BOOK_PROFIT",d|Actions.POST,T-50,true,true,false).startsWith("Exit only"));
        Ticket bull=plan(false,4000,8000,100.05,1,0,98);
        ok(bull.qty()==39);ok(Math.abs(bull.stop()-99.05)<.00001);ok(Math.abs(bull.hardRisk()-39)<.00001);
        ok(bull.sufficient(4000));ok(!bull.sufficient(4000.01));ok(!bull.sufficient(0));ok(!bull.sufficient(Double.NaN));
        Ticket shortTicket=plan(true,15000,8000,100.05,1,0,103);
        ok(shortTicket.qty()==60);ok(Math.abs(shortTicket.stop()-101)<1e-6);
        ok(plan(true,15000,2500,100.05,10,0,103).qty()==20);
        ok(plan(false,5000,8000,100.05,2,19,98).qty()==18);
        reject(()->plan(false,5000,8000,100.55,1,0,98));
        reject(()->plan(false,5000,8000,100.031,1,0,98));
        reject(()->plan(false,5000,80,100.05,1,0,98));
        reject(()->plan(false,5000,Double.NaN,100.05,1,0,98));
        reject(()->plan(false,5000,2500,100.05,1,0,100));
        reject(()->plan(true,5000,2500,100.05,1,0,98));
        System.out.println("PASS: "+n+" Groww authentication, notification and budget checks.");
    }
}
