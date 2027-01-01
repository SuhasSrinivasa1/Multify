package com.multify.intraday;

import org.json.*;
import static com.multify.intraday.LiveFlow.need;

/** Never pair a price with the sum of all five quantities. A quote receipt is not a trade timestamp. */
final class DepthBook {
    static boolean positive(double n){return Double.isFinite(n)&&n>0;}
    static boolean whole(double n){return positive(n)&&n<=Integer.MAX_VALUE&&Math.rint(n)==n;}
    static void normalize(JSONObject q)throws JSONException{
        var depth=q.optJSONObject("depth");
        if(depth==null)return;
        for(boolean bid:new boolean[]{true,false}){
            String key=bid?"bid":"offer";
            if(positive(q.optDouble(key+"_price"))&&whole(q.optDouble(key+"_quantity")))continue;
            var rows=depth.optJSONArray(bid?"buy":"sell");if(rows==null)continue;
            double best=0;long size=0;
            for(int i=0;i<rows.length();i++){
                var row=rows.optJSONObject(i);if(row==null)continue;
                double price=row.optDouble("price"),units=row.optDouble("quantity");
                if(!positive(price)||!whole(units))continue;
                if(best==0||(bid?price>best:price<best)){best=price;size=(long)units;}
                else if(best==price)size=Math.min(size,(long)units);
            }
            if(best>0){
                q.put(key+"_price",best).put(key+"_quantity",size).put("depth_fallback",1);
            }
        }
    }
    static LiveFlow.Price quote(JSONObject q)throws Exception{
        normalize(q);
        double b=q.optDouble("bid_price"),a=q.optDouble("offer_price");
        double bids=q.optDouble("bid_quantity"),asks=q.optDouble("offer_quantity");
        need(positive(b)&&positive(a)&&whole(bids)&&whole(asks),"No executable bid or ask in Groww depth");
        need(b<=a,"Crossed Groww order book");
        double lo=q.optDouble("lower_circuit_limit"),hi=q.optDouble("upper_circuit_limit");
        need(positive(lo)&&positive(hi)&&lo<hi,"Groww price bands missing");
        long stamp=FeedWire.millis(q.optLong("last_trade_time"));
        return new LiveFlow.Price(b,a,stamp,(long)bids,(long)asks,lo,hi,ShortRule.from(q).at(stamp));
    }
    static LiveFlow.Price combine(LiveFlow.Price rest,LiveFlow.Price feed,long now){
        if(feed==null||!feed.usable(now)||feed.stamp()<rest.stamp()||
                feed.bid()<=rest.lower()||feed.ask()>=rest.upper())return rest;
        return new LiveFlow.Price(feed.bid(),feed.ask(),feed.stamp(),feed.bids(),feed.offers(),
            rest.lower(),rest.upper(),rest.usable(now)?rest.move().at(rest.stamp()):ShortRule.UNKNOWN);
    }
}
