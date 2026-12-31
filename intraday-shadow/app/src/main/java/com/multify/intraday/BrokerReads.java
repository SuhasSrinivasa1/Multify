package com.multify.intraday;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.*;
import static com.multify.intraday.LiveFlow.need;

/** Bounded workers for authenticated reads only. Only the LiveDesk writer can change orders. */
final class BrokerReads {
    private static final AtomicInteger ids=new AtomicInteger();
    static ThreadPoolExecutor pool(String label,int n,int backlog){
        ThreadPoolExecutor e=new ThreadPoolExecutor(n,n,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(backlog),
            r->{Thread t=new Thread(r,"Groww-"+label+"-"+ids.incrementAndGet());t.setDaemon(true);return t;});
        e.allowCoreThreadTimeOut(true);return e;
    }
    static final ExecutorService ACCOUNT=pool("account",5,26),RISK=pool("protection",4,24),
        REVIEW=pool("review",2,12),MONITOR=pool("monitor",3,16),PLAN=pool("preflight",2,12),DRAFT=pool("draft",1,5);
    static <T> CompletableFuture<T> submit(ExecutorService e,Callable<T> read){
        CompletableFuture<T> f=new CompletableFuture<>();
        try{e.execute(()->{
            if(f.isCancelled())return;
            try{f.complete(read.call());}catch(Exception ex){f.completeExceptionally(ex);}
        });}catch(RejectedExecutionException ex){f.completeExceptionally(ex);}
        return f;
    }
    static <T> T get(Future<T> f)throws Exception{
        try{return f.get(4500,TimeUnit.MILLISECONDS);}
        catch(ExecutionException e){if(e.getCause() instanceof Exception cause)throw cause;throw e;}
        catch(TimeoutException e){throw new ReadOnly.Fault("Broker read timed out · check Groww");}
    }
    interface Reader {JSONObject read(ReadOnly.Route route,String sym)throws Exception;}
    record Account(JSONArray positions,double cash,double funds,long at,long generation,double delivery){}
    record Bundle(Account snapshot,LiveFlow.Price quote){}
    static Account parse(JSONObject positions,JSONObject margin,long at,long generation)throws Exception{
        var rows=positions.getJSONArray("positions");double cash=margin.getDouble("clear_cash");
        double funds=margin.getJSONObject("equity_margin_details").getDouble("mis_balance_available");
        need(Double.isFinite(cash)&&Double.isFinite(funds),"Invalid broker margin");
        return new Account(rows,cash,funds,at,generation,margin.getJSONObject("equity_margin_details").optDouble("cnc_balance_available"));
    }
    static Account snapshot(Reader reader,long at,long generation)throws Exception{
        var positions=submit(ACCOUNT,()->reader.read(ReadOnly.Route.POSITIONS,null));
        var margin=submit(ACCOUNT,()->reader.read(ReadOnly.Route.MARGIN,null));
        return parse(get(positions),get(margin),at,generation);
    }
    static Bundle preflight(Reader reader,String sym,long now,long generation)throws Exception{
        var book=submit(ACCOUNT,()->reader.read(ReadOnly.Route.ORDERS,null).getJSONArray("order_list"));
        var smart=submit(ACCOUNT,()->reader.read(ReadOnly.Route.ACTIVE_OCO,null).getJSONArray("orders"));
        var price=submit(ACCOUNT,()->quote(reader.read(ReadOnly.Route.QUOTE,sym)));
        Account account=snapshot(reader,now,generation);
        inspect(get(book),get(smart),sym);
        need(net(account.positions,sym)==0,"Existing MIS shares in Groww");
        return new Bundle(account,get(price));
    }
    static void inspect(JSONArray orders,JSONArray oco,String sym)throws Exception{
        need(orders.length()<100&&oco.length()<50,"Incomplete broker order list");
        for(int i=0;i<orders.length();i++){
            var row=orders.getJSONObject(i);
            if((sym==null||sym.equals(row.getString("trading_symbol")))&&!GrowwOrders.terminal(row.getString("order_status")))
                throw new ReadOnly.Fault("An existing broker order needs review");
        }
        for(int i=0;i<oco.length();i++)if(sym==null||sym.equals(oco.getJSONObject(i).getString("trading_symbol")))
            throw new ReadOnly.Fault("An existing OCO order needs review");
    }
    static Bundle products(Reader reader,String sym,long now,long generation,ProductBook expected)throws Exception{
        var orders=submit(ACCOUNT,()->reader.read(ReadOnly.Route.ORDERS,null).getJSONArray("order_list"));
        var oco=submit(ACCOUNT,()->reader.read(ReadOnly.Route.ACTIVE_OCO,null).getJSONArray("orders"));
        var smart=submit(ACCOUNT,()->reader.read(ReadOnly.Route.ACTIVE_GTT,null).getJSONArray("orders"));
        var held=submit(ACCOUNT,()->reader.read(ReadOnly.Route.HOLDINGS,null).getJSONArray("holdings"));
        var price=submit(ACCOUNT,()->quote(reader.read(ReadOnly.Route.QUOTE,sym)));
        try{
            Account account=snapshot(reader,now,generation);
            expected.verify(sym,account.positions,get(held),get(orders),get(oco),get(smart));
            return new Bundle(account,get(price));
        }catch(JSONException malformed){throw new ReadOnly.Fault("Groww preflight missing an account, order or quote field");}
    }
    static long net(JSONArray rows,String symbol)throws Exception{return net(rows,symbol,"MIS");}
    static long net(JSONArray rows,String symbol,String product)throws Exception{
        long units=0;boolean seen=false;
        for(int i=0;i<rows.length();i++){
            var row=rows.getJSONObject(i);
            if(!symbol.equals(row.getString("trading_symbol"))||!product.equals(row.getString("product")))continue;
            double n=row.getDouble("quantity");
            if(seen||!"NSE".equals(row.getString("exchange"))||!Double.isFinite(n)||Math.rint(n)!=n||Math.abs(n)>Integer.MAX_VALUE)
                throw new ReadOnly.Fault("Verify broker position in Groww");
            seen=true;units=(long)n;
        }
        return units;
    }
    static LiveFlow.Price quote(JSONObject q)throws Exception{
        return DepthBook.quote(q);
    }
    static LiveFlow.Inspection inspectStop(Callable<JSONObject> order,Callable<Long> net,long began)throws Exception{
        return inspectOn(RISK,order,net,began);
    }
    static LiveFlow.Inspection inspectOn(ExecutorService pool,Callable<JSONObject> order,Callable<Long> net,long began)throws Exception{
        var detail=submit(pool,order);var shares=submit(pool,net);
        return new LiveFlow.Inspection(get(detail),get(shares),began);
    }
}
