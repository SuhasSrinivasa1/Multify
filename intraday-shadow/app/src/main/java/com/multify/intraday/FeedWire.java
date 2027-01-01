package com.multify.intraday;

import com.google.crypto.tink.subtle.Ed25519Sign;
import com.google.protobuf.CodedInputStream;
import java.io.IOException;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import okio.Buffer;
import okio.ByteString;
import org.json.JSONObject;

/** Groww feed SDK 1.5 wire contract. Only two read subscriptions are supported. */
final class FeedWire {
    static final String BOOK="/ld/eq/nse/book.", ORDERS="stocks/order/updates.apex.";
    final Ed25519Sign.KeyPair pair;
    FeedWire()throws Exception{pair=Ed25519Sign.KeyPair.newKeyPair();}
    String publicKey(){return userKey(pair.getPublicKey());}
    // NATS public user key transport encoding (prefix, 32-byte public key, little-endian CRC16).
    static String userKey(byte[] key){
        if(key.length!=32)throw new IllegalArgumentException();
        byte[] pub=new byte[35];pub[0]=(byte)(20<<3);
        System.arraycopy(key,0,pub,1,32);
        int crc=0;
        for(int i=0;i<33;i++){
            crc^=(pub[i]&255)<<8;
            for(int k=0;k<8;k++)crc=((crc<<1)^((crc&0x8000)!=0?0x1021:0))&65535;
        }
        pub[33]=(byte)crc;pub[34]=(byte)(crc>>>8);
        String alphabet="ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        int bits=0,acc=0;StringBuilder out=new StringBuilder(56);
        for(byte b:pub){
            acc=acc<<8|(b&255);bits+=8;
            while(bits>=5){bits-=5;out.append(alphabet.charAt((acc>>>bits)&31));}
        }
        return out.toString();
    }
    String connect(String jwt,String nonce)throws Exception{
        if(nonce.isEmpty()||nonce.length()>512||jwt.length()<12||jwt.length()>16384)throw new IOException();
        byte[] secret=pair.getPrivateKey();
        try{
            byte[] sig=new Ed25519Sign(secret).sign(nonce.getBytes(UTF_8));
            var data=new JSONObject().put("verbose",false).put("pedantic",false).put("tls_required",true)
                .put("lang","java").put("version","3.9.0").put("protocol",1).put("echo",false)
                .put("jwt",jwt).put("sig",Base64.getUrlEncoder().withoutPadding().encodeToString(sig));
            return "CONNECT "+data+"\r\n";
        }finally{Arrays.fill(secret,(byte)0);}
    }
    interface Sink {
        void control(String line)throws Exception;
        void message(String topic,int sid,byte[] body)throws Exception;
    }
    /** Binary WebSocket frames may split a control line, split a body, or carry several messages. */
    static final class Decoder {
        final Buffer pending=new Buffer();
        int length=-1,sid;String subject;
        void accept(ByteString bytes,Sink sink)throws Exception{
            if(bytes.size()>524288||pending.size()+bytes.size()>1048576)throw new IOException();
            pending.write(bytes);
            while(true){
                if(length<0){
                    long end=pending.indexOf((byte)10);
                    if(end<0){if(pending.size()>32768)throw new IOException();return;}
                    if(end>32768)throw new IOException();
                    String line=pending.readUtf8LineStrict();
                    if(!line.startsWith("MSG ")){sink.control(line);continue;}
                    String[] fields=line.split("\\s+");
                    if(fields.length!=4&&fields.length!=5)throw new IOException();
                    subject=fields[1];sid=Integer.parseInt(fields[2]);length=Integer.parseInt(fields[fields.length-1]);
                    if(length<0||length>131072)throw new IOException();
                }
                if(pending.size()<length+2)return;
                byte[] payload=pending.readByteArray(length);
                if(pending.readShort()!=0x0d0a)throw new IOException();
                length=-1;sink.message(subject,sid,payload);
            }
        }
    }
    record Level(double price,long qty){}
    record Depth(long stamp,Level bid,Level ask){
        JSONObject quote()throws Exception{
            return new JSONObject().put("bid_price",bid.price).put("offer_price",ask.price)
                .put("bid_quantity",bid.qty).put("offer_quantity",ask.qty)
                .put("book_time",stamp).put("stream",true);
        }
    }
    static long millis(long t){return t>=1000000000L&&t<10000000000L?t*1000:t;}
    static long priceStamp(JSONObject q){
        return millis(q.optLong("book_time",q.optLong("last_trade_time")));
    }
    private static byte[] field(byte[] bytes,int number)throws IOException{
        var src=CodedInputStream.newInstance(bytes);
        for(int t;(t=src.readTag())!=0;){
            if(t==((number<<3)|2))return src.readByteArray();
            if(!src.skipField(t))break;
        }
        return null;
    }
    private static Level level(byte[] map)throws IOException{
        byte[] value=field(map,2);if(value==null)return null;
        var src=CodedInputStream.newInstance(value);double p=0,q=0;
        for(int t;(t=src.readTag())!=0;){
            if(t==9)p=src.readDouble();
            else if(t==17)q=src.readDouble();
            else if(!src.skipField(t))throw new IOException();
        }
        return Double.isFinite(p+q)&&p>0&&q>=1&&q==Math.rint(q)&&q<=Integer.MAX_VALUE?new Level(p,(long)q):null;
    }
    static Depth depth(byte[] bytes)throws IOException{
        byte[] raw=field(bytes,5);if(raw==null)return null;
        var src=CodedInputStream.newInstance(raw);long stamp=0;
        Level bid=null,ask=null;
        for(int t;(t=src.readTag())!=0;){
            if(t==9){double rawTime=src.readDouble();if(Double.isFinite(rawTime))stamp=millis((long)rawTime);}
            else if(t==18||t==26){
                Level l=level(src.readByteArray());if(l==null)continue;
                if(t==18&&(bid==null||l.price>bid.price))bid=l;
                if(t==26&&(ask==null||l.price<ask.price))ask=l;
            }else if(!src.skipField(t))throw new IOException();
        }
        if(stamp<=0||bid==null||ask==null||bid.price>ask.price)return null;
        return new Depth(stamp,bid,ask);
    }
    // An equity update only invalidates the account snapshot. Never infer a fill or ownership from the push.
    static boolean order(byte[] bytes)throws IOException{return !orderId(bytes).isEmpty();}
    static String orderId(byte[] bytes)throws IOException{
        byte[] data=field(bytes,2);if(data==null)return "";
        byte[] id=field(data,7);
        if(id==null||id.length==0||id.length>=128)return "";
        String value=new String(id,UTF_8);
        return value.matches("[A-Za-z0-9_-]+")?value:"";
    }
}
