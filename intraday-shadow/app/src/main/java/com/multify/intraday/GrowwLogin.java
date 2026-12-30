package com.multify.intraday;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Java port of Trader Pro's TotpGenerator and its 30 second, six digit convention. */
final class GrowwLogin {
    private GrowwLogin(){}
    static String otp(String seed,long seconds)throws Exception {
        if(seed==null||seconds<0||seed.length()>512)throw new IllegalArgumentException();
        String clean=seed.toUpperCase(Locale.US).replaceAll("[\\s=-]","");
        if(!clean.matches("[A-Z2-7]+"))throw new IllegalArgumentException();
        byte[] key=new byte[clean.length()*5/8];
        if(key.length==0)throw new IllegalArgumentException();
        byte[] hash=null;
        try {
            int bits=0,acc=0,offset=0;
            for(int i=0;i<clean.length();i++){
                int c=clean.charAt(i);
                acc=(acc<<5)|(c>='A'?c-'A':c-'2'+26);bits+=5;
                if(bits>=8){bits-=8;key[offset++]=(byte)(acc>>>bits);acc&=(1<<bits)-1;}
            }
            if(bits>4||acc!=0)throw new IllegalArgumentException();
            Mac mac=Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key,"HmacSHA1"));
            hash=mac.doFinal(ByteBuffer.allocate(8).putLong(seconds/30).array());
            int start=hash[hash.length-1]&15;
            int binary=ByteBuffer.wrap(hash,start,4).getInt()&0x7fffffff;
            return String.format(Locale.US,"%06d",binary%1_000_000);
        } finally {
            Arrays.fill(key,(byte)0);
            if(hash!=null)Arrays.fill(hash,(byte)0);
        }
    }
    static boolean sameIp(String expected,String actual){
        if(expected==null||actual==null)return false;
        String ip=expected.trim();
        return ip.matches("[0-9A-Fa-f:.]{3,45}")&&ip.equalsIgnoreCase(actual.trim());
    }
    static void key(String value){
        if(value==null||!value.matches("[A-Za-z0-9._~+/=-]{12,8192}"))throw new IllegalArgumentException();
    }
    static long expiry(String raw,long now){
        long ceiling=Rules.expiry(now);
        if(raw==null||raw.trim().isEmpty())return ceiling;
        long broker;
        try{broker=java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli();}
        catch(java.time.format.DateTimeParseException e){
            broker=java.time.LocalDateTime.parse(raw).atZone(Rules.IST).toInstant().toEpochMilli();
        }
        if(broker<=now)throw new IllegalArgumentException();
        return Math.min(ceiling,broker);
    }
}
