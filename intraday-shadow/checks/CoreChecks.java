package com.multify.intraday;
public class CoreChecks {
 static int n=0; static void check(boolean b,String msg){n++;if(!b)throw new AssertionError(msg);}
 static ShadowEngine.Quote q(long t,double p){return new ShadowEngine.Quote(t,p,p);}
 static void eq(double a,double b,String msg){check(Math.abs(a-b)<1e-8,msg+" "+a+" != "+b);}
 public static void main(String[] args){
  ShadowEngine e=new ShadowEngine(); check(e.release("a","ABC",q(1,100),20000,1),"release");check(e.positions().size()==2,"independent paper legs");check(!e.release("a","ABC",q(2,100),20000,1),"dedup");check(!e.release("b","ABC",q(2,100),20000,1),"active campaign lock");
  var l=e.positions().get(0);var s=e.positions().get(1);eq(l.stop(),99,"long stop");eq(s.stop(),101,"short stop");
  e.tick("ABC",q(2,100.51));check(l.armed(),"long arm");eq(l.stop(),100.51*.9989,"long trail");e.tick("ABC",q(3,100.8));eq(l.stop(),100.8*.9989,"long ratchet");e.tick("ABC",q(4,100.75));eq(l.stop(),100.8*.9989,"no loosen");e.tick("ABC",q(5,100.6));check(l.reason()==ShadowEngine.Exit.TRAIL_STOP,"long trail exit");eq(l.exitPrice(),100.6,"actual sampled exit");
  e.tick("ABC",q(6,99.49));check(s.armed(),"short arm");eq(s.stop(),99.49*1.0011,"short trail");e.tick("ABC",q(7,99.1));eq(s.stop(),99.1*1.0011,"short ratchet");e.tick("ABC",q(8,99.5));check(s.reason()==ShadowEngine.Exit.TRAIL_STOP,"short exit");
  check(e.book("c","ABC",q(9,99.5),20000,1),"book short");check(e.positions().size()==3,"one new short");check(!e.book("d","ABC",q(10,99.5),20000,1),"book once");e.end("ABC",q(11,99.7));check(e.positions().get(2).closed(),"session close");
  check(e.release("e","ABC",q(12,100),10000,1),"new campaign after end");
  try{e.tick("ABC",q(10,100));throw new AssertionError("accepted old quote");}catch(IllegalArgumentException ex){n++;}
  var x=new ShadowEngine();x.release("a","XYZ",new ShadowEngine.Quote(1,99,100),10000,1);eq(x.positions().get(0).entry,100,"long ask");eq(x.positions().get(1).entry,99,"short bid");x.tick("XYZ",q(2,97));eq(x.positions().get(0).exitPrice(),97,"gap slippage");
  check(SignalParser.parse("✅ Released: Equity Intraday Trade\nStock Name: ABC\nEntry Range: 100–101\nTarget: 105\nStop Loss: 99").type()==SignalParser.Type.RELEASE,"release format");check("TIMEX".equals(SignalParser.parse("Book Profit: TIMEX\nExit Price: 739.10").symbol()),"book format");check(SignalParser.parse("Equity Intraday Trade in 15 min").type()==SignalParser.Type.PRE_ALERT,"prealert");check(SignalParser.parse("Free Equity Intraday Trade\nStock Name: ABC\nEntry Range: 100–101\nTarget: 105\nStop Loss: 99").type()==SignalParser.Type.UNKNOWN,"free rejected");check(SignalParser.parse("Re-entry Equity Intraday Trade\nStock Name: ABC\nEntry Range: 100–101\nTarget: 105\nStop Loss: 99").type()==SignalParser.Type.UNKNOWN,"reentry rejected");check(SignalParser.parse("Book Profit").type()==SignalParser.Type.UNKNOWN,"missing symbol rejected");
  System.out.println("PASS: "+n+" deterministic Java checks; no broker or Android runtime tested.");
 }
}
