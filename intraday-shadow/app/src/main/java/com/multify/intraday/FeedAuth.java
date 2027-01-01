package com.multify.intraday;

import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Only the socket credential is required for prices. Never stringify credentials in a log. */
final class FeedAuth {
    enum Issue { REJECTED, BAD_ENVELOPE, NO_SOCKET_TOKEN, BAD_SOCKET_TOKEN, CONFLICTING_TOKENS }
    static final class Invalid extends Exception {
        final Issue issue;
        Invalid(Issue issue){super(issue.name());this.issue=issue;}
    }
    final String token,orders;
    final String summary;
    private FeedAuth(String token,String orders,String summary){
        this.token=token;this.orders=orders;this.summary=summary;
    }
    private static void success(JSONObject o)throws Invalid{
        if(!o.isNull("error")&&!Boolean.FALSE.equals(o.opt("error"))&&!"".equals(o.opt("error")))throw new Invalid(Issue.REJECTED);
        if(o.has("success")&&!o.optBoolean("success",false))throw new Invalid(Issue.REJECTED);
        if(o.has("status")&&!o.optString("status","").matches("(?i)SUCCESS|OK|200"))throw new Invalid(Issue.REJECTED);
    }
    static FeedAuth parse(JSONObject root)throws Invalid{
        if(root==null)throw new Invalid(Issue.BAD_ENVELOPE);
        List<JSONObject> sources=new ArrayList<>();sources.add(root);
        for(int i=0;i<sources.size();i++){
            var o=sources.get(i);success(o);
            for(String k:new String[]{"payload","data"}){
                if(o.isNull(k))continue;
                JSONObject child=o.optJSONObject(k);
                if(child==null||sources.size()>=4)throw new Invalid(Issue.BAD_ENVELOPE);
                sources.add(child);
            }
        }
        String token=null,id=null;
        boolean invalid=false;
        for(var o:sources){
            for(String k:new String[]{"token","socketToken","socket_token","jwt"}){
                if(o.isNull(k))continue;
                if(!(o.opt(k) instanceof String value)||value.length()<12||value.length()>16384||
                   !value.matches("[A-Za-z0-9._~+/=-]+"))throw new Invalid(Issue.BAD_SOCKET_TOKEN);
                if(token!=null&&!token.equals(value))throw new Invalid(Issue.CONFLICTING_TOKENS);
                token=value;
            }
            for(String k:new String[]{"subscriptionId","subscription_id","subscriptionID"}){
                if(o.isNull(k))continue;
                // This is one account-specific subject suffix. Never allow NATS instructions or wildcards.
                if(!(o.opt(k) instanceof String value)||!value.matches("[A-Za-z0-9_+/=-]{1,256}")||
                    value.equalsIgnoreCase("null")||id!=null&&!id.equals(value)){invalid=true;continue;}
                id=value;
            }
        }
        if(token==null)throw new Invalid(Issue.NO_SOCKET_TOKEN);
        String mode=invalid?"ORDER_ID_UNUSABLE":id==null?"ORDER_ID_MISSING":"ORDER_ID_OK";
        return new FeedAuth(token,invalid||id==null?null:FeedWire.ORDERS+id,
            (sources.size()==1?"ROOT":"WRAPPED")+" · "+mode);
    }
}
