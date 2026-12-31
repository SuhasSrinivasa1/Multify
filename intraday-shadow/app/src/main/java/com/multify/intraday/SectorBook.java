package com.multify.intraday;

import android.content.*;
import java.util.*;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** One public reference list, fetched independently of the broker. Never send a user's watchlist. */
final class SectorBook {
    static final String[] URLS={
        "https://nsearchives.nseindia.com/content/indices/ind_niftytotalmarket_list.csv",
        "https://www.niftyindices.com/IndexConstituent/ind_niftytotalmarket_list.csv",
        "https://nsearchives.nseindia.com/content/indices/ind_nifty500list.csv"};
    final SharedPreferences store;
    SectorBook(Context context){store=context.getSharedPreferences("research_sectors35",0);}
    static List<String> fields(String line)throws IOException{
        ArrayList<String> out=new ArrayList<>();StringBuilder col=new StringBuilder();boolean quoted=false;
        for(int i=0;i<line.length();i++){
            char ch=line.charAt(i);
            if(ch=='"'){
                if(quoted&&i+1<line.length()&&line.charAt(i+1)=='"'){col.append(ch);i++;}
                else quoted=!quoted;
            }else if(ch==','&&!quoted){out.add(col.toString().trim());col.setLength(0);}
            else col.append(ch);
        }
        if(quoted)throw new IOException();out.add(col.toString().trim());return out;
    }
    static JSONObject parse(String csv)throws Exception{
        BufferedReader r=new BufferedReader(new StringReader(csv.replace("\uFEFF","")));
        List<String> headings=fields(r.readLine());
        int s=headings.indexOf("Symbol"),i=headings.indexOf("Industry"),t=headings.indexOf("Series");
        if(s<0||i<0||t<0)throw new IOException();
        JSONObject out=new JSONObject();
        for(String row;(row=r.readLine())!=null;){
            if(row.trim().isEmpty())continue;
            List<String> cols=fields(row);
            if(cols.size()!=headings.size()||!cols.get(t).equals("EQ"))continue;
            String sym=cols.get(s),industry=cols.get(i);
            if(!SignalParser.valid(sym)||!industry.matches("[A-Za-z][A-Za-z0-9 &.,/()'_-]{1,89}"))continue;
            if(out.has(sym)&&!out.getString(sym).equals(industry))throw new IOException();
            out.put(sym,industry);
        }
        return out;
    }
    void refresh(Collector c,String day){
        long now=c.now();
        if(!day.equals(Rules.day(now))||now<MarketStudy.stamp(day,377)||c.real.operating()||c.signingOut||
            !c.logs.source.ready()||now-store.getLong("tried",0)<3600000||day.equals(store.getString("date","")))return;
        store.edit().putLong("tried",now).apply();
        for(String url:URLS){
            if(c.real.operating()||c.signingOut)break;
            HttpsURLConnection conn=null;
            try{
                conn=(HttpsURLConnection)new URL(url).openConnection();
                conn.setConnectTimeout(2000);conn.setReadTimeout(3000);conn.setUseCaches(false);
                conn.setInstanceFollowRedirects(false);conn.setRequestMethod("GET");
                conn.setRequestProperty("Accept","text/csv");
                if(conn.getResponseCode()!=200)continue;
                JSONObject values=parse(ReadOnly.read(conn.getInputStream(),524288));
                if(values.length()<400)continue;
                store.edit().putString("date",day).putString("list",values.toString()).putString("source",
                    url.contains("500list")?"NIFTY500":"NIFTY_TOTAL_MARKET").commit();return;
            }catch(Exception ignored){}finally{if(conn!=null)conn.disconnect();}
        }
    }
    JSONObject snapshot(String day)throws Exception{
        String date=store.getString("date","");
        if(date.isEmpty()||date.compareTo(day)>0||java.time.LocalDate.parse(date).plusDays(30).isBefore(java.time.LocalDate.parse(day)))
            return new JSONObject();
        return new JSONObject().put("date",date).put("source",store.getString("source",""))
             .put("map",new JSONObject(store.getString("list","{}")));
    }
    record Label(String name,String source){}
    static Label name(JSONObject snapshot,String symbol){
        var m=snapshot.optJSONObject("map");
        if(m!=null&&m.has(symbol))return new Label(m.optString(symbol),snapshot.optString("source")+" "+snapshot.optString("date"));
        String label=switch(symbol){
            case "HDFCBANK","SBIN","ICICIBANK","AXISBANK","KOTAKBANK","INDUSINDBK","BANKBARODA","PNB","BAJFINANCE","MUTHOOTFIN","LICI","POONAWALLA" -> "Financial Services";
            case "INFY","TCS","HCLTECH","TECHM","WIPRO","BSOFT" -> "Information Technology";
            case "RELIANCE","ONGC","IOC","BPCL","GAIL" -> "Oil Gas & Consumable Fuels";
            case "SUNPHARMA","CIPLA","DRREDDY","IPCALAB","MANKIND","ONESOURCE" -> "Healthcare";
            case "ITC","HINDUNILVR","UBL","UNITDSPR","NESTLEIND" -> "Fast Moving Consumer Goods";
            case "TATASTEEL","JSWSTEEL","HINDALCO","VEDL" -> "Metals & Mining";
            case "M&M","MARUTI","EICHERMOT","HEROMOTOCO","BAJAJ-AUTO" -> "Automobile and Auto Components";
            case "LT" -> "Construction";
            case "BHARTIARTL","IDEA" -> "Telecommunication";
            case "NTPC","POWERGRID","TATAPOWER" -> "Power";
            default -> "UNKNOWN";
        };
        return new Label(label,label.equals("UNKNOWN")?"UNMAPPED":"INDICATIVE_GROUP");
    }
}
