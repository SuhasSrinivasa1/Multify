package com.multify.intraday;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Activation and steps in whole basis points, applied to the quantity-weighted entry. */
final class StepStop {
    static final int ARM=30, STEP=10, MAX_ARM=1000;
    static int validateStart(int bps){
        if(bps<1||bps>MAX_ARM)throw new IllegalArgumentException("Trailing start must be 0.01% to 10.00%");
        return bps;
    }
    static int parseStart(String text){
        String value=text.trim().replace(',','.');
        if(!value.matches("(?:[0-9]{1,2}(?:[.][0-9]{1,2})?|[.][0-9]{1,2})"))
            throw new IllegalArgumentException("Enter a percentage with up to two decimal places");
        return validateStart(new BigDecimal(value).movePointRight(2).intValueExact());
    }
    static String percent(int bps){return BigDecimal.valueOf(bps,2).toPlainString();}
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
    final int startBps;
    private int locked;
    private double stop,previous;
    StepStop(double average,boolean longSide,double tick,double hard){
        this(average,longSide,tick,hard,ARM);
    }
    StepStop(double average,boolean longSide,double tick,double hard,int startBps){
        this.startBps=validateStart(startBps);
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
    boolean armed(){return locked>=startBps;}
    double stop(){return stop;}
    int lockedBps(){return locked;}
    boolean update(double executable){
        if(!Double.isFinite(executable)||executable<=0)throw new IllegalArgumentException();
        int sign=longSide?1:-1;
        double gap=(executable-stop)*sign,epsilon=tick*1e-7;
        // A touch on the way up installs a floor. Equal consecutive prints do not exit.
        if(gap< -epsilon||Math.abs(gap)<=epsilon&&(!armed()||(previous-stop)*sign>epsilon))return true;
        int gain=(int)Math.floor(sign*(executable-average)*10000/average+1e-7);
        if(gain>=startBps){
            int level=startBps+(gain-startBps)/STEP*STEP;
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
