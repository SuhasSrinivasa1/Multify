package com.multify.intraday;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class PaceChecks {
    static int checks;
    static void expect(long expected,long actual){
        if(expected!=actual)throw new AssertionError(expected+" vs "+actual);
        checks++;
    }
    static void sweeps(){
        var quotes=BrokerWindow.prices();var orders=BrokerWindow.orders();
        quotes.defer(100,"2");
        if(quotes.retryUntil()!=2100||orders.retryUntil()!=0)throw new AssertionError("isolated cooldown");
        var reads=BrokerWindow.reads();int count=0;
        for(long at=0;at<60000;at+=BrokerWindow.monitorPeriod(6)){
            for(int r=0;r<7;r++){if(reads.take(at,false)>0)throw new AssertionError("delayed three-stock read");count++;}
        }
        if(count!=238)throw new AssertionError("unexpected monitoring volume");
    }
    public static void main(String[] args)throws Exception{
        sweeps();
        var w=BrokerWindow.orders();
        for(int i=0;i<6;i++)expect(0,w.take(5,false));
        expect(1000,w.take(5,false));
        for(int i=0;i<3;i++)expect(0,w.take(5,true));
        expect(1,w.take(1004,true));expect(0,w.take(1005,true));
        var m=new BrokerWindow(4,5,3,4);
        for(int i=0;i<3;i++)expect(0,m.take(0,false));
        expect(0,m.take(1000,false));expect(59000,m.take(1000,false));
        expect(0,m.take(1000,true));expect(56000,m.take(4000,true));
        expect(0,m.take(60000,true));
        var n=BrokerWindow.reads();
        AtomicInteger issued=new AtomicInteger();
        var pool=Executors.newFixedThreadPool(8);
        for(int i=0;i<100;i++)pool.submit(()->{if(n.take(2500,true)==0)issued.incrementAndGet();});
        pool.shutdown();if(!pool.awaitTermination(4,TimeUnit.SECONDS))throw new AssertionError();
        expect(18,issued.get());
        System.out.println("Request pacing checks passed "+checks);
    }
}
