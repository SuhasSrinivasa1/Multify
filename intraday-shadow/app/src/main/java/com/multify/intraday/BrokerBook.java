package com.multify.intraday;

import org.json.*;
import java.util.*;

/** Strict summary for the separate Groww check. Never infer order ownership from a ticker. */
record BrokerBook(int pending,int activeOco,int fills,int cancelled,int stopTriggers) {
    boolean quiet(){return pending==0&&activeOco==0;}
    String summary(){return pending+" pending · "+activeOco+" active OCO\n"+fills+
        " with fills · "+cancelled+" cancelled · "+stopTriggers+" waiting stops";}
    static BrokerBook read(JSONArray orders,JSONArray oco)throws Exception{
        if(orders.length()>=100||oco.length()>=50)throw new ReadOnly.Fault("Order list may be incomplete");
        int pending=0,fills=0,cancelled=0,triggers=0;
        HashSet<String> ids=new HashSet<>();
        for(int i=0;i<orders.length();i++){
            JSONObject row=orders.getJSONObject(i);
            String id=row.getString("groww_order_id").trim();
            if(id.isEmpty()||"null".equalsIgnoreCase(id)||!ids.add(id)||!"CASH".equals(row.getString("segment")))
                throw new ReadOnly.Fault("Order identity unresolved");
            long qty=integer(row,"quantity"),filled=integer(row,"filled_quantity");
            if(qty<=0||filled>qty)throw new ReadOnly.Fault("Order quantity unresolved");
            if(filled>0)fills++;
            switch(row.getString("order_status")){
                case "DELIVERY_AWAITED":
                    if(!OrderReview.confirmedDelivery(row))throw new ReadOnly.Fault("Delivery fill unresolved");
                    break;
                case "COMPLETED":case "EXECUTED":
                    if(filled!=qty||integer(row,"remaining_quantity")!=0)
                        throw new ReadOnly.Fault("Filled quantity unresolved");break;
                case "REJECTED":case "FAILED":
                    if(filled!=0)throw new ReadOnly.Fault("Rejected with partial fill");break;
                case "CANCELLED":cancelled++;break;
                case "TRIGGER_PENDING":
                    if("SL".equals(row.optString("order_type"))||"SL_M".equals(row.optString("order_type")))triggers++;
                    pending++;break;
                default:pending++; // includes acknowledgements and unknown states
            }
        }
        return new BrokerBook(pending,oco.length(),fills,cancelled,triggers);
    }
    static long integer(JSONObject row,String key)throws Exception{
        double n=row.getDouble(key);
        if(!Double.isFinite(n)||n<0||n>Integer.MAX_VALUE||n!=Math.rint(n))
            throw new ReadOnly.Fault("Invalid quantity");
        return (long)n;
    }
}
