package com.multify.intraday;
import java.util.Locale;
import java.util.regex.*;

/** The signed direction is inferred only on the recovered paid-equity layout. */
public final class SignalParser {
    static final String SOURCE="com.multyfi.invest";
    public enum Type { RELEASE, SHORT_OBSERVATION, BOOK_PROFIT, PRE_ALERT, BUY_SUBMITTED, SAFETY_PAUSE, UNKNOWN }
    public record Event(Type type,String symbol,double low,double high,double target,double stop,double exit,String reason) {
        Event(Type t,String s,String why){this(t,s,0,0,0,0,0,why);}
        boolean release(){return type==Type.RELEASE||type==Type.SHORT_OBSERVATION;}
        String signature(){return type+"|"+symbol+"|"+low+"|"+high+"|"+target+"|"+stop+"|"+exit;}
    }
    static boolean valid(String s){return s!=null && s.matches("[A-Z0-9][A-Z0-9&._-]{0,29}");}
    private static final String NUM="([0-9][0-9,]*(?:\\.[0-9]+)?)";
    private static final Pattern STOCK=Pattern.compile("STOCK\\s*NAME\\s*[:\\-]\\s*([A-Z0-9&._-]+)");
    private static final Pattern RANGE=Pattern.compile("ENTRY\\s*RANGE\\s*[:\\-]\\s*"+NUM+"\\s*(?:-|–|TO)\\s*"+NUM);
    private static final Pattern TARGET=Pattern.compile("TARGET\\s*[:\\-]\\s*"+NUM);
    private static final Pattern STOP=Pattern.compile("STOP\\s*LOSS\\s*[:\\-]\\s*"+NUM);
    private static final Pattern BOOK=Pattern.compile("BOOK\\s*PROFIT\\s*[:\\-]\\s*([A-Z0-9&._-]+)");
    private static final Pattern EXIT=Pattern.compile("EXIT\\s*PRICE\\s*[:\\-]\\s*"+NUM);
    private static final Pattern ACK=Pattern.compile("INTRADAY\\s+([A-Z0-9&._-]+)");
    private static double num(Matcher m,int n){return Double.parseDouble(m.group(n).replace(",",""));}
    static Event skip(String reason){return new Event(Type.UNKNOWN,null,reason);}
    public static Event parse(String text){
        String s=(text==null?"":text).toUpperCase(Locale.ROOT).replace("✅"," ").replace("🔶"," ")
            .replace("◆"," ").replace("🚀"," ").replace("⏳"," ").replace("📢"," ").replace("•","\n")
            .replace("₹","").replace("\u00a0"," ").replaceAll("[\\u200B-\\u200F]","");
        if(s.contains("AUTO TRADING PAUSED")||s.contains("UNPROTECTED FILLED QUANTITY"))
            return new Event(Type.SAFETY_PAUSE,null,"Safety alert");
        if(Pattern.compile("\\b(FREE|FUTURES?|OPTIONS?|F&O|FNO|COMMODIT(?:Y|IES)|MCX|CE|PE|DERIVATIVES?)\\b").matcher(s).find())return skip("Outside paid cash equity");
        if(Pattern.compile("\\bRE[\\s\\-‐‑–]*ENTRY\\b").matcher(s).find())return skip("Re-entry held");
        if(s.contains("BUY SUBMITTED")){Matcher m=ACK.matcher(s);return new Event(Type.BUY_SUBMITTED,m.find()?m.group(1):null,"External acknowledgement only");}
        if(s.contains("EQUITY INTRADAY TRADE IN")&&s.contains("MIN"))return new Event(Type.PRE_ALERT,null,"Pre-alert");
        try {
            Matcher m=BOOK.matcher(s), p=EXIT.matcher(s);
            if(s.contains("BOOK PROFIT")){
                if(!m.find()||!valid(m.group(1))||s.contains("STOCK NAME"))return skip("Ambiguous exit");
                String symbol=m.group(1);
                if(m.find()&&!m.group(1).equals(symbol))return skip("Conflicting exits");
                return new Event(Type.BOOK_PROFIT,symbol,0,0,0,0,p.find()?num(p,1):0,"Campaign exit");
            }
            m=STOCK.matcher(s);Matcher r=RANGE.matcher(s),t=TARGET.matcher(s),l=STOP.matcher(s);
            if(!s.contains("EQUITY INTRADAY TRADE")||!m.find()||!valid(m.group(1))||!r.find()||!t.find()||!l.find())return skip("Unrecognized format");
            String symbol=m.group(1);
            if(m.find()&&!m.group(1).equals(symbol))return skip("Conflicting symbols");
            double a=num(r,1),b=num(r,2),lo=Math.min(a,b),hi=Math.max(a,b),tg=num(t,1),sl=num(l,1);
            if(!Double.isFinite(a+b+tg+sl)||lo<=0||tg<=0||sl<=0)return skip("Invalid prices");
            if(tg<lo&&sl>hi&&s.contains("RELEASED: EQUITY INTRADAY TRADE")&&!Pattern.compile("\\b(BUY|LONG)\\b").matcher(s).find())return new Event(Type.SHORT_OBSERVATION,symbol,lo,hi,tg,sl,0,"Paid bearish release");
            if(tg>hi&&sl<lo&&!Pattern.compile("\\b(SHORT|SELL)\\b").matcher(s).find())
                return new Event(Type.RELEASE,symbol,lo,hi,tg,sl,0,"Long release");
        }catch(NumberFormatException ignored){}
        return skip("Uncertain direction");
    }
}
