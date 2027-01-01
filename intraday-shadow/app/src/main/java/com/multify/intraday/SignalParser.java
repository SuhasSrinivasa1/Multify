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
    private static final String NUM="((?:[0-9]{1,3}(?:,[0-9]{2})*,[0-9]{3}|[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]+)?)";
    private static final String SEP="\\s*[:\\-]\\s*";
    private static final String SYMBOL="([A-Z0-9][A-Z0-9&._-]{0,29})";
    private static final Pattern HEADER=Pattern.compile("^RELEASED\\s*:\\s*EQUITY\\s+INTRADAY\\s+TRADE\\b");
    private static final Pattern STOCK=Pattern.compile("STOCK\\s+NAME"+SEP+SYMBOL);
    private static final Pattern RANGE=Pattern.compile("ENTRY\\s+RANGE"+SEP+NUM+"\\s*(?:-|–|TO)\\s*"+NUM);
    private static final Pattern TARGET=Pattern.compile("TARGET"+SEP+NUM);
    private static final Pattern STOP=Pattern.compile("STOP\\s+LOSS"+SEP+NUM);
    private static final Pattern BOOK=Pattern.compile("^BOOK\\s+PROFIT\\s*:\\s*"+SYMBOL+"(?=\\s|$)");
    private static final Pattern EXIT=Pattern.compile("EXIT\\s+PRICE"+SEP+NUM);
    private static final Pattern DANGER=Pattern.compile("\\b(?:CANCEL\\w*|UPDAT\\w*|CORRECT\\w*|NOT|AVOID|IGNORE|REVOK\\w*|INVALID\\w*|REVIS\\w*|WITHDRAW\\w*|DO[N’']*T|TEST|DEMO\\s+ONLY)\\b");
    private static final Pattern BOOK_TAIL=Pattern.compile("(?s)^(?:RETURNS?\\s*:?\\s*[+\\-]?[0-9,.]+\\s*%\\s*(?:ON CAPITAL)?\\s*)?(?:DURATION\\s*:\\s*INTRADAY)?$");
    private static final Pattern ACK=Pattern.compile("INTRADAY\\s+([A-Z0-9&._-]+)");
    private static double num(Matcher m,int n){return Double.parseDouble(m.group(n).replace(",",""));}
    static Event skip(String reason){return new Event(Type.UNKNOWN,null,reason);}
    public static Event parse(String text){
        if(text!=null&&text.length()>12000)return skip("Oversize notification");
        String s=(text==null?"":text).toUpperCase(Locale.ROOT).replace("✅"," ").replace("🔶"," ")
            .replace("◆"," ").replace("🚀"," ").replace("⏳"," ").replace("📢"," ").replace("•","\n")
            .replace("₹","").replace("\u00a0"," ").replaceAll("[\\u200B-\\u200F]","");
        if(s.contains("AUTO TRADING PAUSED")||s.contains("UNPROTECTED FILLED QUANTITY"))
            return new Event(Type.SAFETY_PAUSE,null,"Safety alert");
        if(Pattern.compile("\\b(FREE|FUTURES?|OPTIONS?|F&O|FNO|COMMODIT(?:Y|IES)|MCX|CE|PE|DERIVATIVES?)\\b").matcher(s).find())return skip("Outside paid cash equity");
        if(Pattern.compile("\\bRE[\\s\\-‐‑–]*ENTRY\\b").matcher(s).find())return skip("Re-entry held");
        if(s.contains("BUY SUBMITTED")){Matcher m=ACK.matcher(s);return new Event(Type.BUY_SUBMITTED,m.find()?m.group(1):null,"External acknowledgement only");}
        if(s.contains("EQUITY INTRADAY TRADE IN")&&s.contains("MIN"))return new Event(Type.PRE_ALERT,null,"Pre-alert");
        if(DANGER.matcher(s).find()||s.length()>12000)return skip("Cancelled, ambiguous or updated alert");
        s=s.replace("\uFE0F","").replace("⌛"," ").replace("⏱"," ").replace("⏰"," ").trim();
        try {
            Matcher m=BOOK.matcher(s);
            if(m.find()){
                String symbol=m.group(1);
                String rest=s.substring(m.end()).trim();
                Matcher x=EXIT.matcher(rest);double exit=0;
                if(x.lookingAt()){
                    exit=num(x,1);rest=rest.substring(x.end()).trim();
                    if(!Double.isFinite(exit)||exit<=0)return skip("Invalid exit price");
                }
                if(!BOOK_TAIL.matcher(rest).matches())return skip("Ambiguous exit");
                return new Event(Type.BOOK_PROFIT,symbol,0,0,0,0,exit,"Campaign exit");
            }
            m=HEADER.matcher(s);
            if(!m.find())return skip("Unrecognized paid release");
            String rest=s.substring(m.end()).trim(),symbol=null;
            double a=0,b=0,tg=0,sl=0;int seen=0;
            // Consume the complete message. Duplicate fields and trailing text are ambiguous.
            for(int i=0;i<4;i++){
                Matcher field;int bit;
                if((field=STOCK.matcher(rest)).lookingAt()){bit=1;symbol=field.group(1);}
                else if((field=RANGE.matcher(rest)).lookingAt()){bit=2;a=num(field,1);b=num(field,2);}
                else if((field=TARGET.matcher(rest)).lookingAt()){bit=4;tg=num(field,1);}
                else if((field=STOP.matcher(rest)).lookingAt()){bit=8;sl=num(field,1);}
                else return skip("Missing or unexpected release field");
                if((seen&bit)!=0)return skip("Duplicate field");
                seen|=bit;rest=rest.substring(field.end());
                if(!rest.isEmpty()&&!Character.isWhitespace(rest.charAt(0)))return skip("Invalid field boundary");
                rest=rest.trim();
            }
            if(!rest.isEmpty()||seen!=15||!valid(symbol))return skip("Ambiguous release");
            double lo=Math.min(a,b),hi=Math.max(a,b);
            if(!Double.isFinite(a+b+tg+sl)||lo<=0||tg<=0||sl<=0)return skip("Invalid prices");
            if(tg<lo&&sl>hi)return new Event(Type.SHORT_OBSERVATION,symbol,lo,hi,tg,sl,0,"Paid bearish release");
            if(tg>hi&&sl<lo)return new Event(Type.RELEASE,symbol,lo,hi,tg,sl,0,"Long release");
        }catch(NumberFormatException ignored){}
        return skip("Uncertain direction");
    }
}
