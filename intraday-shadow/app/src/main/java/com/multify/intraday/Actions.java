package com.multify.intraday;

/** Routing choices shared by simulation and the live arm dialog. */
record Actions(int bits) {
    static final int BUY=1, COUNTER=2, CLOSE=4, POST=8, DIRECT=16, TRAILING=32, EXTRA=64;
    static final int DEFAULT=BUY|CLOSE|TRAILING;
    static final int FOLLOW=128, PRODUCTS=256;
    boolean products(){return !old()&&on(PRODUCTS);}
    static final int SIMPLE=FOLLOW|DEFAULT|POST|DIRECT;
    boolean simple(){return bits>=0&&on(FOLLOW);}
    static final Actions LEGACY=new Actions(-1);
    Actions {
        if(bits < -1 || bits>511 || (bits&POST)!=0 && (bits&CLOSE)==0)throw new IllegalArgumentException();
    }
    boolean on(int option){return (bits&option)!=0;}
    boolean old(){return bits==-1;}
    // Retired directions are decoded only for historical journal replay.
    Actions forNewOrders(){
        if(old())return new Actions(CLOSE|TRAILING);
        int safe=bits&~(COUNTER|EXTRA);
        if(products()&&!on(POST))safe&=~DIRECT;
        return new Actions(safe);
    }
    boolean eligible(boolean bearish){return bearish?on(DIRECT):on(BUY)||on(COUNTER);}
    boolean both(){return on(BUY)&&on(COUNTER);}
    double allocation(double budget,boolean bearish){return !products()&&!old()&&!bearish&&(both()||simple()&&on(POST))?budget/2:budget;}
    String buyLabel(){
        return both()?"LONG + SHORT":on(BUY)?"LONG":on(COUNTER)?"SHORT":"Observe only";
    }

    static Actions parse(String raw){
        try{int n=Integer.parseInt(raw);if(n>=0)return new Actions(n);}catch(IllegalArgumentException ignored){}
        return new Actions(CLOSE|TRAILING); // corrupted preferences must not initiate a trade
    }
    String entryBlock(boolean bearish,double budget,double low,double high,double bid,double ask,long buySize,long sellSize){
        return entryBlock(bearish,budget,low,high,bid,ask,buySize,sellSize,false);
    }
    String entryBlock(boolean bearish,double budget,double low,double high,double bid,double ask,long buySize,long sellSize,boolean skipCounter){
        if(!eligible(bearish))return "Entry switch off";
        boolean wantLong=!bearish&&on(BUY),wantShort=bearish||on(COUNTER)&&!skipCounter;
        if(!Double.isFinite(low+high+bid+ask+budget)||low<=0||high<low||bid<=0||ask<bid||budget<=0)return "Invalid entry";
        if((wantLong&&(ask>high*1.005||ask<low*.995))||(wantShort&&(bid>high*1.005||bid<low*.995)))return "Price drift";
        double limit=allocation(budget,bearish);
        long longs=(long)Math.floor(limit/ask),shorts=(long)Math.floor(limit/bid);
        if(wantLong&&longs<=0||wantShort&&shorts<=0)return "Budget too small";
        if(wantLong&&longs>sellSize||wantShort&&shorts>buySize)return "Insufficient depth";
        return "";
    }
}
