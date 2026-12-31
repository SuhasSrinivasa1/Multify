package com.multify.intraday;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Fixed thresholds in basis points, applied to the quantity-weighted entry. */
final class StepStop {
    static final int ARM=30, STEP=10;
    static final double HARD=.02;
    static final class Fills {
        private BigDecimal amount=BigDecimal.ZERO;
        private long units;
        void add(long quantity,double price){
            if(quantity<=0||!Double.isFinite(price)||price<=0)throw new IllegalArgumentException();
            units=Math.addExact(units,quantity);
            amount=amount.add(BigDecimal.valueOf(price).multiply(BigDecimal.valueOf(quantity)));
        }
        long units(){return units;}
        double average(){
            if(units==0)throw new IllegalStateException();
            return amount.divide(BigDecimal.valueOf(units),16,RoundingMode.HALF_UP).doubleValue();
        }
    }
    final double average,tick;
    final boolean longSide;
    private int locked;
    private double stop,previous;
    StepStop(double average,boolean longSide,double tick,double hard){
        if(!Double.isFinite(average+tick+hard)||average<=0||tick<=0||tick>=average||hard<=0||hard>.1)
            throw new IllegalArgumentException();
        this.average=average;this.longSide=longSide;this.tick=tick;
        // Inward rounding keeps the requested risk and profit levels within one exchange tick.
        stop=rounded(average*(longSide?1-hard:1+hard));
        previous=average;
    }
    private double rounded(double raw){return Rules.quantize(raw,tick,!longSide);}
    void tightenShort(double ceiling){
        if(longSide||!(ceiling>0))throw new IllegalArgumentException();
        stop=Math.min(stop,ceiling);
    }
    boolean armed(){return locked>=ARM;}
    double stop(){return stop;}
    int lockedBps(){return locked;}
    boolean update(double executable){
        if(!Double.isFinite(executable)||executable<=0)throw new IllegalArgumentException();
        int sign=longSide?1:-1;
        double gap=(executable-stop)*sign,epsilon=tick*1e-7;
        // A touch on the way up installs a floor. Equal consecutive prints do not exit.
        if(gap< -epsilon||Math.abs(gap)<=epsilon&&(!armed()||(previous-stop)*sign>epsilon))return true;
        int gain=(int)Math.floor(sign*(executable-average)*10000/average+1e-7);
        if(gain>=ARM){
            int level=ARM+(gain-ARM)/STEP*STEP;
            if(level>locked){
                double next=rounded(average*(1+sign*level/10000.0));
                if((executable-next)*sign>=-epsilon){
                    locked=level;
                    stop=longSide?Math.max(stop,next):Math.min(stop,next);
                }
            }
        }
        previous=executable;
        return false;
    }
}
