import unittest, datetime
import replay as r
class ReplayTests(unittest.TestCase):
    def setUp(self):
        self.t=int(datetime.datetime(2026,12,11,10,30,tzinfo=r.IST).timestamp()*1000)
    def test_sweep_start_exclusion_stop_first(self):
        t=self.t; p={'X':[(t+60000,103,t-60000),(t+120000,98.9,t+60001),(t+240000,102,t+180000),(t+14*60000,100,t+13*60000)]}
        o=r.outcome(p,'X',t,100,h=15); self.assertEqual(o['state'],'STOP'); self.assertEqual(o['samples'],3); self.assertTrue(o['mature'])
    def test_censored(self):
        t=self.t; o=r.outcome({'X':[(t+120000,100.6,t+60000)]},'X',t,100,h=15);self.assertFalse(o['mature']);self.assertIsNone(o['net'])
    def test_after_close(self):
        t=int(datetime.datetime(2026,12,11,15,25,tzinfo=r.IST).timestamp()*1000);o=r.outcome({'X':[(t+120000,100.6,t+60000),(t+14*60000,102,t+13*60000)]},'X',t,100,h=15); self.assertFalse(o['mature']);self.assertFalse(o['target'])
    def test_gate_isolated(self):
        f={'features':dict(ltp=250,atr14=4,rsi14=72,rvol=2,volume_acceleration=2,green_volume_share=.85,ema9=249,ema20=247,ema50=245,ema9_slope=1,ema20_slope=.5,macd_histogram_slope=.1,vwap=247)}
        self.assertEqual(r.reasons(f,self.t),['RSI']);self.assertEqual(r.reasons(f,self.t,rsi=70),[]);f['features']['rvol']=.5;self.assertEqual(r.reasons(f,self.t,rsi=70),['RVOL'])
if __name__=='__main__':unittest.main()
