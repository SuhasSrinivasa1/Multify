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
    static final ExecutorService ACCOUNT=pool("account",7,26),RISK=pool("protection",4,24),
        PRICES=pool("stop-prices",2,12),REVIEW=pool("review",4,24),MONITOR=pool("monitor",3,16),PLAN=pool("preflight",2,12),DRAFT=pool("draft",1,5);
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
        Set<String> names=StockScope.one(sym);
        var book=submit(ACCOUNT,()->StockScope.orders(reader,ReadOnly.Route.ORDERS,names));
        var smart=submit(ACCOUNT,()->StockScope.orders(reader,ReadOnly.Route.ACTIVE_OCO,names));
        var price=submit(ACCOUNT,()->quote(reader.read(ReadOnly.Route.QUOTE,sym)));
        Account account=snapshot(reader,now,generation);
        inspect(get(book),get(smart),sym);
        need(net(account.positions,sym)==0,"Existing MIS shares in Groww");
        return new Bundle(account,get(price));
    }
    static void inspect(JSONArray orders,JSONArray oco,String sym)throws Exception{
        OrderReview.inspect(orders,oco,sym).requireClear();
    }
    static Bundle products(Reader reader,String sym,long now,long generation,ProductBook expected)throws Exception{
        return products(reader,sym,now,generation,expected,p->{});
    }
    static Bundle products(Reader reader,String sym,long now,long generation,ProductBook expected,
                           java.util.function.Consumer<LiveFlow.Price> onQuote)throws Exception{
        var inventory=inventory(reader,StockScope.one(sym));
        var price=submit(ACCOUNT,()->{
            var quote=quote(reader.read(ReadOnly.Route.QUOTE,sym));
            onQuote.accept(quote);return quote;
        });
        try{
            Account account=snapshot(reader,now,generation);
            inventory.verify(sym,account.positions,expected,reader);
            return new Bundle(account,get(price));
        }catch(JSONException malformed){throw new ReadOnly.Fault("Groww preflight missing an account, order or quote field");}
    }
    record Inventory(Future<JSONArray> held,Future<JSONArray> orders,Future<JSONArray> oco,Future<JSONArray> gtt){
        void verify(String sym,JSONArray positions,ProductBook expected)throws Exception{
            verify(sym,positions,expected,null);
        }
        void verify(String sym,JSONArray positions,ProductBook expected,Reader reader)throws Exception{
            JSONArray stops=get(gtt);
            // Groww's default smart-order list window can omit an older, still-active GTT.
            // Only the exact stored ID can supplement that list. No inference from a ticker.
            if(reader!=null&&expected.carried()&&!expected.gtt().isEmpty()&&stops.length()==0){
                var row=reader.read(ReadOnly.Route.GTT,expected.gtt());
                need(expected.gtt().equals(row.getString("smart_order_id"))&&"GTT".equals(row.getString("smart_order_type"))&&
                    sym.equals(row.getString("trading_symbol")),"Overnight stop identity mismatch");
                stops=new JSONArray().put(row);
            }
            expected.verify(sym,positions,get(held),get(orders),get(oco),stops);
        }
    }
    static Inventory inventory(Reader reader,Set<String> names){
        var orders=submit(ACCOUNT,()->StockScope.orders(reader,ReadOnly.Route.ORDERS,names));
        var oco=submit(ACCOUNT,()->StockScope.orders(reader,ReadOnly.Route.ACTIVE_OCO,names));
        var smart=submit(ACCOUNT,()->StockScope.orders(reader,ReadOnly.Route.ACTIVE_GTT,names));
        var held=submit(ACCOUNT,()->StockScope.select(reader.read(ReadOnly.Route.HOLDINGS,null).getJSONArray("holdings"),names));
        return new Inventory(held,orders,oco,smart);
    }
    static long net(JSONArray rows,String symbol)throws Exception{return net(rows,symbol,"MIS");}
    static long net(JSONArray rows,String symbol,String product)throws Exception{
        long units=0;boolean seen=false;
        for(int i=0;i<rows.length();i++){
            var row=rows.getJSONObject(i);
            if(!symbol.equals(StockScope.symbol(row))||!product.equals(row.getString("product")))continue;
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
