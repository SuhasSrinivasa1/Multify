package com.multify.intraday;
import java.util.Locale;
import java.util.regex.*;
/** Java port of the recovered main-branch parser's paid equity release and Book Profit templates. */
public final class SignalParser {
    public enum Type { RELEASE, BOOK_PROFIT, PRE_ALERT, SAFETY_PAUSE, UNKNOWN }
    public record Event(Type type,String symbol) {}
    private static final String NUM="([0-9][0-9,]*(?:\\.[0-9]+)?)";
    private static final Pattern STOCK=Pattern.compile("STOCK\\s*NAME\\s*[:\\-]\\s*([A-Z0-9&._-]+)");
    private static final Pattern RANGE=Pattern.compile("ENTRY\\s*RANGE\\s*[:\\-]\\s*"+NUM+"\\s*(?:-|–|TO)\\s*"+NUM);
    private static final Pattern TARGET=Pattern.compile("TARGET\\s*[:\\-]\\s*"+NUM);
    private static final Pattern STOP=Pattern.compile("STOP\\s*LOSS\\s*[:\\-]\\s*"+NUM);
    private static final Pattern BOOK=Pattern.compile("BOOK\\s*PROFIT\\s*[:\\-]\\s*([A-Z0-9&._-]+)");
    public static Event parse(String text){String s=(text==null?"":text).toUpperCase(Locale.ROOT).replace("✅"," ").replace("🔶"," ").replace("◆"," ").replace("🚀"," ").replace("⏳"," ").replace("📢"," ").replace("•","\n");
        if(Pattern.compile("\\bFREE\\b").matcher(s).find())return new Event(Type.UNKNOWN,null);
        for(String bad:new String[]{"FUTURE","OPTION","F&O","COMMODITY","MCX"})if(s.contains(bad))return new Event(Type.UNKNOWN,null);
        if(s.contains("RE-ENTRY")||s.contains("REENTRY")||s.contains("RE ENTRY"))return new Event(Type.UNKNOWN,null);
        Matcher m=STOCK.matcher(s);if(s.contains("EQUITY INTRADAY TRADE")&&m.find()&&RANGE.matcher(s).find()&&TARGET.matcher(s).find()&&STOP.matcher(s).find())return new Event(Type.RELEASE,m.group(1));
        m=BOOK.matcher(s);if(s.contains("BOOK PROFIT")&&m.find())return new Event(Type.BOOK_PROFIT,m.group(1));
        if(s.contains("EQUITY INTRADAY TRADE IN")&&s.contains("MIN"))return new Event(Type.PRE_ALERT,null);
        if(s.contains("AUTO TRADING PAUSED")||s.contains("UNPROTECTED FILLED QUANTITY"))return new Event(Type.SAFETY_PAUSE,null);
        return new Event(Type.UNKNOWN,null);
    }
}
