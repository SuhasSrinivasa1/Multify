package com.multify.intraday;
import java.util.*;

/** Deterministic broker simulator only. No transport and no permission to trade. */
final class Safety {
    enum Phase { ENTRY_PENDING, UNKNOWN, UNPROTECTED, MODIFYING, PROTECTED, EXIT_PENDING, FLAT }
    static final class Exposure {
        final String reference; final int sign,requested; final double margin;
        int filled,covered,exited,sentQty; double desired,confirmed,sent;
        String stopId=""; Phase phase=Phase.ENTRY_PENDING;
        boolean entryDone,flight;
        Exposure(String id,int dir,int count,double funds){reference=id;sign=dir;requested=count;margin=funds;}
        int remaining(){return filled-exited;}
        boolean safe(){return phase==Phase.FLAT||((phase==Phase.PROTECTED||phase==Phase.MODIFYING)&&covered==remaining()&&covered>0&&!stopId.isEmpty());}
        String alert(){
            if(!safe()&&remaining()>0)return "UNPROTECTED POSITION • reconcile before new exposure";
            return phase==Phase.UNKNOWN?"UNKNOWN ORDER • check reference":"";
        }
        void fail(){phase=Phase.UNKNOWN;flight=false;}
        void fill(int cumulative,boolean done,double trigger){
            if(phase==Phase.FLAT||phase==Phase.EXIT_PENDING||entryDone&&cumulative!=filled||cumulative<filled||cumulative>requested||!Double.isFinite(trigger)||trigger<=0){fail();return;}
            if(cumulative==filled&&filled>0){entryDone|=done;return;}
            filled=cumulative;entryDone=done;
            if(filled==0){if(done)phase=Phase.FLAT;return;}
            if(phase==Phase.UNKNOWN)return;
            phase=Phase.UNPROTECTED;tighten(trigger);
        }
        void tighten(double trigger){
            if(!Double.isFinite(trigger)||trigger<=0){fail();return;}
            if(desired==0||sign*(trigger-desired)>0)desired=trigger;
        }
        boolean requestProtection(){
            if(flight||remaining()<=0||desired<=0||(phase!=Phase.UNPROTECTED&&phase!=Phase.PROTECTED))return false;
            if(phase==Phase.PROTECTED&&confirmed==desired&&covered==remaining())return false;
            flight=true;sent=desired;sentQty=remaining();if(!stopId.isEmpty()&&covered==remaining())phase=Phase.MODIFYING;return true;
        }
        void verified(String id,int qty,double brokerStop){
            if(!flight||id==null||id.trim().isEmpty()||id.equalsIgnoreCase("null")||!stopId.isEmpty()&&!stopId.equals(id)||
               qty!=sentQty||!Double.isFinite(brokerStop)||Math.abs(brokerStop-sent)>1e-7){fail();return;}
            flight=false;stopId=id;covered=qty;confirmed=brokerStop;
            phase=covered==remaining()?Phase.PROTECTED:Phase.UNPROTECTED;
        }
        boolean exitIntent(){
            if(phase!=Phase.PROTECTED||!entryDone||flight)return false;
            phase=Phase.EXIT_PENDING;return true;
        }
        void reconcileExit(int sold,int net,boolean protectionGone,boolean ordersGone){
            if(sold<exited||sold>filled||net!=sign*(filled-sold)){fail();return;}
            exited=sold;
            if(net==0&&protectionGone&&ordersGone&&entryDone){phase=Phase.FLAT;covered=0;flight=false;}
            else if(net==0||flight||!protectionGone){fail();}
            else{covered=0;stopId="";phase=Phase.UNPROTECTED;}
        }
    }
    final Map<String,Exposure> exposures=new HashMap<>();final Set<String> refs=new HashSet<>();
    boolean disarmed,paused;
    synchronized Exposure reserve(String sym,String id,int sign,int qty,int lot,double available,double budget,double requirement){
        if(disarmed||paused||!SignalParser.valid(sym)||id==null||id.trim().isEmpty()||refs.contains(id)||Math.abs(sign)!=1||
           lot<1||qty<=0||qty%lot!=0||!Double.isFinite(available+budget+requirement)||requirement<=0||budget<requirement)return null;
        for(var e:exposures.entrySet()){
            Exposure x=e.getValue();if(!x.safe())return null;
            if(x.phase!=Phase.FLAT){if(e.getKey().equals(sym))return null;available-=x.margin;}
        }
        if(available<requirement)return null;
        refs.add(id);Exposure x=new Exposure(id,sign,qty,requirement);exposures.put(sym,x);return x;
    }
}
